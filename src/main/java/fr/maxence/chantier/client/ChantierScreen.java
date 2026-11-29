package fr.maxence.chantier.client;

import fr.maxence.chantier.ActionPayload;
import fr.maxence.chantier.ConfigPayload;
import fr.maxence.chantier.ConfigRecue;
import fr.maxence.chantier.EtatPayload;
import fr.maxence.chantier.EtatRecu;
import fr.maxence.chantier.GaleriePayload;
import fr.maxence.chantier.GalerieRecue;
import fr.maxence.pixelpotes.ui.Bouton;
import fr.maxence.pixelpotes.ui.Kit;
import fr.maxence.pixelpotes.ui.Theme;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * Écran « Chantier », dessiné à l'identique des maquettes du kit Pixel Potes (style A, thème plan d'architecte) :
 * Plan (maquette 3D et avancement réel), Matériaux, Équipe et Schémas ; écran « Nouveau chantier » si on n'en a pas.
 * 1 px de maquette = ½ unité d'interface : le panneau de 820 × 500 px fait 410 × 250 ici.
 */
public class ChantierScreen extends Screen {
    private static final int L = 410, H = 250, G = 11, HAUT = 43, BAS = 241;
    /** Plan : colonne gauche (150) et vue 3D à droite. */
    private static final int VX = 170, VY = 43, VW = 229, VH = 198;
    private static final int BLEU_PLAN = 0xFF123A63;
    private static final int TEXTE_INFO = 0xFFC9D6E3;
    private static final int VERT = 0xFF5BD16B;

    public enum Onglet { PLAN, MATERIAUX, EQUIPE, SCHEMAS }

    private static Onglet dernierOnglet = Onglet.PLAN;
    // Réglages de la vue 3D, gardés d'une ouverture à l'autre
    private static int vueRotation = 1, vueCouche = -1;
    private static boolean vueConstruit;
    private static boolean recolte = true;
    private static boolean mesSchemas;

    private Onglet onglet;
    private Theme theme = Theme.DEFAUT;
    private int x0, y0;
    private ConfigPayload configVue;
    private boolean creation;

    // Saisies (gardées quand l'écran se reconstruit)
    private String titreSaisi, pseudoSaisi = "", rechercheSaisie = "", lienSaisi;
    private boolean confirmerSuppression;
    private String message = "";
    private long messageJusqua;

    // Matériaux
    private int defilement;

    // Schémas
    private int page;
    private String choixGalerie;
    private Path choixFichier;
    private boolean confirmerRetrait;
    private boolean galerieDemandee;
    private GaleriePayload galerieVue;
    private final Set<String> volumesDemandes = new HashSet<>();
    private final List<Path> fichiers = new ArrayList<>();
    private static final Map<Path, CompletableFuture<Volume.Grille>> GRILLES_FICHIERS = new HashMap<>();
    private final Map<String, Scene> scenes = new HashMap<>();
    private final ApercuGalerie apercus = new ApercuGalerie();

    // Plan 3D
    private final ApercuGalerie apercuPlan = new ApercuGalerie();
    private Scene scenePlan;
    private String cleScene = "";
    private long derniereScene;

    public ChantierScreen() {
        this(dernierOnglet);
    }

    public ChantierScreen(Onglet onglet) {
        super(Component.literal("Chantier"));
        this.onglet = onglet;
    }

    private static void envoyer(String action, String valeur) {
        ClientPacketDistributor.sendToServer(new ActionPayload(action, valeur));
    }

    private static ConfigPayload config() { return ConfigRecue.get(); }

    private void dire(String m) {
        message = m == null ? "" : m;
        messageJusqua = System.currentTimeMillis() + 6000;
    }

    // ---------- Boutons et champs du kit (coordonnées relatives au panneau) ----------

    private Bouton bouton(Bouton.Genre genre, String texte, int x, int y, int l, int h, Runnable action) {
        return addRenderableWidget(new Bouton(x0 + x, y0 + y, l, h, texte, genre, theme, action));
    }

    private Bouton secondaire(String texte, int x, int y, int h, int px, Runnable action) {
        int l = Kit.largeur(texte, px, true) + 16;
        return bouton(Bouton.Genre.SECONDAIRE, texte, x, y, l, h, action).taille(px);
    }

    private static int largeurBouton(String texte, int px) { return Kit.largeur(texte, px, true) + 16; }

    private EditBox champ(int x, int y, int l, int h, int px, String valeur, String indice, int max, Consumer<String> rappel) {
        int yt = y + (h - Kit.hauteur(px) + 1) / 2 - Kit.decalage(px);
        EditBox e = addRenderableWidget(new EditBox(font, x0 + x + 6, y0 + yt, l - 12, 9, Component.literal(indice)));
        e.setBordered(false);
        e.setMaxLength(max);
        e.setTextColor(theme.texte());
        e.setTextShadow(false);
        e.addFormatter((s, curseur) -> Kit.formater(s, px));
        e.setHint(Kit.texte(indice, px, false).withColor(theme.doux()));
        e.setValue(valeur == null ? "" : valeur);
        e.setResponder(rappel);
        return e;
    }

    /** Fond d'un champ de saisie (maquette : noir 35 %, liseré blanc 12 %). */
    private void fondChamp(GuiGraphicsExtractor g, int x, int y, int l, int h) {
        Kit.plein(g, x0 + x, y0 + y, l, h, 0x59000000);
        Kit.contour(g, x0 + x, y0 + y, l, h, 0x1FFFFFFF);
    }

    // ---------- Construction ----------

    @Override
    protected void init() {
        theme = Theme.charger(fr.maxence.chantier.Chantier.MODID, "chantier");
        ConfigPayload c = config();
        configVue = c;
        if (c == null) envoyer("config", "");
        creation = c != null && !c.dansChantier();
        if (titreSaisi == null && c != null) titreSaisi = c.titre();
        if (lienSaisi == null && c != null) lienSaisi = c.lien();
        if (creation) {
            x0 = (width - 260) / 2;
            y0 = (height - 168) / 2;
            addRenderableWidget(fr.maxence.pixelpotes.ui.Bouton.fermer(x0, y0, 260, theme, this::onClose));
            initCreation();
            return;
        }
        x0 = (width - L) / 2;
        y0 = (height - H) / 2;
        addRenderableWidget(fr.maxence.pixelpotes.ui.Bouton.fermer(x0, y0, L, theme, this::onClose));
        if (c == null) return;
        // Onglets en pastille + « ? »
        bouton(Bouton.Genre.SECONDAIRE, "?", L - G - 17, 8, 17, 17, () -> minecraft.gui.setScreen(new TutoScreen(this))).taille(14);
        String[] noms = {"Plan", "Matériaux", "Équipe", "Schémas"};
        int x = debutOnglets();
        for (int i = 0; i < noms.length; i++) {
            Onglet o = Onglet.values()[i];
            int l = Kit.largeur(noms[i], 12, true) + 16;
            bouton(Bouton.Genre.ONGLET, noms[i], x, 9, l, 15, () -> aller(o)).choisi(onglet == o);
            x += l + 3;
        }
        switch (onglet) {
            case PLAN -> initPlan();
            case MATERIAUX -> initMateriaux();
            case EQUIPE -> initEquipe();
            case SCHEMAS -> initSchemas();
        }
    }

    private int debutOnglets() {
        int l = 0;
        for (String s : new String[]{"Plan", "Matériaux", "Équipe", "Schémas"}) l += Kit.largeur(s, 12, true) + 16;
        return L - G - 17 - 7 - l - 3 * 3;
    }

    private void aller(Onglet o) {
        onglet = o;
        dernierOnglet = o;
        defilement = 0;
        confirmerSuppression = false;
        rebuildWidgets();
    }

    // ---------- Nouveau chantier ----------

    private void initCreation() {
        champ(13, 50, 234, 21, 13, titreSaisi, "Ex. Underground Farm", 40, v -> titreSaisi = v);
        int lc = largeurBouton("Comment ça marche ?", 12);
        bouton(Bouton.Genre.PRINCIPAL, "Créer le chantier", 13, 115, 234 - 5 - lc, 23,
                () -> envoyer("creer", titreSaisi == null ? "" : titreSaisi));
        bouton(Bouton.Genre.SECONDAIRE, "Comment ça marche ?", 247 - lc, 115, lc, 23,
                () -> minecraft.gui.setScreen(new TutoScreen(this)));
    }

    private void dessinerCreation(GuiGraphicsExtractor g) {
        int x = x0, y = y0;
        Kit.plein(g, x + 13, y + 13, 22, 22, theme.accent());
        g.item(new ItemStack(Items.STONE_BRICKS), x + 16, y + 16);
        Kit.ecrire(g, "NOUVEAU CHANTIER", 20, true, x + 42, y + 15, theme.texte());
        Kit.ecrire(g, "Tu n'as pas encore de chantier", 12, false, x + 42, y + 28, theme.doux());
        Kit.ecrire(g, "NOM DU CHANTIER", 11, true, x + 13, y + 43, theme.doux());
        String[] etapes = {"Choisis un schéma", "Place l'hologramme", "Construis, le % suit"};
        for (int i = 0; i < 3; i++) {
            int cx = x + 13 + i * 80;
            Kit.carte(g, cx, y + 79, 74, 28, false, theme);
            Kit.ecrire(g, String.valueOf(i + 1), 16, true, cx + 5, y + 84, theme.accent());
            Kit.ecrire(g, etapes[i], 11, true, cx + 5, y + 97, theme.texte());
        }
        String bas = !message.isEmpty() ? message : "Tu pourras ensuite ajouter qui tu veux (ou rester seul).";
        Kit.ecrireCentre(g, Kit.couper(bas, 11, false, 234), 11, false, x + 130, y + 147, message.isEmpty() ? theme.doux() : theme.accent());
    }

    // ---------- Plan ----------

    private void initPlan() {
        int lr = largeurBouton("Relire", 12) - 2;
        bouton(Bouton.Genre.PRINCIPAL, "Sur le terrain", G, BAS - 22, 150 - 4 - lr, 22, () -> minecraft.gui.setScreen(new HoloScreen(this)));
        bouton(Bouton.Genre.SECONDAIRE, "Relire", G + 150 - lr, BAS - 22, lr, 22, () -> envoyer("actualiser", ""));
        if (!Hologramme.place()) {
            bouton(Bouton.Genre.PRINCIPAL, "Choisir un schéma", VX + (VW - 110) / 2, VY + VH / 2 + 6, 110, 20, () -> aller(Onglet.SCHEMAS)).taille(13);
            return;
        }
        int n = Hologramme.plan.sy;
        bouton(Bouton.Genre.PETIT, "−", VX + 8, VY + 8, 14, 14, () -> { vueCouche = vueCouche <= -1 ? n - 1 : vueCouche - 1; });
        bouton(Bouton.Genre.PETIT, "+", VX + 6 + 81 - 16, VY + 8, 14, 14, () -> { vueCouche = vueCouche >= n - 1 ? -1 : vueCouche + 1; });
        int yb = VY + VH - 6 - 17;
        bouton(Bouton.Genre.SECONDAIRE, "", VX + 6, yb, 17, 17, () -> vueRotation = (vueRotation + 3) % 4).symbole("tourner_gauche");
        bouton(Bouton.Genre.SECONDAIRE, "", VX + 26, yb, 17, 17, () -> vueRotation = (vueRotation + 1) % 4).symbole("tourner_droite");
        String t = vueConstruit ? "Tout le plan" : "Seulement le construit";
        bouton(Bouton.Genre.SECONDAIRE, t, VX + 46, yb, Kit.largeur(t, 11, true) + 12, 17, () -> {
            vueConstruit = !vueConstruit;
            rebuildWidgets();
        }).taille(11);
    }

    /** Lignes « reste à poser » : bloc, posés, total (plan placé) ou en stock / requis (liste seule). */
    record Reste(ItemStack objet, String nom, int fait, int total) {}

    static List<Reste> restes() {
        List<Reste> liste = new ArrayList<>();
        if (Hologramme.place()) {
            for (Map.Entry<Item, int[]> e : Hologramme.parBloc().entrySet()) {
                ItemStack pile = new ItemStack(e.getKey());
                liste.add(new Reste(pile, pile.getHoverName().getString(), e.getValue()[0], e.getValue()[1]));
            }
        } else if (EtatRecu.get() != null) {
            for (EtatPayload.Ligne l : EtatRecu.get().lignes()) {
                ItemStack pile = pile(l.item());
                liste.add(new Reste(pile, pile.isEmpty() ? l.item() : pile.getHoverName().getString(), Math.min(l.possede(), l.requis()), l.requis()));
            }
        }
        // D'abord ce qui reste (le plus gros reste en premier), puis ce qui est fini
        liste.sort((a, b) -> {
            boolean fa = a.fait >= a.total, fb = b.fait >= b.total;
            if (fa != fb) return fa ? 1 : -1;
            return Integer.compare(b.total - b.fait, a.total - a.fait);
        });
        return liste;
    }

    static ItemStack pile(String id) {
        Identifier i = Identifier.tryParse(id);
        if (i == null || !BuiltInRegistries.ITEM.containsKey(i)) return ItemStack.EMPTY;
        return new ItemStack(BuiltInRegistries.ITEM.getValue(i));
    }

    private void dessinerPlan(GuiGraphicsExtractor g, ConfigPayload c) {
        int x = x0, y = y0;
        boolean place = Hologramme.place();
        int poses = place ? Hologramme.blocsPoses() : 0, total = place ? Hologramme.blocsTotal() : 0;
        int pourcent = place ? (total == 0 ? 0 : (int) Math.floor(poses * 100.0 / total)) : c.pourcent();
        Kit.section(g, "AVANCEMENT", x + G, y + HAUT, theme);
        String sous = place ? quantite(poses) + " blocs posés sur " + quantite(total) : "Selon tes coffres";
        Kit.ecrire(g, Kit.couper(sous, 11, false, 100), 11, false, x + G, y + 52, theme.doux());
        Kit.ecrireDroite(g, pourcent + " %", 30, true, x + G + 150, y + 45, theme.accent());
        Kit.barre(g, x + G, y + 63, 150, 4, pourcent / 100f, theme);
        Kit.ecrire(g, place ? "RESTE À POSER" : "IL MANQUE (À TROUVER)", 11, true, x + G, y + 77, theme.doux());
        List<Reste> restes = restes();
        int ry = y + 86;
        if (restes.isEmpty()) {
            Kit.ecrire(g, "Rien pour l'instant.", 12, false, x + G, ry + 4, theme.doux());
        }
        for (int i = 0; i < Math.min(5, restes.size()); i++) {
            Reste r = restes.get(i);
            boolean fini = r.fait >= r.total;
            if (!r.objet.isEmpty()) Kit.objet(g, r.objet, x + G, ry + 4, 12);
            Kit.ecrire(g, Kit.couper(r.nom, 12, true, 100), 12, true, x + G + 17, ry + 4, fini ? theme.doux() : theme.texte());
            if (fini) {
                int ln = Kit.largeur(Kit.couper(r.nom, 12, true, 100), 12, true);
                g.fill(x + G + 17, ry + 6, x + G + 17 + ln, ry + 7, theme.doux());
            }
            int lb = 97;
            Kit.plein(g, x + G + 17, ry + 12, lb, 2, 0x1AFFFFFF);
            int rempli = Math.round(lb * (r.total == 0 ? 0 : Math.min(1f, r.fait / (float) r.total)));
            if (rempli >= 2) Kit.plein(g, x + G + 17, ry + 12, rempli, 2, fini ? VERT : theme.accent());
            if (fini) {
                Kit.symbole(g, "coche", x + G + 150 - 8, ry + 5, 8, VERT);
            } else {
                Kit.ecrireDroite(g, quantite(r.total - r.fait), 12, true, x + G + 150, ry + 7, theme.texte());
            }
            for (int d = 0; d < 150; d += 4) g.fill(x + G + d, ry + 19, x + G + Math.min(150, d + 2), ry + 20, 0x1FFFFFFF);
            ry += 20;
        }
        if (restes.size() > 5) {
            Kit.ecrire(g, "+ " + (restes.size() - 5) + " autres dans Matériaux", 11, false, x + G, ry + 4, theme.doux());
        }
    }

    /** Fond plein écran des écrans du chantier : papier bleu de plan quadrillé. */
    static void fondPlan(GuiGraphicsExtractor g, int largeur, int hauteur) {
        g.fill(0, 0, largeur, hauteur, 0xF0123A63);
        quadrillage(g, 0, 0, largeur, hauteur, 0);
    }

    /** Fond bleu de plan quadrillé (lignes fines tous les 8, plus marquées tous les 40). */
    static void quadrillage(GuiGraphicsExtractor g, int x, int y, int l, int h, int marge) {
        for (int i = 8; i < l - marge; i += 8) {
            if (i < marge) continue;
            g.fill(x + i, y + marge, x + i + 1, y + h - marge, i % 40 == 0 ? 0x24FFFFFF : 0x12FFFFFF);
        }
        for (int j = 8; j < h - marge; j += 8) {
            if (j < marge) continue;
            g.fill(x + marge, y + j, x + l - marge, y + j + 1, j % 40 == 0 ? 0x24FFFFFF : 0x12FFFFFF);
        }
    }

    private void fondVue(GuiGraphicsExtractor g) {
        int x = x0 + VX, y = y0 + VY;
        Kit.plein(g, x, y, VW, VH, BLEU_PLAN);
        quadrillage(g, x, y, VW, VH, 3);
        Kit.contour(g, x, y, VW, VH, 0x1FFFFFFF);
        if (!Hologramme.place()) return;
        // Maquette 3D (rendue en image, recalculée quand l'avancement ou la vue change)
        Scene s = scenePlan();
        if (s != null && !s.vide()) apercuPlan.dessiner(g, cleScene, s, x + 8, y + 26, VW - 16, VH - 52);
        // Habillage des contrôles (fond sombre sous les boutons)
        Kit.plein(g, x + 6, y + 6, 81, 18, 0xBF0A1626);
        Kit.contour(g, x + 6, y + 6, 81, 18, 0x1FFFFFFF);
        int yb = y + VH - 6 - 17;
        String t = vueConstruit ? "Tout le plan" : "Seulement le construit";
        Kit.plein(g, x + 6, yb, 17, 17, 0xBF0A1626);
        Kit.plein(g, x + 26, yb, 17, 17, 0xBF0A1626);
        Kit.plein(g, x + 46, yb, Kit.largeur(t, 11, true) + 12, 17, 0xBF0A1626);
    }

    private Scene scenePlan() {
        String cle = System.identityHashCode(Hologramme.plan) + "|" + vueRotation + "|" + vueCouche + "|" + vueConstruit;
        boolean vueChangee = !cleScene.startsWith(cle + "#");
        long maintenant = System.currentTimeMillis();
        String complete = cle + "#" + Hologramme.faitsVersion;
        if (scenePlan == null || vueChangee || (!cleScene.equals(complete) && maintenant - derniereScene > 2000)) {
            apercuPlan.liberer();
            scenePlan = Scene.depuisPlan(Hologramme.plan, Hologramme.faits, vueRotation, vueCouche, vueConstruit);
            cleScene = complete;
            derniereScene = maintenant;
        }
        return scenePlan;
    }

    private void textesVue(GuiGraphicsExtractor g) {
        int x = x0 + VX, y = y0 + VY;
        if (!Hologramme.place()) {
            Kit.ecrireCentre(g, "Aucun plan placé sur le terrain", 13, true, x + VW / 2, y + VH / 2 - 22, theme.texte());
            Kit.ecrireCentre(g, "Choisis un schéma, puis place-le avec l'hologramme.", 11, false, x + VW / 2, y + VH / 2 - 11, TEXTE_INFO);
            return;
        }
        var plan = Hologramme.plan;
        String couche = vueCouche < 0 ? "Toutes couches" : "Couche " + (vueCouche + 1) + " / " + plan.sy;
        Kit.ecrireCentre(g, couche, 11, true, x + 6 + 41, y + 13, theme.texte());
        // Légende
        String[] noms = {"Construit", "À construire", "Couche choisie"};
        int lmax = 0;
        for (String n : noms) lmax = Math.max(lmax, Kit.largeur(n, 10, true));
        int lw = 5 + 5 + 3 + lmax + 5, lx = x + VW - 6 - lw, ly = y + 6;
        Kit.plein(g, lx, ly, lw, 31, 0x990A1626);
        for (int i = 0; i < 3; i++) {
            int sy = ly + 4 + i * 8;
            switch (i) {
                case 0 -> { g.fill(lx + 5, sy, lx + 10, sy + 5, 0xFF8F8F8F); }
                case 1 -> contour1(g, lx + 5, sy, 5, 5, Scene.CONTOUR_PLAN);
                default -> { g.fill(lx + 5, sy, lx + 10, sy + 5, 0x33FF8A3D); contour1(g, lx + 5, sy, 5, 5, Scene.CONTOUR_COUCHE); }
            }
            Kit.ecrire(g, noms[i], 10, true, lx + 13, sy + 1, 0xFFDFE7F0);
        }
        // Cartouche
        String l1 = "PROJET : " + Hologramme.nom.toUpperCase(Locale.ROOT);
        String l2 = Hologramme.largeur() + " × " + Hologramme.profondeur() + " × " + plan.sy
                + " · X " + Hologramme.origine.getX() + " · Z " + Hologramme.origine.getZ();
        l1 = Kit.couper(l1, 10, true, 110);
        int cw = Math.max(Kit.largeur(l1, 10, true), Kit.largeur(l2, 10, true)) + 10;
        int cx = x + VW - 6 - cw, cy = y + VH - 6 - 19;
        g.fill(cx, cy, cx + cw, cy + 19, 0x660A1626);
        contour1(g, cx, cy, cw, 19, 0xBFFFFFFF);
        Kit.ecrire(g, l1, 10, true, cx + 5, cy + 4, theme.texte());
        Kit.ecrire(g, l2, 10, true, cx + 5, cy + 11, 0xA6FFFFFF);
    }

    private static void contour1(GuiGraphicsExtractor g, int x, int y, int l, int h, int c) {
        g.fill(x, y, x + l, y + 1, c);
        g.fill(x, y + h - 1, x + l, y + h, c);
        g.fill(x, y, x + 1, y + h, c);
        g.fill(x + l - 1, y, x + l, y + h, c);
    }

    // ---------- Matériaux ----------

    private record Ligne(ItemStack objet, String nom, int poses, int total, int stock, boolean plan) {
        int reste() { return Math.max(0, total - poses); }
        int manque() { return Math.max(0, reste() - stock); }
        boolean fini() { return plan ? poses >= total : stock >= total; }
    }

    private void initMateriaux() {
        int l1 = Kit.largeur("Blocs du plan", 12, true) + 14, l2 = Kit.largeur("À récolter", 12, true) + 14;
        bouton(Bouton.Genre.FILTRE, "Blocs du plan", G + 2, 45, l1, 15, () -> { recolte = false; defilement = 0; rebuildWidgets(); }).choisi(!recolte);
        bouton(Bouton.Genre.FILTRE, "À récolter", G + 5 + l1, 45, l2, 15, () -> { recolte = true; defilement = 0; rebuildWidgets(); }).choisi(recolte);
        champ(L - G - 110, 44, 110, 17, 12, rechercheSaisie, "Chercher un bloc…", 40, v -> { rechercheSaisie = v; defilement = 0; });
        int lr = largeurBouton("Relire", 12);
        bouton(Bouton.Genre.SECONDAIRE, "Relire", L - G - 5 - lr, 219, lr, 17, () -> envoyer("actualiser", ""));
        // Liste à gauche de l'écran : taille et nombre de lignes
        int xt = G + 7 + Kit.largeur("LISTE À L'ÉCRAN", 10, true) + 10;
        int xl = xt + Kit.largeur("Taille", 11, true) + 4;
        barre.clear();
        barre.add(bouton(Bouton.Genre.PETIT, "−", xl, 222, 11, 11, () -> ReglagesClient.tailleListe(ReglagesClient.tailleListe() - 10)));
        barre.add(bouton(Bouton.Genre.PETIT, "+", xl + 11 + 34, 222, 11, 11, () -> ReglagesClient.tailleListe(ReglagesClient.tailleListe() + 10)));
        int xn = xl + 11 + 34 + 11 + 12, xnl = xn + Kit.largeur("Lignes", 11, true) + 4;
        barre.add(bouton(Bouton.Genre.PETIT, "−", xnl, 222, 11, 11, () -> ReglagesClient.lignesListe(ReglagesClient.lignesListe() - 1)));
        barre.add(bouton(Bouton.Genre.PETIT, "+", xnl + 11 + 24, 222, 11, 11, () -> ReglagesClient.lignesListe(ReglagesClient.lignesListe() + 1)));
    }

    private List<Ligne> lignes() {
        EtatPayload etat = EtatRecu.get();
        List<Ligne> liste = new ArrayList<>();
        if (recolte) {
            if (etat != null) for (EtatPayload.Ligne l : etat.recolte()) {
                ItemStack p = pile(l.item());
                liste.add(new Ligne(p, p.isEmpty() ? l.item() : p.getHoverName().getString(), 0, l.requis(), 0, false));
            }
            liste.sort((x, y) -> Integer.compare(y.total(), x.total()));
        } else {
            Map<String, int[]> stock = new LinkedHashMap<>(); // id -> {requis, possédé}
            if (etat != null) for (EtatPayload.Ligne l : etat.lignes()) stock.put(l.item(), new int[]{l.requis(), l.possede()});
            if (Hologramme.place()) {
                Set<String> vus = new HashSet<>();
                for (Map.Entry<Item, int[]> e : Hologramme.parBloc().entrySet()) {
                    Item item = e.getKey();
                    String id = BuiltInRegistries.ITEM.getKey(item).toString();
                    int[] s = stock.get(id);
                    ItemStack p = new ItemStack(item);
                    String nom = p.getHoverName().getString();
                    if (!vus.add(id)) continue;
                    liste.add(new Ligne(p, nom, e.getValue()[0], e.getValue()[1], s == null ? 0 : s[1], true));
                }
                // Ce que la liste demande en plus du plan (portes, lits…) : suivi par le stock
                for (Map.Entry<String, int[]> e : stock.entrySet()) {
                    if (vus.contains(e.getKey())) continue;
                    ItemStack p = pile(e.getKey());
                    liste.add(new Ligne(p, p.isEmpty() ? e.getKey() : p.getHoverName().getString(), 0, e.getValue()[0], e.getValue()[1], false));
                }
            } else {
                for (Map.Entry<String, int[]> e : stock.entrySet()) {
                    ItemStack p = pile(e.getKey());
                    liste.add(new Ligne(p, p.isEmpty() ? e.getKey() : p.getHoverName().getString(), 0, e.getValue()[0], e.getValue()[1], false));
                }
            }
            liste.sort((a, b) -> {
                if (a.fini() != b.fini()) return a.fini() ? 1 : -1;
                if (a.manque() != b.manque()) return Integer.compare(b.manque(), a.manque());
                return Integer.compare(b.total(), a.total());
            });
        }
        String r = sansAccents(rechercheSaisie);
        if (!r.isBlank()) liste.removeIf(l -> !sansAccents(l.nom()).contains(r.strip()));
        return liste;
    }

    private static String sansAccents(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private static final int LIGNES_VISIBLES = 6;

    /** Boutons « Liste à l'écran » : pendant qu'on les règle, l'écran s'efface pour voir la vraie liste. */
    private final List<Bouton> barre = new ArrayList<>();
    private int sourisX, sourisY;

    /** Souris sur la ligne « Liste à l'écran » de l'onglet Matériaux. */
    private boolean apercuListe(int mx, int my) {
        if (onglet != Onglet.MATERIAUX || creation || config() == null) return false;
        return mx >= x0 + G && mx < x0 + L - G - largeurBouton("Relire", 12) - 8 && my >= y0 + 214 && my < y0 + 241;
    }

    private void dessinerMateriaux(GuiGraphicsExtractor g) {
        int x = x0, y = y0;
        int l1 = Kit.largeur("Blocs du plan", 12, true) + 14, l2 = Kit.largeur("À récolter", 12, true) + 14;
        Kit.plein(g, x + G, y + 43, l1 + l2 + 7, 19, 0x4D000000);
        fondChamp(g, L - G - 110, 44, 110, 17);
        int xi = x + G + 6, xPoses = x + 288, xStock = x + 333, xEtat = x + L - G - 6;
        int yh = y + 70;
        Kit.ecrire(g, "BLOC", 10, true, xi + 20, yh, theme.doux());
        Kit.ecrireDroite(g, recolte ? "QUANTITÉ" : Hologramme.place() ? "POSÉS" : "REQUIS", 10, true, xPoses, yh, theme.doux());
        if (!recolte) {
            Kit.ecrireDroite(g, "EN STOCK", 10, true, xStock, yh, theme.doux());
            Kit.ecrireDroite(g, "ÉTAT", 10, true, xEtat, yh, theme.doux());
        }
        List<Ligne> liste = lignes();
        int max = Math.max(0, liste.size() - LIGNES_VISIBLES);
        defilement = Math.max(0, Math.min(max, defilement));
        if (liste.isEmpty()) {
            String vide = EtatRecu.get() == null ? "Chargement…"
                    : !rechercheSaisie.isBlank() ? "Aucun bloc ne correspond."
                    : recolte ? "Rien à récolter : la liste est vide." : "Pas encore de liste : choisis un schéma dans l'onglet Schémas.";
            Kit.ecrire(g, vide, 12, false, xi, y + 82, theme.doux());
        }
        int ry = y + 77;
        for (int i = defilement; i < Math.min(liste.size(), defilement + LIGNES_VISIBLES); i++) {
            Ligne l = liste.get(i);
            boolean fini = !recolte && l.fini();
            if (!fini) Kit.plein(g, x + G, ry, L - 2 * G - 4, 19, 0x08FFFFFF);
            if (!l.objet().isEmpty()) Kit.objet(g, l.objet(), xi, ry + 3, 12);
            Kit.ecrire(g, Kit.couper(l.nom(), 12, true, xPoses - 50 - xi - 20), 12, true, xi + 20, ry + 7, fini ? theme.doux() : theme.texte());
            if (recolte) {
                Kit.ecrireDroite(g, quantite(l.total()), 12, true, xPoses, ry + 7, theme.texte());
            } else {
                String p = l.plan() ? quantite(l.poses()) + " / " + quantite(l.total()) : quantite(l.total());
                Kit.ecrireDroite(g, p, 12, true, xPoses, ry + 7, theme.texte());
                Kit.ecrireDroite(g, quantite(l.stock()), 12, true, xStock, ry + 7, theme.doux());
                if (fini) {
                    int lt = Kit.largeur("fini", 11, true);
                    Kit.ecrireDroite(g, "fini", 11, true, xEtat, ry + 7, VERT);
                    Kit.symbole(g, "coche", xEtat - lt - 9, ry + 6, 7, VERT);
                } else if (l.manque() == 0) {
                    Kit.ecrireDroite(g, "assez en stock", 11, true, xEtat, ry + 7, VERT);
                } else {
                    Kit.ecrireDroite(g, "il manque " + quantite(l.manque()), 11, true, xEtat, ry + 7, theme.accent());
                }
            }
            ry += 20;
        }
        // Barre de défilement
        if (max > 0) {
            int haut = y + 77, h = LIGNES_VISIBLES * 20 - 1;
            int hb = Math.max(12, h * LIGNES_VISIBLES / liste.size());
            int yb = haut + (h - hb) * defilement / max;
            Kit.plein(g, x + L - G - 2, yb, 2, hb, 0x40FFFFFF);
        }
        // Bandeau d'aide
        Kit.carte(g, x + G, y + 214, L - 2 * G, 27, false, theme);
        ligneListe(g);
        // Ce que veulent dire les colonnes
        String aide = recolte ? "Les matières premières à aller chercher, moins ton stock et ce qui est déjà posé."
                : "« En stock » = les coffres choisis + l'inventaire des membres. « Posés » = vus sur le terrain.";
        Kit.ecrire(g, Kit.couper(aide, 10, false, L - 2 * G - 12), 10, false, x + G + 6, y + 206, theme.doux());
    }

    /** Textes de la ligne « Liste à l'écran » (taille, lignes). */
    private void ligneListe(GuiGraphicsExtractor g) {
        int x = x0, y = y0;
        Kit.ecrire(g, "LISTE À L'ÉCRAN", 10, true, x + G + 7, y + 226, theme.doux());
        int xt = G + 7 + Kit.largeur("LISTE À L'ÉCRAN", 10, true) + 10;
        Kit.ecrire(g, "Taille", 11, true, x + xt, y + 226, theme.texte());
        int xl = xt + Kit.largeur("Taille", 11, true) + 4;
        Kit.ecrireCentre(g, ReglagesClient.tailleListe() + " %", 12, true, x + xl + 11 + 17, y + 226, theme.texte());
        int xn = xl + 11 + 34 + 11 + 12, xnl = xn + Kit.largeur("Lignes", 11, true) + 4;
        Kit.ecrire(g, "Lignes", 11, true, x + xn, y + 226, theme.texte());
        Kit.ecrireCentre(g, String.valueOf(ReglagesClient.lignesListe()), 12, true, x + xnl + 11 + 12, y + 226, theme.texte());
        if (!apercuListe(sourisX, sourisY)) {
            Kit.ecrireDroite(g, "survole pour voir", 10, false, x + L - G - largeurBouton("Relire", 12) - 10, y + 226, theme.doux());
        }
    }

    // ---------- Équipe ----------

    private List<String> membres(ConfigPayload c) {
        List<String> l = new ArrayList<>();
        for (String m : c.membres().split(",")) if (!m.isBlank()) l.add(m.strip());
        return l;
    }

    private boolean suisChef(ConfigPayload c) {
        List<String> m = membres(c);
        return !m.isEmpty() && minecraft.player != null && m.get(0).equalsIgnoreCase(minecraft.player.getGameProfile().name());
    }

    private void initEquipe() {
        ConfigPayload c = config();
        // Nom
        int lok = largeurBouton("OK", 12);
        champ(G, 67, 229 - 4 - lok, 17, 12, titreSaisi, "Nom du chantier", 40, v -> titreSaisi = v);
        bouton(Bouton.Genre.SECONDAIRE, "OK", G + 229 - lok, 67, lok, 17, () -> envoyer("titre", titreSaisi == null ? "" : titreSaisi));
        // Coffres
        int lv = largeurBouton("Vider", 12);
        bouton(Bouton.Genre.CARTE, c.selection() ? "Terminer la sélection" : "Choisir les coffres", G, 100, 229 - 4 - lv, 17, () -> {
            if (config() != null && config().selection()) {
                envoyer("selection_off", "");
            } else {
                envoyer("selection_on", "");
                onClose(); // ferme l'écran pour pouvoir cliquer sur les coffres
            }
        }).choisi(true).centrer(true).taille(12);
        bouton(Bouton.Genre.SECONDAIRE, "Vider", G + 229 - lv, 100, lv, 17, () -> envoyer("vider_coffres", ""));
        // Zone danger
        int lb = (229 - 8) / 3;
        bouton(Bouton.Genre.SECONDAIRE, c.masque() ? "Afficher" : "Masquer", G, 222, lb, 19, () -> envoyer(config().masque() ? "afficher" : "masquer", ""));
        bouton(Bouton.Genre.SECONDAIRE, "Quitter", G + lb + 4, 222, lb, 19, () -> envoyer("quitter", ""));
        bouton(Bouton.Genre.DANGER, confirmerSuppression ? "Sûr ?" : "Supprimer", G + 2 * (lb + 4), 222, 229 - 2 * (lb + 4), 19, () -> {
            if (confirmerSuppression) {
                envoyer("arreter", "");
                confirmerSuppression = false;
            } else {
                confirmerSuppression = true;
                rebuildWidgets();
            }
        });
        // Membres
        int la = largeurBouton("Ajouter", 12) - 4;
        champ(256, 63, 136 - 4 - la, 17, 12, pseudoSaisi, "Pseudo d'un joueur connecté", 16, v -> pseudoSaisi = v);
        bouton(Bouton.Genre.SECONDAIRE, "Ajouter", 392 - la, 63, la, 17, () -> {
            envoyer("ajouter", pseudoSaisi);
            pseudoSaisi = "";
            rebuildWidgets();
        });
        List<String> m = membres(c);
        boolean chef = suisChef(c);
        for (int i = 1; i < Math.min(m.size(), 5); i++) {
            String nom = m.get(i);
            if (chef) bouton(Bouton.Genre.PETIT, "×", 379, 85 + i * 21 + 4, 11, 11, () -> envoyer("retirer_membre", nom)).taille(13);
        }
        // Party (Open Parties and Claims)
        if (!c.party().isEmpty()) {
            boolean lie = !"-".equals(c.party());
            String t = lie ? "Délier" : "Lier ma party";
            int l = Kit.largeur(t, 11, true) + 10;
            bouton(Bouton.Genre.SECONDAIRE, t, 386 - l, 213, l, 15, () -> envoyer(lie ? "delier_party" : "lier_party", "")).taille(11);
        }
    }

    private void dessinerEquipe(GuiGraphicsExtractor g, ConfigPayload c) {
        int x = x0, y = y0;
        Kit.section(g, "CHANTIER", x + G, y + HAUT, theme);
        Kit.ecrire(g, "NOM", 11, true, x + G, y + 59, theme.doux());
        fondChamp(g, G, 67, 229 - 4 - largeurBouton("OK", 12), 17);
        Kit.ecrire(g, "COFFRES", 11, true, x + G, y + 92, theme.doux());
        String coffres = c.coffres() == 0 ? "Aucun coffre : seuls les inventaires des membres comptent."
                : c.coffres() + " coffre" + (c.coffres() > 1 ? "s" : "") + " choisi" + (c.coffres() > 1 ? "s" : "") + " (+ inventaires des membres)";
        Kit.ecrire(g, Kit.couper(coffres, 11, false, 229), 11, false, x + G, y + 121, theme.doux());
        Kit.carte(g, x + G, y + 133, 229, 24, false, theme);
        Kit.symbole(g, "info", x + G + 6, y + 140, 9, theme.doux());
        String aide = c.selection() ? "Sélection en cours : clique droit sur un coffre pour l'ajouter ou le retirer."
                : "« Choisir les coffres », puis clic droit sur un coffre pour l'ajouter ou le retirer.";
        Kit.paragraphe(g, aide, 11, x + G + 21, y + 138, 229 - 27, TEXTE_INFO);
        Kit.ecrire(g, "ZONE DANGER", 11, true, x + G, y + 211, theme.doux());
        // Colonne Membres
        Kit.plein(g, x + 249, y + HAUT, 150, 198, 0x40000000);
        Kit.section(g, "MEMBRES", x + 256, y + 50, theme);
        fondChamp(g, 256, 63, 136 - 4 - (largeurBouton("Ajouter", 12) - 4), 17);
        List<String> m = membres(c);
        boolean chef = suisChef(c);
        for (int i = 0; i < Math.min(m.size(), 5); i++) {
            int ry = y + 85 + i * 21;
            Kit.carte(g, x + 256, ry, 136, 18, false, theme);
            visage(g, m.get(i), x + 261, ry + 4, 10);
            Kit.ecrire(g, Kit.couper(m.get(i), 12, true, 70), 12, true, x + 277, ry + 7, theme.texte());
            String role = i == 0 ? "chef" : "membre";
            int xr = x + (i > 0 && chef ? 375 : 387);
            Kit.ecrireDroite(g, role, 11, true, xr, ry + 7, i == 0 ? theme.accent() : theme.doux());
        }
        if (m.size() > 5) Kit.ecrire(g, "+ " + (m.size() - 5) + " autres", 11, false, x + 256, y + 85 + 5 * 21 + 2, theme.doux());
        if (!c.party().isEmpty()) {
            boolean lie = !"-".equals(c.party());
            int px = x + 256, py = y + 208;
            if (lie) {
                Kit.plein(g, px, py, 136, 26, 0x1A5BD16B);
                Kit.contour(g, px, py, 136, 26, 0x595BD16B);
                Kit.rond(g, px + 6, py + 11, 4, VERT);
                Kit.ecrire(g, "Lié à la party", 12, true, px + 15, py + 7, theme.texte());
                Kit.ecrire(g, Kit.couper(c.party() + " · ajout auto", 11, false, 70), 11, false, px + 15, py + 16, theme.doux());
            } else {
                Kit.carte(g, px, py, 136, 26, false, theme);
                Kit.ecrire(g, "Pas de party liée", 12, true, px + 7, py + 7, theme.texte());
                Kit.ecrire(g, "Ses membres rejoignent seuls", 11, false, px + 7, py + 16, theme.doux());
            }
        }
    }

    /** Visage du joueur s'il est connecté (sinon une tête générique). */
    private void visage(GuiGraphicsExtractor g, String nom, int x, int y, int taille) {
        PlayerInfo info = minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfoIgnoreCase(nom);
        if (info != null) {
            PlayerFaceExtractor.extractRenderState(g, info.getSkin(), x, y, taille);
        } else {
            Kit.objet(g, new ItemStack(Items.PLAYER_HEAD), x - 1, y - 1, taille + 2);
        }
    }

    // ---------- Schémas ----------

    private static final int CW = 62, CH = 66, CY = 68;

    private List<GaleriePayload.Entree> entrees() {
        GaleriePayload g = GalerieRecue.get();
        return g == null ? List.of() : g.entrees();
    }

    private int nbElements() { return mesSchemas ? fichiers.size() : entrees().size(); }

    private int pages() { return Math.max(1, (nbElements() + 3) / 4); }

    private void listerFichiers() {
        fichiers.clear();
        Path dossier = FMLPaths.GAMEDIR.get().resolve("schematics");
        if (!Files.isDirectory(dossier)) return;
        try (Stream<Path> s = Files.walk(dossier, 3)) {
            s.filter(LecteurLitematic::estSchema).sorted().forEach(fichiers::add);
        } catch (IOException e) {
            dire("Impossible de lire le dossier schematics.");
        }
    }

    private void initSchemas() {
        if (!galerieDemandee) { envoyer("galerie", ""); galerieDemandee = true; }
        galerieVue = GalerieRecue.get();
        listerFichiers();
        page = Math.max(0, Math.min(page, pages() - 1));
        int l1 = Kit.largeur("Galerie du serveur", 12, true) + 14, l2 = Kit.largeur("Mes schémas", 12, true) + 14;
        bouton(Bouton.Genre.FILTRE, "Galerie du serveur", G + 2, 45, l1, 15, () -> { mesSchemas = false; page = 0; rebuildWidgets(); }).choisi(!mesSchemas);
        bouton(Bouton.Genre.FILTRE, "Mes schémas", G + 5 + l1, 45, l2, 15, () -> { mesSchemas = true; page = 0; rebuildWidgets(); }).choisi(mesSchemas);
        // Pages
        bouton(Bouton.Genre.PETIT, "‹", G + 264 - 13 - 30 - 13, 46, 13, 13, () -> { page--; rebuildWidgets(); }).actif(page > 0).taille(14);
        bouton(Bouton.Genre.PETIT, "›", G + 264 - 13, 46, 13, 13, () -> { page++; rebuildWidgets(); }).actif(page < pages() - 1).taille(14);
        // Cartes (un clic n'importe où sur la carte la choisit)
        for (int k = 0; k < 4; k++) {
            int i = page * 4 + k;
            if (i >= nbElements()) break;
            int cx = G + k * (CW + 5);
            boolean choisie;
            Runnable action;
            if (mesSchemas) {
                Path f = fichiers.get(i);
                choisie = f.equals(choixFichier);
                action = () -> { choixFichier = f; confirmerRetrait = false; rebuildWidgets(); };
            } else {
                String id = entrees().get(i).id();
                choisie = id.equals(choixGalerie);
                action = () -> { choixGalerie = id; confirmerRetrait = false; rebuildWidgets(); };
                if (fr.maxence.chantier.VolumeRecu.get(id) == null && volumesDemandes.add(id)) envoyer("galerie_volume", id);
            }
            bouton(Bouton.Genre.CARTE, "", cx, CY, CW, CH, action).choisi(choisie);
        }
        // Google Sheets
        int lc = largeurBouton("Charger", 12);
        champ(G + 6, 218, 264 - 12 - 4 - lc, 17, 12, lienSaisi, "Colle le lien Google Sheets", 512, v -> lienSaisi = v);
        bouton(Bouton.Genre.SECONDAIRE, "Charger", G + 264 - 6 - lc, 218, lc, 17, () -> {
            envoyer("lien", lienSaisi == null ? "" : lienSaisi);
            dire("Chargement de la liste…");
        });
        // Sélection
        int rx = 291, rl = 101;
        if (mesSchemas && choixFichier != null && fichiers.contains(choixFichier)) {
            bouton(Bouton.Genre.PRINCIPAL, "Utiliser pour mon chantier", rx, 192, rl, 21, this::utiliserFichier).taille(13);
            bouton(Bouton.Genre.SECONDAIRE, "Partager dans la galerie", rx, 217, rl, 17, () -> partager(choixFichier)).taille(11);
        } else if (!mesSchemas && entreeChoisie() != null) {
            GaleriePayload.Entree e = entreeChoisie();
            bouton(Bouton.Genre.PRINCIPAL, "Utiliser pour mon chantier", rx, 192, rl, 21, this::utiliserGalerie).taille(13);
            int dl = (rl - 4) / 2;
            bouton(Bouton.Genre.SECONDAIRE, "Modifier", rx, 217, dl, 17, () ->
                    minecraft.gui.setScreen(new FicheScreen(this, "Modifier la fiche", e.nom(), e.description(), "Enregistrer",
                            (nom, description) -> envoyer("galerie_modifier", e.id() + "\n" + nom + "\n" + description))
                            .apercu(sceneGalerie(e.id()), "par " + e.auteur() + " · " + quantite(totalBlocs(e)) + " blocs"))).taille(11);
            bouton(Bouton.Genre.SECONDAIRE, confirmerRetrait ? "Sûr ?" : "Retirer", rx + dl + 4, 217, rl - dl - 4, 17, () -> {
                if (confirmerRetrait) {
                    envoyer("galerie_supprimer", e.id());
                    choixGalerie = null;
                    confirmerRetrait = false;
                } else {
                    confirmerRetrait = true;
                }
                rebuildWidgets();
            }).taille(11);
        } else if (mesSchemas && fichiers.isEmpty()) {
            bouton(Bouton.Genre.SECONDAIRE, "Trouver des schémas", rx, 217, rl, 17,
                    () -> ConfirmLinkScreen.confirmLinkNow(this, URI.create("https://www.minecraft-schematics.com/"))).taille(11);
        }
    }

    private GaleriePayload.Entree entreeChoisie() {
        if (choixGalerie == null) return null;
        for (GaleriePayload.Entree e : entrees()) if (e.id().equals(choixGalerie)) return e;
        return null;
    }

    private void utiliserFichier() {
        Path f = choixFichier;
        String erreur = SchemaScreen.envoyer(f);
        if (erreur != null) { dire(erreur); return; }
        erreur = Hologramme.charger(f);
        if (erreur != null) { dire(erreur); return; }
        minecraft.gui.setScreen(null); // l'hologramme suit le viseur : on le pose sur le terrain
    }

    private void utiliserGalerie() {
        GaleriePayload.Entree e = entreeChoisie();
        if (e == null) return;
        // Le serveur charge la liste et envoie l'hologramme au groupe ; il apparaît devant toi et suit ton regard
        Hologramme.suivreJusqua = System.currentTimeMillis() + 15_000;
        envoyer("galerie_utiliser", e.id());
        minecraft.gui.setScreen(null);
    }

    private void partager(Path fichier) {
        try {
            GaleriePayload.Entree e = SchemaScreen.preparer(fichier);
            if (e == null) { dire("Ce schéma ne contient aucun bloc."); return; }
            LecteurLitematic.Plan planComplet = LecteurLitematic.lirePlan(fichier);
            byte[] volume = Volume.encoder(planComplet);
            byte[] complet = Volume.encoderComplet(planComplet);
            Volume.Grille gr = Volume.decoder(volume);
            minecraft.gui.setScreen(new FicheScreen(this, "Partager dans la galerie", e.nom(), "", "Partager",
                    (nom, description) -> {
                        // Le plan complet d'abord (pour l'hologramme de ceux qui l'utiliseront), puis la fiche
                        int morceau = 30_000, n = (complet.length + morceau - 1) / morceau;
                        for (int i = 0; i < n; i++) {
                            ClientPacketDistributor.sendToServer(new fr.maxence.chantier.GaleriePlanPayload(i, n,
                                    java.util.Arrays.copyOfRange(complet, i * morceau, Math.min(complet.length, (i + 1) * morceau))));
                        }
                        ClientPacketDistributor.sendToServer(new fr.maxence.chantier.PartagePayload(new GaleriePayload.Entree(
                                "", nom, "", description, e.largeur(), e.hauteur(), e.apercu(), e.lignes()), volume));
                        dire("Envoi de « " + nom + " » dans la galerie commune…");
                        mesSchemas = false;
                    }).apercu(gr == null ? null : Scene.depuis(gr, 0), "par toi · " + quantite(totalBlocs(e)) + " blocs"));
        } catch (IOException | RuntimeException ex) {
            dire("Lecture impossible : " + ex.getMessage());
        }
    }

    /** Grille 3D d'un fichier de schéma, lue en arrière-plan (null tant qu'elle n'est pas prête). */
    private static Volume.Grille grilleFichier(Path f) {
        CompletableFuture<Volume.Grille> futur = GRILLES_FICHIERS.computeIfAbsent(f, k -> CompletableFuture.supplyAsync(() -> {
            try {
                return Volume.decoder(Volume.encoder(LecteurLitematic.lirePlan(k)));
            } catch (IOException | RuntimeException e) {
                return null;
            }
        }));
        return futur.isDone() ? futur.getNow(null) : null;
    }

    private Scene sceneFichier(Path f) {
        Volume.Grille g = grilleFichier(f);
        if (g == null) return null;
        return scenes.computeIfAbsent("f:" + f, k -> Scene.depuis(g, 0));
    }

    private Scene sceneGalerie(String id) {
        byte[] d = fr.maxence.chantier.VolumeRecu.get(id);
        if (d == null) return null;
        Scene s = scenes.get("g:" + id);
        if (s == null) {
            Volume.Grille g = Volume.decoder(d);
            if (g == null) return null;
            s = Scene.depuis(g, 0);
            scenes.put("g:" + id, s);
        }
        return s;
    }

    private static int totalBlocs(GaleriePayload.Entree e) {
        int total = 0;
        for (EtatPayload.Ligne l : e.lignes()) total += l.requis();
        return total;
    }

    private static String nomFichier(Path f) {
        return f.getFileName().toString().replaceAll("(?i)\\.(litematic|schem|nbt)$", "");
    }

    private void apercuBoite(GuiGraphicsExtractor g, String cle, Scene s, int x, int y, int l, int h) {
        Kit.plein(g, x, y, l, h, BLEU_PLAN);
        quadrillage(g, x, y, l, h, 2);
        if (s == null) {
            Kit.ecrireCentre(g, "…", 12, true, x + l / 2, y + h / 2 - 2, theme.doux());
        } else {
            apercus.dessiner(g, cle, s, x + 2, y + 2, l - 4, h - 4);
        }
    }

    private void dessinerSchemas(GuiGraphicsExtractor g) {
        int x = x0, y = y0;
        int l1 = Kit.largeur("Galerie du serveur", 12, true) + 14, l2 = Kit.largeur("Mes schémas", 12, true) + 14;
        Kit.plein(g, x + G, y + 43, l1 + l2 + 7, 19, 0x4D000000);
        Kit.ecrireCentre(g, (page + 1) + " / " + pages(), 11, true, x + G + 264 - 13 - 15, y + 50, theme.doux());
        // Cartes
        int n = nbElements();
        if (n == 0) {
            String vide = mesSchemas ? "Aucun schéma dans ton dossier « schematics ». Glisse un fichier .litematic, .schem ou .nbt dans la fenêtre."
                    : GalerieRecue.get() == null ? "Chargement de la galerie…" : "La galerie est vide : partage un de tes schémas.";
            Kit.paragraphe(g, vide, 12, x + G, y + CY + 4, 264, theme.doux());
        }
        for (int k = 0; k < 4; k++) {
            int i = page * 4 + k;
            if (i >= n) break;
            int cx = x + G + k * (CW + 5), cy = y + CY;
            String nom, sous, cle;
            Scene s;
            if (mesSchemas) {
                Path f = fichiers.get(i);
                nom = nomFichier(f);
                Volume.Grille gr = grilleFichier(f);
                sous = gr == null ? "lecture…" : "Mon dossier";
                s = sceneFichier(f);
                cle = "f:" + f;
            } else {
                GaleriePayload.Entree e = entrees().get(i);
                nom = e.nom();
                int total = 0;
                for (EtatPayload.Ligne l : e.lignes()) total += l.requis();
                sous = "par " + e.auteur() + " · " + quantite(total) + " blocs";
                s = sceneGalerie(e.id());
                cle = "g:" + e.id();
            }
            apercuBoite(g, cle, s, cx + 1, cy + 1, CW - 2, 47);
            Kit.ecrire(g, Kit.couper(nom, 12, true, CW - 10), 12, true, cx + 5, cy + 52, theme.texte());
            Kit.ecrire(g, Kit.couper(sous, 10, false, CW - 10), 10, false, cx + 5, cy + 60, theme.doux());
        }
        // Message
        if (!message.isEmpty()) Kit.ecrire(g, Kit.couper(message, 11, true, 264), 11, true, x + G, y + 197, theme.accent());
        // Google Sheets
        Kit.carte(g, x + G, y + 206, 264, 35, false, theme);
        Kit.ecrire(g, "OU UNE LISTE GOOGLE SHEETS", 10, true, x + G + 6, y + 211, theme.doux());
        fondChamp(g, G + 6, 218, 264 - 12 - 4 - largeurBouton("Charger", 12), 17);
        // Colonne Sélection
        int rx = x + 284;
        Kit.plein(g, rx, y + HAUT, 115, 198, 0x40000000);
        Kit.section(g, "SÉLECTION", rx + 7, y + 50, theme);
        String nom = null, description = null, cle = null;
        Scene s = null;
        List<EtatPayload.Ligne> lignes = List.of();
        if (mesSchemas && choixFichier != null && fichiers.contains(choixFichier)) {
            nom = nomFichier(choixFichier);
            description = "Fichier de ton dossier « schematics ». « Utiliser » charge sa liste et son hologramme.";
            s = sceneFichier(choixFichier);
            cle = "f:" + choixFichier;
        } else if (!mesSchemas && entreeChoisie() != null) {
            GaleriePayload.Entree e = entreeChoisie();
            nom = e.nom();
            description = e.description().isBlank() ? "Partagé par " + e.auteur() + "." : e.description();
            s = sceneGalerie(e.id());
            cle = "g:" + e.id();
            lignes = new ArrayList<>(e.lignes());
            lignes.sort((a, b) -> Integer.compare(b.requis(), a.requis()));
        }
        if (nom == null) {
            Kit.paragraphe(g, "Choisis un schéma à gauche pour voir ce qu'il faut et l'utiliser.", 11, rx + 7, y + 64, 101, theme.doux());
            return;
        }
        apercuBoite(g, cle, s, rx + 7, y + 62, 101, 60);
        Kit.ecrire(g, Kit.couper(nom, 14, true, 101), 14, true, rx + 7, y + 128, theme.texte());
        List<String> desc = couperLignes(description, 11, 101, 3);
        for (int i = 0; i < desc.size(); i++) Kit.ecrire(g, desc.get(i), 11, false, rx + 7, y + 138 + i * 8, TEXTE_INFO);
        // Pastilles : les 3 blocs les plus demandés
        int cx = rx + 7, cy = y + 138 + desc.size() * 8 + 4;
        for (int i = 0; i < Math.min(3, lignes.size()); i++) {
            EtatPayload.Ligne l = lignes.get(i);
            String q = quantite(l.requis());
            int w = 3 + 8 + 2 + Kit.largeur(q, 10, true) + 4;
            if (cx + w > rx + 108) break;
            Kit.plein(g, cx, cy, w, 11, 0x0FFFFFFF);
            ItemStack p = pile(l.item());
            if (!p.isEmpty()) Kit.objet(g, p, cx + 3, cy + 1, 8);
            Kit.ecrire(g, q, 10, true, cx + 13, cy + 4, theme.texte());
            cx += w + 3;
        }
    }

    /** Coupe un texte en lignes (au plus max, la dernière finit par « … » si besoin). */
    static List<String> couperLignes(String texte, int px, int largeur, int max) {
        List<String> lignes = new ArrayList<>();
        StringBuilder courante = new StringBuilder();
        for (String mot : texte.strip().split("\\s+")) {
            String essai = courante.isEmpty() ? mot : courante + " " + mot;
            if (Kit.largeur(essai, px, false) <= largeur) { courante = new StringBuilder(essai); continue; }
            if (!courante.isEmpty()) lignes.add(courante.toString());
            courante = new StringBuilder(mot);
            if (lignes.size() == max) break;
        }
        if (lignes.size() < max && !courante.isEmpty()) lignes.add(courante.toString());
        if (lignes.size() > max) lignes = lignes.subList(0, max);
        if (lignes.size() == max) {
            String fin = lignes.get(max - 1);
            lignes.set(max - 1, Kit.couper(fin, px, false, largeur));
        }
        return lignes;
    }

    // ---------- Dessin ----------

    @Override
    public void tick() {
        super.tick();
        if (!ReglagesClient.tutoVu()) { // première ouverture : le tutoriel d'abord
            ReglagesClient.marquerTutoVu();
            minecraft.gui.setScreen(new TutoScreen(this));
            return;
        }
        if (!message.isEmpty() && System.currentTimeMillis() > messageJusqua) message = "";
        ConfigPayload c = config();
        if (c != configVue) {
            if (c != null && !c.message().isEmpty() && (configVue == null || !c.message().equals(configVue.message()))) dire(c.message());
            // On attend la fin de la saisie pour ne pas effacer ce qui est tapé
            if (!(getFocused() instanceof EditBox e && e.isFocused())) {
                if (c != null && (configVue == null || !c.titre().equals(configVue.titre()))) titreSaisi = c.titre();
                if (c != null && !c.dansChantier()) confirmerSuppression = false;
                rebuildWidgets();
            }
        }
        if (onglet == Onglet.SCHEMAS && !creation && GalerieRecue.get() != galerieVue) rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        ConfigPayload c = config();
        if (creation) {
            fondPlan(g, width, height);
            Kit.panneau(g, x0, y0, 260, 168, theme);
            fondChamp(g, 13, 50, 234, 21);
            super.extractRenderState(g, mouseX, mouseY, delta);
            dessinerCreation(g);
            return;
        }
        sourisX = mouseX;
        sourisY = mouseY;
        if (apercuListe(mouseX, mouseY)) {
            // Aperçu : seule la ligne de réglage reste, le jeu et la vraie liste se voient derrière
            for (var w : children()) if (w instanceof net.minecraft.client.gui.components.AbstractWidget a) a.visible = barre.contains(w);
            Kit.plein(g, x0 + G, y0 + 214, L - 2 * G, 27, 0xF00A1626);
            Kit.contour(g, x0 + G, y0 + 214, L - 2 * G, 27, 0x1FFFFFFF);
            super.extractRenderState(g, mouseX, mouseY, delta);
            ligneListe(g);
            return;
        }
        for (var w : children()) if (w instanceof net.minecraft.client.gui.components.AbstractWidget a) a.visible = true;
        fondPlan(g, width, height);
        Kit.panneau(g, x0, y0, L, H, theme);
        Kit.separateur(g, x0, y0 + 33, L);
        int od = debutOnglets();
        Kit.plein(g, x0 + od - 2, y0 + 7, L - G - 17 - 5 - od + 2, 19, 0x4D000000);
        if (c != null && onglet == Onglet.PLAN) fondVue(g);
        super.extractRenderState(g, mouseX, mouseY, delta);
        enTete(g, c);
        if (c == null) {
            Kit.ecrire(g, "Chargement…", 12, false, x0 + G, y0 + HAUT, theme.doux());
            return;
        }
        switch (onglet) {
            case PLAN -> { dessinerPlan(g, c); textesVue(g); }
            case MATERIAUX -> dessinerMateriaux(g);
            case EQUIPE -> dessinerEquipe(g, c);
            case SCHEMAS -> dessinerSchemas(g);
        }
    }

    /** Le fond est déjà dessiné (papier de plan) : pas de flou du jeu par-dessus. */
    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) { }

    private void enTete(GuiGraphicsExtractor g, ConfigPayload c) {
        ItemStack icone = new ItemStack(switch (onglet) {
            case PLAN -> Items.STONE_BRICKS;
            case MATERIAUX -> Items.CHEST;
            case EQUIPE -> Items.PLAYER_HEAD;
            case SCHEMAS -> Items.MAP;
        });
        Kit.icone(g, icone, x0 + G, y0 + 8, theme);
        Kit.ecrire(g, "CHANTIER", 17, true, x0 + 35, y0 + 9, theme.texte());
        String sous;
        if (!message.isEmpty()) {
            sous = message;
        } else if (c == null) {
            sous = "";
        } else {
            int n = membres(c).size();
            String base = c.titre() + " · " + n + " membre" + (n > 1 ? "s" : "");
            sous = switch (onglet) {
                case PLAN -> base + (Hologramme.place() ? " · suivi en direct" : "");
                case MATERIAUX -> c.titre() + (Hologramme.place() ? " · calculé depuis le plan" : " · d'après la liste");
                case EQUIPE -> base;
                case SCHEMAS -> "Choisir le plan à construire";
            };
        }
        Kit.ecrire(g, Kit.couper(sous, 11, !message.isEmpty(), debutOnglets() - 45), 11, !message.isEmpty(),
                x0 + 35, y0 + 20, message.isEmpty() ? theme.doux() : theme.accent());
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (onglet == Onglet.MATERIAUX && !creation) {
            defilement = Math.max(0, defilement - (int) Math.signum(vertical) * 2);
            return true;
        }
        if (onglet == Onglet.SCHEMAS && !creation && vertical != 0) {
            int avant = page;
            page = Math.max(0, Math.min(pages() - 1, page - (int) Math.signum(vertical)));
            if (page != avant) rebuildWidgets();
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    /** Glisser un schéma dans la fenêtre l'importe. */
    @Override
    public void onFilesDrop(List<Path> deposes) {
        dire(SchemaScreen.deposer(deposes));
        if (onglet == Onglet.SCHEMAS) rebuildWidgets();
    }

    @Override
    public void removed() {
        super.removed();
        apercus.liberer();
        apercuPlan.liberer();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    static String quantite(int n) {
        return n >= 10_000 ? String.format(Locale.FRENCH, "%,d", n).replace(' ', ' ').replace(' ', ' ') : String.valueOf(n);
    }
}
