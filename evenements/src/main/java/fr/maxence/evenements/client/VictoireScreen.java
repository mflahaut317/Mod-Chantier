package fr.maxence.evenements.client;

import fr.maxence.evenements.Paquets;
import fr.maxence.pixelpotes.ui.Kit;
import fr.maxence.pixelpotes.ui.Theme;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

/**
 * Fin de manche de cache-cache (maquette CcVictoire) ou podium de fin de soirée (maquette CcPodium) :
 * voile sombre sur le jeu, feux d'artifice animés, gagnants avec leur tête, classement. Se ferme tout seul.
 */
public class VictoireScreen extends Screen {
    private static final int[] COULEURS = {0xFFF5C542, 0xFF5BD16B, 0xFFFF5C8A, 0xFF7CC4FF, 0xFFFFFFFF};
    private static final int OR = 0xFFF5C542, ARGENT = 0xFFC9D1DB, BRONZE = 0xFFD08A52, DOUX = 0xFF8A8F9C;

    private final Paquets.Victoire v;
    private final long debut = System.currentTimeMillis();
    private final Random hasard = new Random();
    private final List<Bouquet> bouquets = new ArrayList<>();
    private long dernierBouquet;

    /** Un feu d'artifice : centre, couleur, nombre de rayons, rayon final, naissance (ms). */
    private record Bouquet(int x, int y, int couleur, int rayons, int rayon, long ne) {}

    public VictoireScreen(Paquets.Victoire v) {
        super(Component.literal(v.titre()));
        this.v = v;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        if (System.currentTimeMillis() - debut > v.secondes() * 1000L) onClose();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) { }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        g.fill(0, 0, width, height, 0xB8050610);
        feux(g);
        int cx = width / 2;
        int y = Math.max(20, height / 2 - 105);
        Kit.ecrireCentre(g, v.haut(), 10, true, cx, y, DOUX);
        int t = Math.min(32, Math.max(20, width / 22));
        // lueur du titre
        int lt = Kit.largeur(v.titre(), t, true);
        Kit.halo(g, cx - lt / 2, y + 12, lt, t, Theme.alpha(v.couleur(), 70));
        Kit.ecrireCentre(g, v.titre(), t, true, cx, y + 13, v.couleur());
        y += 16 + t;
        if (!v.sousTitre().isEmpty()) {
            Kit.ecrireCentre(g, v.sousTitre(), 12, false, cx, y, 0xFFD7D8DA);
            y += 14;
        }
        if (v.finale()) podium(g, cx, y + 12);
        else manche(g, cx, y + 12);
    }

    private void manche(GuiGraphicsExtractor g, int cx, int y) {
        List<String> gagnants = v.gagnants();
        int n = Math.min(gagnants.size(), 5), l = 78;
        int x = cx - n * l / 2;
        for (int i = 0; i < n; i++) {
            String[] p = gagnants.get(i).split("\\|", -1);
            int xc = x + i * l + l / 2;
            tete(g, p[0], xc - 16, y, 32, v.couleur());
            Kit.ecrireCentre(g, Kit.couper(p[0], 13, true, l - 4), 13, true, xc, y + 40, 0xFFFFFFFF);
            Kit.ecrireCentre(g, p.length > 1 ? p[1] + (p.length > 2 && !p[2].isEmpty() ? " · " + p[2] : "") : "", 10, true, xc, y + 53,
                    v.couleur());
        }
        if (n == 0) Kit.ecrireCentre(g, "Personne n'a marqué de point", 12, false, cx, y + 20, DOUX);
        // Classement provisoire
        int yc = y + 74;
        List<String> c = v.classement();
        int lc = Kit.largeur("CLASSEMENT", 10, true) + 16;
        List<String[]> morceaux = new ArrayList<>();
        for (int i = 0; i < Math.min(c.size(), 5); i++) {
            String[] p = c.get(i).split("\\|");
            String m = (i + 1) + ". " + p[0] + " " + p[1];
            morceaux.add(new String[]{m, Integer.toString(i)});
            lc += Kit.largeur(m, 11, true) + 14;
        }
        int xc = cx - lc / 2;
        Kit.panneau(g, xc - 10, yc - 6, lc + 20, 22, theme());
        Kit.ecrire(g, "CLASSEMENT", 10, true, xc, yc + 1, DOUX);
        int xx = xc + Kit.largeur("CLASSEMENT", 10, true) + 16;
        for (String[] m : morceaux) {
            int rang = Integer.parseInt(m[1]);
            Kit.ecrire(g, m[0], 11, true, xx, yc, rang < 3 ? 0xFFFFFFFF : DOUX);
            if (rang < 3) Kit.ecrire(g, (rang + 1) + ".", 11, true, xx, yc, OR);
            xx += Kit.largeur(m[0], 11, true) + 14;
        }
        // Manche suivante (compte à rebours)
        if (!v.suivant().isEmpty()) {
            int reste = Math.max(0, v.secondes() - (int) ((System.currentTimeMillis() - debut) / 1000));
            String s = v.suivant().replaceFirst("dans \\d+ s", "dans " + reste + " s");
            int ls = Kit.largeur(s, 12, true);
            Kit.halo(g, cx - ls / 2 - 12, yc + 31, 6, 6, Theme.alpha(OR, 160));
            Kit.rond(g, cx - ls / 2 - 12, yc + 31, 6, OR);
            Kit.ecrire(g, s, 12, true, cx - ls / 2, yc + 30, 0xFFD7D8DA);
        }
    }

    private void podium(GuiGraphicsExtractor g, int cx, int y) {
        List<String> c = v.classement();
        int[] ordre = {1, 0, 2}; // 2e à gauche, 1er au milieu, 3e à droite
        int[] hauteurs = {38, 58, 26};
        int[] couleurs = {ARGENT, OR, BRONZE};
        String[] rangs = {"2e", "1er", "3e"};
        int l = 76, base = y + 120;
        for (int k = 0; k < 3; k++) {
            int i = ordre[k];
            if (i >= c.size()) continue;
            String[] p = c.get(i).split("\\|");
            int x = cx - l * 3 / 2 - 6 + k * (l + 6);
            int h = hauteurs[k], coul = couleurs[k], taille = i == 0 ? 32 : 24;
            int haut = base - h;
            Kit.plein(g, x, haut, l, h, Theme.alpha(coul, 40));
            Kit.contour(g, x, haut, l, h, Theme.alpha(coul, 130));
            int ty = haut - taille - 30;
            tete(g, p[0], x + l / 2 - taille / 2, ty, taille, coul);
            int lb = Kit.largeur(rangs[k], 9, true) + 6;
            Kit.plein(g, x + l / 2 + taille / 2 - lb / 2, ty - 5, lb, 10, coul);
            Kit.ecrireCentre(g, rangs[k], 9, true, x + l / 2 + taille / 2, ty - 4, 0xFF1A1405);
            Kit.ecrireCentre(g, Kit.couper(p[0], 12, true, l), 12, true, x + l / 2, haut - 25, 0xFFFFFFFF);
            Kit.ecrireCentre(g, p[1] + " pts", 10, true, x + l / 2, haut - 13, coul);
        }
        // les autres + rappel des points
        StringBuilder autres = new StringBuilder();
        for (int i = 3; i < Math.min(c.size(), 8); i++) {
            String[] p = c.get(i).split("\\|");
            if (autres.length() > 0) autres.append(" · ");
            autres.append(p[0]).append(' ').append(p[1]);
        }
        String bas = (autres.length() > 0 ? autres + "   |   " : "") + "caché jamais trouvé +3 · chaque caché trouvé +1";
        int lb = Kit.largeur(bas, 10, false);
        Kit.panneau(g, cx - lb / 2 - 12, base, lb + 24, 20, theme());
        Kit.ecrire(g, bas, 10, false, cx - lb / 2, base + 6, DOUX);
    }

    /** Feux d'artifice : un bouquet toutes les ~350 ms, rayons qui s'ouvrent puis s'éteignent. */
    private void feux(GuiGraphicsExtractor g) {
        long t = System.currentTimeMillis();
        if (t - dernierBouquet > 350 && t - debut < v.secondes() * 1000L - 800) {
            dernierBouquet = t;
            bouquets.add(new Bouquet(20 + hasard.nextInt(Math.max(1, width - 40)), 15 + hasard.nextInt(Math.max(1, height * 2 / 5)),
                    COULEURS[hasard.nextInt(COULEURS.length)], 12 + hasard.nextInt(8), 18 + hasard.nextInt(26), t));
        }
        bouquets.removeIf(b -> t - b.ne() > 1400);
        for (Bouquet b : bouquets) {
            float vie = (t - b.ne()) / 1400f;
            float ouvert = 1f - (1f - Math.min(1f, vie * 2.2f)) * (1f - Math.min(1f, vie * 2.2f));
            int alpha = (int) (255 * (vie < 0.55f ? 1f : Math.max(0f, 1f - (vie - 0.55f) / 0.45f)));
            int c = (alpha << 24) | (b.couleur() & 0xFFFFFF);
            float r = b.rayon() * ouvert;
            for (int i = 0; i < b.rayons(); i++) {
                double a = 2 * Math.PI * i / b.rayons();
                double cos = Math.cos(a), sin = Math.sin(a);
                // traînée : quelques points du centre vers l'extrémité
                for (int k = 3; k <= 6; k++) {
                    float f = k / 6f;
                    int px = b.x() + (int) Math.round(cos * r * f), py = b.y() + (int) Math.round(sin * r * f) + (int) (vie * vie * 10);
                    int ak = (int) (alpha * f * f);
                    g.fill(px, py, px + (k == 6 ? 2 : 1), py + (k == 6 ? 2 : 1), (ak << 24) | (b.couleur() & 0xFFFFFF));
                }
            }
            if (vie < 0.2f) Kit.halo(g, b.x() - 4, b.y() - 4, 8, 8, Theme.alpha(b.couleur(), (int) (200 * (1 - vie * 5))));
            if (alpha > 0 && vie < 0.6f) g.fill(b.x(), b.y(), b.x() + 1, b.y() + 1, c);
        }
    }

    private void tete(GuiGraphicsExtractor g, String nom, int x, int y, int taille, int couleur) {
        Kit.halo(g, x - 2, y - 2, taille + 4, taille + 4, Theme.alpha(couleur, 110));
        Kit.plein(g, x - 2, y - 2, taille + 4, taille + 4, couleur);
        var connexion = minecraft == null ? null : minecraft.getConnection();
        PlayerInfo info = connexion == null ? null : connexion.getPlayerInfo(nom);
        if (info != null) PlayerFaceExtractor.extractRenderState(g, info.getSkin(), x, y, taille, 0xFFFFFFFF);
        else Kit.plein(g, x, y, taille, taille, 0xFF3A4656);
    }

    private static Theme theme() {
        return Theme.DEFAUT;
    }
}
