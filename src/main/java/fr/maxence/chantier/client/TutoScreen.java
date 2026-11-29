package fr.maxence.chantier.client;

import fr.maxence.pixelpotes.ui.Bouton;
import fr.maxence.pixelpotes.ui.Kit;
import fr.maxence.pixelpotes.ui.Theme;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Tutoriel du chantier (maquette ChTuto) : illustration sur papier de plan à gauche, explications avec
 * de vraies icônes à droite, points d'avancement en haut, Passer / Retour / Suivant en bas.
 */
public class TutoScreen extends Screen {
    private static final int L = 410, H = 250, G = 11;
    private static final int IX = 11, IY = 43, IL = 150, IH = 167, TX = 172, TL = L - G - TX;

    /** Une ligne : icône d'objet (ou pastille de couleur, ou touche) + texte. */
    private record Ligne(Item icone, int couleur, KeyMapping touche, String texte) {
        static Ligne de(Item icone, String texte) { return new Ligne(icone, 0, null, texte); }
        static Ligne couleur(int couleur, String texte) { return new Ligne(null, couleur, null, texte); }
        static Ligne touche(KeyMapping touche, String texte) { return new Ligne(null, 0, touche, texte); }
    }

    private record Etape(String court, String titre, Item icone, List<Ligne> lignes) {}

    private static List<Etape> etapes() {
        return List.of(
                new Etape("Bienvenue", "Bienvenue sur Chantier", Items.BRICKS, List.of(
                        Ligne.de(Items.CHEST, "Suis une construction : ce qu'il faut, ce qui est posé, ce qui manque."),
                        Ligne.de(Items.MAP, "Le plan vient d'un schéma (.litematic, .schem, .nbt) ou d'un Google Sheets."),
                        Ligne.de(Items.PLAYER_HEAD, "Seul ou en groupe : chaque chantier a ses membres."),
                        Ligne.de(Items.SPYGLASS, "La liste reste affichée à gauche de l'écran pendant que tu joues."))),
                new Etape("Créer et inviter", "Créer et inviter", Items.NAME_TAG, List.of(
                        Ligne.de(Items.NAME_TAG, "Touche H (ou bouton « Chantier » de l'inventaire), puis donne un nom."),
                        Ligne.de(Items.PLAYER_HEAD, "Onglet Équipe : ajoute tes amis connectés avec leur pseudo."),
                        Ligne.de(Items.CHEST, "« Choisir les coffres », puis clic droit dessus : ils comptent dans le stock."),
                        Ligne.de(Items.BARRIER, "Quitter te retire ; Supprimer efface le chantier pour tout le monde."))),
                new Etape("Choisir un schéma", "Choisir un schéma", Items.MAP, List.of(
                        Ligne.de(Items.MAP, "Onglet Schémas : la galerie du serveur ou tes propres fichiers."),
                        Ligne.de(Items.ITEM_FRAME, "Glisse un .litematic, .schem ou .nbt dans la fenêtre pour l'ajouter."),
                        Ligne.de(Items.WRITABLE_BOOK, "« Partager dans la galerie » : tout le serveur pourra l'utiliser."),
                        Ligne.de(Items.EMERALD, "« Utiliser pour mon chantier » charge la liste et l'hologramme."))),
                new Etape("Sur le terrain", "Construire sur le terrain", Items.GLASS, List.of(
                        Ligne.de(Items.SPYGLASS, "L'hologramme apparaît devant toi et suit ton regard : clique pour le poser."),
                        Ligne.couleur(0xFF9EC0E8, "Bleu : encore à poser. Rouge : un autre bloc est à la place."),
                        Ligne.de(Items.SLIME_BALL, "Bien posé : le fantôme disparaît et le % monte tout seul."),
                        Ligne.de(Items.COMPASS, "Seuls les blocs à moins de 40 blocs s'affichent."))),
                new Etape("Une couche à la fois", "Une couche à la fois", Items.SCAFFOLDING, List.of(
                        Ligne.de(Items.LADDER, "Couche − et + : un seul étage affiché à la fois."),
                        Ligne.de(Items.COMPASS, "Avancer, Gauche, Monter… déplacent l'hologramme d'un bloc."),
                        Ligne.de(Items.STRUCTURE_BLOCK, "« Tourner » l'oriente d'un quart de tour."),
                        Ligne.de(Items.RECOVERY_COMPASS, "« Partager » : tout le groupe voit le même hologramme."))),
                new Etape("Avancement", "Suivre l'avancement", Items.BOOK, List.of(
                        Ligne.de(Items.FILLED_MAP, "Onglet Plan : la maquette 3D montre ce qui est déjà construit."),
                        Ligne.de(Items.CHEST, "Onglet Matériaux : posés, en stock et ce qui manque, bloc par bloc."),
                        Ligne.de(Items.IRON_PICKAXE, "« À récolter » : les matières premières à aller chercher."),
                        Ligne.de(Items.EMERALD, "À 100 %, le chantier est terminé !"))),
                new Etape("Les touches", "Les touches", Items.OAK_SIGN, List.of(
                        Ligne.touche(Touches.OUVRIR, "Ouvrir Chantier."),
                        Ligne.touche(Touches.COUCHE_HAUT, "Hologramme : couche au-dessus."),
                        Ligne.touche(Touches.COUCHE_BAS, "Hologramme : couche en dessous."),
                        Ligne.de(Items.WRITABLE_BOOK, "À changer dans Options, Commandes, Chantier."))));
    }

    private final Screen parent;
    private final List<Etape> liste = etapes();
    private int etape;
    private Theme theme = Theme.DEFAUT;
    private int x0, y0;

    public TutoScreen(Screen parent) {
        super(Component.literal("Comment ça marche"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        theme = Theme.charger(fr.maxence.chantier.Chantier.MODID, "chantier");
        x0 = (width - L) / 2;
        y0 = (height - H) / 2;
        addRenderableWidget(fr.maxence.pixelpotes.ui.Bouton.fermer(x0, y0, L, theme, this::onClose));
        int yb = H - 9 - 20;
        boolean derniere = etape == liste.size() - 1;
        String suivant = derniere ? "Terminer" : "Suivant";
        int ls = Kit.largeur(suivant, 14, true) + 30, lr = Kit.largeur("Retour", 12, true) + 22;
        int lp = Kit.largeur("Passer le tutoriel", 12, true) + 8;
        addRenderableWidget(new Bouton(x0 + G - 4, y0 + yb, lp, 20, "Passer le tutoriel", Bouton.Genre.FILTRE, theme, this::onClose));
        addRenderableWidget(new Bouton(x0 + L - G - ls - 5 - lr, y0 + yb, lr, 20, "Retour", Bouton.Genre.SECONDAIRE, theme,
                () -> { etape--; rebuildWidgets(); })).actif(etape > 0);
        addRenderableWidget(new Bouton(x0 + L - G - ls, y0 + yb, ls, 20, suivant, Bouton.Genre.PRINCIPAL, theme,
                () -> { if (derniere) onClose(); else { etape++; rebuildWidgets(); } }));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) { }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        ChantierScreen.fondPlan(g, width, height);
        Kit.panneau(g, x0, y0, L, H, theme);
        Kit.separateur(g, x0, y0 + 33, L);
        Etape e = liste.get(etape);
        // Illustration
        int ix = x0 + IX, iy = y0 + IY;
        Kit.plein(g, ix, iy, IL, IH, 0xFF123A63);
        ChantierScreen.quadrillage(g, ix, iy, IL, IH, 3);
        Kit.contour(g, ix, iy, IL, IH, 0x1FFFFFFF);
        g.enableScissor(ix + 2, iy + 2, ix + IL - 2, iy + IH - 2);
        illustrer(g, etape, ix, iy, IL, IH);
        g.disableScissor();
        super.extractRenderState(g, mouseX, mouseY, delta);
        // En-tête
        Kit.icone(g, new ItemStack(e.icone()), x0 + G, y0 + 8, theme);
        Kit.ecrire(g, "COMMENT ÇA MARCHE", 17, true, x0 + 35, y0 + 9, theme.texte());
        Kit.ecrire(g, "Étape " + (etape + 1) + " sur " + liste.size() + " · " + e.court(), 11, false, x0 + 35, y0 + 20, theme.doux());
        // Points d'avancement
        int xp = x0 + L - G;
        for (int i = liste.size() - 1; i >= 0; i--) {
            int l = i == etape ? 9 : 4;
            xp -= l;
            int c = i == etape ? theme.accent() : i < etape ? Theme.alpha(theme.accent(), 115) : 0x2EFFFFFF;
            Kit.plein(g, xp, y0 + 15, l, 4, c);
            xp -= 3;
        }
        // Explications
        int x = x0 + TX, y = y0 + 44;
        Kit.section(g, "ÉTAPE " + (etape + 1), x, y, theme);
        Kit.ecrire(g, e.titre(), 20, true, x, y + 9, theme.texte());
        int ly = y0 + 70;
        for (Ligne l : e.lignes()) {
            int lt = 18;
            if (l.touche() != null) {
                String nom = l.touche().getKey().getDisplayName().getString();
                lt = Math.max(18, Kit.largeur(nom, 11, true) + 10);
                Kit.plein(g, x, ly, lt, 18, 0x14FFFFFF);
                Kit.contour(g, x, ly, lt, 18, 0x40FFFFFF);
                Kit.ecrireCentre(g, nom, 11, true, x + lt / 2, ly + 7, theme.texte());
            } else {
                Kit.plein(g, x, ly, 18, 18, Theme.alpha(theme.accent(), 36));
                Kit.contour(g, x, ly, 18, 18, Theme.alpha(theme.accent(), 89));
                if (l.couleur() != 0) {
                    Kit.plein(g, x + 5, ly + 5, 8, 8, l.couleur());
                } else {
                    Kit.objet(g, new ItemStack(l.icone()), x + 3, ly + 3, 12);
                }
            }
            int tx = x + lt + 7, tw = TL - lt - 7;
            List<String> morceaux = ChantierScreen.couperLignes(l.texte(), 13, tw, 2);
            int ty = morceaux.size() == 1 ? ly + 7 : ly + 3;
            for (String m : morceaux) {
                Kit.ecrire(g, m, 13, false, tx, ty, 0xFFDFE7F0);
                ty += 8;
            }
            ly += 26;
        }
    }

    // ---------- Illustrations ----------

    private void illustrer(GuiGraphicsExtractor g, int n, int x, int y, int l, int h) {
        switch (n) {
            case 0 -> maison().dessinerCentre(g, x, y, l, h, 11);
            case 1 -> equipe(g, x, y, l, h);
            case 2 -> cartes(g, x, y, l, h);
            case 3 -> mur().dessinerCentre(g, x, y, l, h, 12);
            case 4 -> couches().dessinerCentre(g, x, y, l, h, 12);
            case 5 -> avancement(g, x, y, l, h);
            default -> touches(g, x, y, l, h);
        }
    }

    /** Petite maison en cours : murs posés, toit encore en fantôme. */
    private static Scene maison() {
        Scene s = new Scene().ilot(5, 5);
        for (int yy = 0; yy < 2; yy++) for (int xx = 1; xx <= 3; xx++) for (int zz = 1; zz <= 3; zz++) {
            boolean bord = xx == 1 || xx == 3 || zz == 1 || zz == 3;
            if (!bord) continue;
            boolean coin = (xx == 1 || xx == 3) && (zz == 1 || zz == 3);
            if (!coin && xx == 2 && zz == 3 && yy < 2) continue; // la porte
            if (coin) s.bloc(xx, yy, zz, Scene.BUCHE_DESSUS, Scene.BUCHE); else s.bloc(xx, yy, zz, Scene.PLANCHES);
        }
        for (int xx = 1; xx <= 3; xx++) for (int zz = 1; zz <= 3; zz++) s.fantome(xx, 2, zz, Scene.PLANCHES);
        return s;
    }

    /** Un mur : blocs posés, fantômes à poser, un bloc faux en rouge. */
    private static Scene mur() {
        Scene s = new Scene().ilot(5, 3);
        for (int yy = 0; yy < 3; yy++) {
            s.bloc(0, yy, 1, Scene.BUCHE_DESSUS, Scene.BUCHE);
            s.bloc(4, yy, 1, Scene.BUCHE_DESSUS, Scene.BUCHE);
        }
        s.bloc(1, 0, 1, Scene.BRIQUES);
        s.faux(2, 0, 1, Scene.PAVES);
        s.bloc(3, 0, 1, Scene.BRIQUES);
        s.bloc(1, 1, 1, Scene.BRIQUES);
        s.fantome(2, 1, 1, Scene.BRIQUES);
        s.fantome(3, 1, 1, Scene.BRIQUES);
        for (int xx = 1; xx <= 3; xx++) s.fantome(xx, 2, 1, Scene.BRIQUES);
        return s;
    }

    /** Une tour : la couche du bas posée, la couche en cours en fantôme, le reste à peine visible. */
    private static Scene couches() {
        Scene s = new Scene().ilot(4, 4);
        for (int xx = 0; xx < 3; xx++) for (int zz = 0; zz < 3; zz++) {
            s.bloc(xx, 0, zz, Scene.BRIQUES);
            s.fantome(xx, 1, zz, Scene.BRIQUES);
            s.vide(xx, 2, zz, 0x50FFFFFF);
            s.vide(xx, 3, zz, 0x50FFFFFF);
        }
        return s;
    }

    /** Trois membres, comme dans l'onglet Équipe. */
    private void equipe(GuiGraphicsExtractor g, int x, int y, int l, int h) {
        String[] noms = {"Alex", "Steve", "Faustine"};
        int cx = x + 12, cl = l - 24, cy = y + h / 2 - 34;
        for (int i = 0; i < 3; i++) {
            int ry = cy + i * 23;
            Kit.plein(g, cx, ry, cl, 19, 0xD90A1626);
            Kit.contour(g, cx, ry, cl, 19, 0x1FFFFFFF);
            Kit.objet(g, new ItemStack(Items.PLAYER_HEAD), cx + 5, ry + 4, 11);
            Kit.ecrire(g, noms[i], 12, true, cx + 21, ry + 7, theme.texte());
            Kit.ecrireDroite(g, i == 0 ? "chef" : "membre", 11, true, cx + cl - 6, ry + 7, i == 0 ? theme.accent() : theme.doux());
        }
    }

    /** Deux cartes de schémas, comme dans l'onglet Schémas. */
    private void cartes(GuiGraphicsExtractor g, int x, int y, int l, int h) {
        String[] noms = {"Maison", "Tour"};
        String[] sous = {"par Steve", "par Alex"};
        Scene[] scenes = {maison(), couches()};
        int cw = 62, ecart = 8, cx0 = x + (l - 2 * cw - ecart) / 2, cy = y + h / 2 - 33;
        for (int i = 0; i < 2; i++) {
            int cx = cx0 + i * (cw + ecart);
            Kit.plein(g, cx, cy, cw, 66, 0xE60A1626);
            Kit.contour(g, cx, cy, cw, 66, i == 0 ? theme.accent() : 0x1FFFFFFF);
            scenes[i].dessinerCentre(g, cx + 2, cy + 2, cw - 4, 45, 5);
            Kit.ecrire(g, noms[i], 12, true, cx + 5, cy + 52, theme.texte());
            Kit.ecrire(g, sous[i], 10, false, cx + 5, cy + 60, theme.doux());
        }
    }

    /** Mini onglet Plan : pourcentage, barre et trois blocs. */
    private void avancement(GuiGraphicsExtractor g, int x, int y, int l, int h) {
        int cx = x + 12, cl = l - 24, cy = y + h / 2 - 50;
        Kit.plein(g, cx, cy, cl, 100, 0xE60A1626);
        Kit.contour(g, cx, cy, cl, 100, 0x1FFFFFFF);
        Kit.section(g, "AVANCEMENT", cx + 7, cy + 8, theme);
        Kit.ecrireDroite(g, "62 %", 20, true, cx + cl - 7, cy + 7, theme.accent());
        Kit.barre(g, cx + 7, cy + 22, cl - 14, 3, 0.62f, theme);
        Item[] objets = {Items.STONE_BRICKS, Items.DARK_OAK_PLANKS, Items.GLASS};
        float[] parts = {0.8f, 0.4f, 1f};
        for (int i = 0; i < 3; i++) {
            int ry = cy + 32 + i * 21;
            Kit.objet(g, new ItemStack(objets[i]), cx + 7, ry, 12);
            Kit.plein(g, cx + 24, ry + 5, cl - 31, 2, 0x1AFFFFFF);
            Kit.plein(g, cx + 24, ry + 5, Math.max(2, Math.round((cl - 31) * parts[i])), 2, parts[i] >= 1f ? 0xFF5BD16B : theme.accent());
        }
    }

    /** Les touches, en grand. */
    private void touches(GuiGraphicsExtractor g, int x, int y, int l, int h) {
        KeyMapping[] t = {Touches.OUVRIR, Touches.COUCHE_HAUT, Touches.COUCHE_BAS};
        for (int i = 0; i < t.length; i++) {
            String nom = t[i].getKey().getDisplayName().getString();
            int lt = Math.max(40, Kit.largeur(nom, 14, true) + 20);
            int kx = x + l / 2 - lt / 2, ky = y + h / 2 - 40 + i * 28;
            Kit.plein(g, kx, ky, lt, 22, 0xE60A1626);
            Kit.contour(g, kx, ky, lt, 22, 0x59FFFFFF);
            Kit.ecrireCentre(g, nom, 14, true, kx + lt / 2, ky + 9, theme.texte());
        }
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
