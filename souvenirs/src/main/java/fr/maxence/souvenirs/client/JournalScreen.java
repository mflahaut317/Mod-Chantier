package fr.maxence.souvenirs.client;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import fr.maxence.pixelpotes.ui.Bouton;
import fr.maxence.pixelpotes.ui.Kit;
import fr.maxence.pixelpotes.ui.Theme;
import fr.maxence.souvenirs.Entree;
import fr.maxence.souvenirs.Paquets;
import fr.maxence.souvenirs.Recu;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * Le journal du serveur (maquette SvJournal) : la liste des souvenirs par jour à gauche, le souvenir choisi à droite
 * avec sa capture. 1 px de maquette = ½ unité d'interface (panneau de 410 × 250).
 */
public class JournalScreen extends Screen {
    private static final int L = 410, H = 250, G = 11, HAUT = 43, BAS = 241;
    private static final int LG = 145, XD = 163, LD = L - G - XD;
    private static final int ROUGE = 0xFFFF8F8F;

    private static final String[][] FILTRES = {
            {"tout", "Tout"}, {"exploit", "Exploits"}, {"mort", "Morts"},
            {"boss", "Boss & succès"}, {"chantier", "Chantiers"}, {"perso", "Perso"}};

    private static final SimpleDateFormat JOUR = new SimpleDateFormat("EEEE d MMMM", Locale.FRENCH);
    private static final SimpleDateFormat HEURE = new SimpleDateFormat("HH:mm", Locale.FRENCH);

    private static String filtre = "tout";
    private String choisi;
    private int defilement;
    private int versionVue = -1;
    private boolean confirmerSuppression;
    private String message = "";
    private final Map<String, Component> textes = new HashMap<>();
    private Theme theme = Theme.DEFAUT;
    private int x0, y0;

    /** Une ligne de la liste : titre du jour (entree == null) ou souvenir. */
    private record Ligne(String jour, Entree entree) {}

    public JournalScreen() {
        super(Component.literal("Journal du serveur"));
    }

    private List<Entree> visibles() {
        List<Entree> r = new ArrayList<>();
        List<Entree> toutes = Recu.entrees;
        for (int i = toutes.size() - 1; i >= 0; i--) {
            Entree e = toutes.get(i);
            boolean ok = switch (filtre) {
                case "tout" -> true;
                case "boss" -> e.type().equals("boss") || e.type().equals("succes");
                default -> e.type().equals(filtre);
            };
            if (ok) r.add(e);
        }
        return r;
    }

    private List<Ligne> lignes() {
        List<Ligne> r = new ArrayList<>();
        String dernier = "";
        for (Entree e : visibles()) {
            String jour = JOUR.format(new Date(e.date()));
            if (!jour.equals(dernier)) { r.add(new Ligne(jour, null)); dernier = jour; }
            r.add(new Ligne(jour, e));
        }
        return r;
    }

    private static int hauteur(Ligne l) { return l.entree() == null ? 11 : 21; }

    private Entree entreeChoisie() {
        if (choisi == null) return null;
        for (Entree e : Recu.entrees) if (e.id().equals(choisi)) return e;
        return null;
    }

    private Bouton bouton(Bouton.Genre g, String t, int x, int y, int l, int h, Runnable a) {
        return addRenderableWidget(new Bouton(x0 + x, y0 + y, l, h, t, g, theme, a));
    }

    /** Lignes de la liste qui tiennent à l'écran, à partir du défilement. */
    private int finListe(List<Ligne> liste) {
        int y = HAUT, i = defilement;
        while (i < liste.size() && y + hauteur(liste.get(i)) <= 213) { y += hauteur(liste.get(i)); i++; }
        return i;
    }

    @Override
    protected void init() {
        theme = Theme.charger(fr.maxence.souvenirs.Souvenirs.MODID, "souvenirs");
        x0 = (width - L) / 2;
        y0 = (height - H) / 2;
        addRenderableWidget(fr.maxence.pixelpotes.ui.Bouton.fermer(x0, y0, L, theme, this::onClose));
        versionVue = Recu.version;
        if (choisi == null && !visibles().isEmpty()) choisi = visibles().get(0).id();
        // Onglets (catégories)
        int x = L - G - 2;
        for (int i = FILTRES.length - 1; i >= 0; i--) {
            String cle = FILTRES[i][0];
            int l = Kit.largeur(FILTRES[i][1], 12, true) + 12;
            x -= l;
            bouton(Bouton.Genre.ONGLET, FILTRES[i][1], x, 9, l, 15, () -> { filtre = cle; defilement = 0; rebuildWidgets(); })
                    .choisi(cle.equals(filtre));
            x -= 3;
        }
        // Lignes cliquables (cartes)
        List<Ligne> liste = lignes();
        int y = HAUT;
        for (int i = defilement; i < finListe(liste); i++) {
            Ligne li = liste.get(i);
            if (li.entree() != null) {
                Entree e = li.entree();
                bouton(Bouton.Genre.CARTE, "", G, y, LG, 18, () -> {
                    choisi = e.id();
                    confirmerSuppression = false;
                    message = "";
                    rebuildWidgets();
                }).choisi(e.id().equals(choisi));
            }
            y += hauteur(li);
        }
        bouton(Bouton.Genre.PRINCIPAL, "+ Nouveau souvenir", G, BAS - 22, LG, 22, () -> minecraft.gui.setScreen(new NouveauScreen(this)));
        // Actions sur le souvenir choisi
        Entree e = entreeChoisie();
        if (e != null) {
            int yb = BAS - 7 - 18, xb = XD + 7, lb = LD - 14;
            String sup = confirmerSuppression ? "Sûr ?" : "Supprimer";
            int ls = Kit.largeur(sup, 12, true) + 16;
            int reste = lb - ls - 4;
            String choix = e.image() ? "Changer la capture" : "Choisir une capture";
            if (!e.image()) {
                int l1 = (reste - 4) / 2;
                bouton(Bouton.Genre.SECONDAIRE, "Dernière capture (F2)", xb, yb, l1, 18, () -> {
                    List<Path> captures = Photos.captures();
                    message = captures.isEmpty() ? "Aucune capture : appuie sur F2 en jeu d'abord." : Photos.envoyer(captures.get(0), e.id());
                }).taille(11);
                bouton(Bouton.Genre.SECONDAIRE, choix, xb + l1 + 4, yb, reste - l1 - 4, 18,
                        () -> minecraft.gui.setScreen(new CapturesScreen(this, e.id()))).taille(11);
            } else {
                bouton(Bouton.Genre.SECONDAIRE, choix, xb, yb, reste, 18, () -> minecraft.gui.setScreen(new CapturesScreen(this, e.id()))).taille(11);
            }
            bouton(Bouton.Genre.DANGER, sup, xb + lb - ls, yb, ls, 18, () -> {
                if (confirmerSuppression) {
                    ClientPacketDistributor.sendToServer(new Paquets.Demande("supprimer", e.id()));
                    choisi = null;
                }
                confirmerSuppression = !confirmerSuppression;
                rebuildWidgets();
            });
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (Recu.version != versionVue) rebuildWidgets(); // la liste vient d'arriver ou a changé
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        int avant = defilement;
        int max = Math.max(0, lignes().size() - 1);
        defilement = Math.max(0, Math.min(max, defilement - (int) Math.signum(vertical) * 2));
        if (avant != defilement) rebuildWidgets();
        return true;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) { }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        Kit.fond(g, width, height, theme);
        Kit.panneau(g, x0, y0, L, H, theme);
        Kit.separateur(g, x0, y0 + 33, L);
        int l = 0;
        for (String[] f : FILTRES) l += Kit.largeur(f[1], 12, true) + 12 + 3;
        Kit.plein(g, x0 + L - G - 2 - l - 2, y0 + 7, l + 4, 19, 0x4D000000);
        Kit.plein(g, x0 + XD, y0 + HAUT, LD, BAS - HAUT, 0x40000000);
        super.extractRenderState(g, mouseX, mouseY, delta);
        // En-tête
        Kit.icone(g, new ItemStack(Items.WRITABLE_BOOK), x0 + G, y0 + 8, theme);
        Kit.ecrire(g, "JOURNAL", 17, true, x0 + 35, y0 + 9, theme.texte());
        int n = Recu.entrees.size();
        Kit.ecrire(g, Kit.couper(n + " souvenir" + (n > 1 ? "s" : ""), 11, false, L - G - l - 45), 11, false, x0 + 35, y0 + 20, theme.doux());
        dessinerListe(g);
        dessinerSouvenir(g);
    }

    private void dessinerListe(GuiGraphicsExtractor g) {
        List<Ligne> liste = lignes();
        if (liste.isEmpty()) {
            Kit.paragraphe(g, "Rien ici pour l'instant : le journal se remplit tout seul.", 12, x0 + G, y0 + HAUT + 4, LG, theme.doux());
            return;
        }
        int y = y0 + HAUT;
        for (int i = defilement; i < finListe(liste); i++) {
            Ligne li = liste.get(i);
            if (li.entree() == null) {
                Kit.ecrire(g, li.jour().toUpperCase(Locale.FRENCH), 10, true, x0 + G, y + 3, theme.doux());
            } else {
                Entree e = li.entree();
                Kit.objet(g, icone(e), x0 + G + 5, y + 3, 12);
                String heure = HEURE.format(new Date(e.date()));
                int lh = Kit.largeur(heure, 11, false);
                Kit.ecrireDroite(g, heure, 11, false, x0 + G + LG - 5, y + 7, theme.doux());
                Kit.ecrire(g, Kit.couper(composant(e.titre()).getString(), 12, true, LG - 22 - lh - 8), 12, true, x0 + G + 21, y + 7,
                        e.type().equals("mort") ? ROUGE : theme.texte());
            }
            y += hauteur(li);
        }
        if (finListe(liste) < liste.size() || defilement > 0) {
            Kit.ecrireDroite(g, "molette ↕", 10, false, x0 + G + LG, y0 + 213, theme.doux());
        }
    }

    private void dessinerSouvenir(GuiGraphicsExtractor g) {
        Entree e = entreeChoisie();
        int x = x0 + XD + 7, lb = LD - 14;
        if (e == null) {
            Kit.paragraphe(g, "Choisis un souvenir à gauche.", 12, x, y0 + HAUT + 8, lb, theme.doux());
            return;
        }
        // Capture
        int py = y0 + HAUT + 7, ph = 95;
        Kit.plein(g, x, py, lb, ph, 0xFF10131A);
        if (e.image()) {
            Photos.Texture t = Photos.texture(e.id());
            if (t == null) {
                Kit.ecrireCentre(g, "Chargement de la capture…", 11, false, x + lb / 2, py + ph / 2 - 2, theme.doux());
            } else {
                // remplit le cadre (recadrée au centre), comme une photo
                float echelle = Math.max(lb / (float) t.largeur(), ph / (float) t.hauteur());
                int w = Math.round(lb / echelle), h = Math.round(ph / echelle);
                int u = (t.largeur() - w) / 2, v = (t.hauteur() - h) / 2;
                g.blit(RenderPipelines.GUI_TEXTURED, t.id(), x, py, u, v, lb, ph, w, h, t.largeur(), t.hauteur());
            }
        } else {
            Kit.ecrireCentre(g, "Pas encore de capture", 12, true, x + lb / 2, py + ph / 2 - 8, theme.doux());
            Kit.ecrireCentre(g, "(ou glisse une image ici)", 11, false, x + lb / 2, py + ph / 2 + 3, theme.doux());
        }
        Kit.contour(g, x, py, lb, ph, 0x26FFFFFF);
        // Titre
        int ty = py + ph + 7;
        Kit.plein(g, x, ty, 15, 15, Theme.alpha(theme.accent(), 40));
        Kit.objet(g, icone(e), x + 2, ty + 2, 11);
        Kit.ecrire(g, Kit.couper(composant(e.titre()).getString(), 15, true, lb - 21), 15, true, x + 21, ty + 1, theme.texte());
        String date = JOUR.format(new Date(e.date()));
        String sous = date.substring(0, 1).toUpperCase() + date.substring(1) + " à " + HEURE.format(new Date(e.date()))
                + " · par " + e.joueur() + (e.lieu().isEmpty() ? "" : " · " + e.lieu());
        Kit.ecrire(g, Kit.couper(sous, 11, false, lb - 21), 11, false, x + 21, ty + 10, theme.doux());
        // Texte
        int yt = ty + 21;
        for (String l : couper(composant(e.texte()).getString(), 12, lb, 2)) {
            Kit.ecrire(g, l, 12, false, x, yt, 0xFFC9CDD6);
            yt += 8;
        }
        if (!message.isEmpty()) Kit.ecrire(g, Kit.couper(message, 11, true, lb), 11, true, x, y0 + BAS - 7 - 18 - 9, theme.accent());
    }

    /** Glisser une image sur le journal : elle devient la capture du souvenir choisi. */
    @Override
    public void onFilesDrop(List<Path> fichiers) {
        Entree e = entreeChoisie();
        if (e == null || fichiers.isEmpty()) { message = "Choisis d'abord un souvenir."; return; }
        message = Photos.envoyer(fichiers.get(0), e.id());
    }

    // ---------- Outils ----------

    private ItemStack icone(Entree e) {
        Identifier id = Identifier.tryParse(e.icone());
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) return new ItemStack(Items.WRITABLE_BOOK);
        return new ItemStack(BuiltInRegistries.ITEM.getValue(id));
    }

    /** JSON -> texte Minecraft (traduit dans la langue du joueur). */
    private Component composant(String json) {
        return textes.computeIfAbsent(json, k -> {
            try {
                com.mojang.serialization.DynamicOps<com.google.gson.JsonElement> ops = minecraft.level != null
                        ? minecraft.level.registryAccess().createSerializationContext(JsonOps.INSTANCE) : JsonOps.INSTANCE;
                return ComponentSerialization.CODEC.parse(ops, JsonParser.parseString(k)).result().orElse(Component.literal(k));
            } catch (RuntimeException ex) {
                return Component.literal(k);
            }
        });
    }

    /** Coupe un texte en lignes (police Montserrat), au plus max, la dernière finit par « … » si besoin. */
    static List<String> couper(String texte, int px, int largeur, int max) {
        List<String> lignes = new ArrayList<>();
        StringBuilder c = new StringBuilder();
        for (String mot : texte.strip().split("\\s+")) {
            if (mot.isEmpty()) continue;
            String essai = c.isEmpty() ? mot : c + " " + mot;
            if (Kit.largeur(essai, px, false) <= largeur) { c.setLength(0); c.append(essai); continue; }
            if (!c.isEmpty()) lignes.add(c.toString());
            c.setLength(0);
            c.append(Kit.couper(mot, px, false, largeur));
        }
        if (!c.isEmpty()) lignes.add(c.toString());
        if (lignes.size() > max) {
            List<String> r = new ArrayList<>(lignes.subList(0, max));
            r.set(max - 1, Kit.couper(r.get(max - 1) + " …", px, false, largeur));
            return r;
        }
        return lignes;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
