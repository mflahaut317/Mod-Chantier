package fr.maxence.pixelpotes.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/**
 * Kit d'interface Pixel Potes (style « verre sombre » du launcher), commun à tous nos mods.
 *
 * Les écrans sont dessinés d'après les maquettes : 1 px de maquette = ½ unité d'interface Minecraft.
 * Les tailles de texte s'écrivent en px de maquette (11, 12, 13, 14, 17…), comme dans la maquette.
 */
public final class Kit {
    private Kit() {}


    /** Tailles de police disponibles (px de maquette) : assets/pixelpotes/font/m&lt;px&gt;[g].json */
    private static final int[] TAILLES = {10, 11, 12, 13, 14, 15, 17, 18, 20, 24, 30};

    public static final FontDescription POLICE = police(13, false);
    public static final FontDescription POLICE_GRAS = police(13, true);

    private static Identifier id(String chemin) {
        return Identifier.fromNamespaceAndPath("pixelpotes", chemin);
    }

    /** Police Montserrat à la taille de maquette la plus proche. */
    public static FontDescription police(int px, boolean gras) {
        int choisie = TAILLES[0];
        for (int t : TAILLES) if (Math.abs(t - px) < Math.abs(choisie - px)) choisie = t;
        return new FontDescription.Resource(id("m" + choisie + (gras ? "g" : "")));
    }

    public static Font police() {
        return Minecraft.getInstance().font;
    }

    public static MutableComponent texte(String s, int px, boolean gras) {
        FontDescription f = police(px, gras);
        return Component.literal(s).withStyle(st -> st.withFont(f));
    }

    public static MutableComponent texte(String s) {
        return texte(s, 13, false);
    }

    public static MutableComponent gras(String s) {
        return texte(s, 13, true);
    }

    /** Pour les champs de saisie : le texte tapé s'affiche en Montserrat. */
    public static FormattedCharSequence formater(String s, int px) {
        return FormattedCharSequence.forward(s, Style.EMPTY.withFont(police(px, false)));
    }

    /**
     * Minecraft pose la ligne de base des polices TTF à 7 unités sous y, quelle que soit la taille : un petit texte
     * descend. On corrige pour que y soit le haut des majuscules, comme dans la maquette.
     */
    public static int decalage(int px) {
        return Math.round(7f - 0.35f * px);
    }

    /** Hauteur des majuscules d'un texte (unités d'interface). */
    public static int hauteur(int px) {
        return Math.round(0.35f * px);
    }

    /** Écrit un texte ; y = haut des majuscules. */
    public static void ecrire(GuiGraphicsExtractor g, String s, int px, boolean gras, int x, int y, int couleur) {
        g.text(police(), texte(s, px, gras), x, y - decalage(px), couleur, false);
    }

    /** Écrit un texte centré verticalement dans une zone de hauteur h. */
    public static void ecrireMilieu(GuiGraphicsExtractor g, String s, int px, boolean gras, int x, int y, int h, int couleur) {
        ecrire(g, s, px, gras, x, y + (h - hauteur(px) + 1) / 2, couleur);
    }

    /** Écrit un texte aligné à droite sur x. */
    public static void ecrireDroite(GuiGraphicsExtractor g, String s, int px, boolean gras, int x, int y, int couleur) {
        ecrire(g, s, px, gras, x - largeur(s, px, gras), y, couleur);
    }

    public static void ecrireCentre(GuiGraphicsExtractor g, String s, int px, boolean gras, int cx, int y, int couleur) {
        ecrire(g, s, px, gras, cx - largeur(s, px, gras) / 2, y, couleur);
    }

    /** Texte sur plusieurs lignes. Renvoie la hauteur utilisée. */
    public static int paragraphe(GuiGraphicsExtractor g, String s, int px, int x, int y, int largeur, int couleur) {
        return g.textWithWordWrap(police(), texte(s, px, false), x, y - decalage(px), largeur, couleur, false);
    }

    public static int largeur(String s, int px, boolean gras) {
        return police().width(texte(s, px, gras));
    }

    public static int largeur(Component c) {
        return police().width(c);
    }

    /** Coupe un texte trop long avec « … ». */
    public static String couper(String s, int px, boolean gras, int largeurMax) {
        if (largeur(s, px, gras) <= largeurMax) return s;
        while (!s.isEmpty() && largeur(s + "…", px, gras) > largeurMax) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    // ---------- Formes (textures haute définition : arrondis et lueurs lisses au pixel près de l'écran) ----------

    private static final Identifier T_PLEIN = id("textures/gui/kit/plein.png");
    private static final Identifier T_LUEUR = id("textures/gui/kit/lueur.png");
    private static final Identifier T_DISQUE = id("textures/gui/kit/disque.png");
    private static final int TEX = 128, BORD = 32, BORD_LUEUR = 48;

    private static Identifier contourTex(int r) {
        return id("textures/gui/kit/contour" + Math.max(3, Math.min(9, r)) + ".png");
    }

    /**
     * Découpage en 9 morceaux d'une texture 128 px dont le bord fait b texels, dessiné avec un bord de r unités :
     * les coins gardent toute la finesse de la texture au lieu des « gros pixels » de l'interface.
     */
    private static void morceaux(GuiGraphicsExtractor g, Identifier tex, int b, int x, int y, int l, int h, int r, int couleur) {
        if (l <= 0 || h <= 0) return;
        r = Math.max(1, Math.min(r, Math.min(l, h) / 2));
        int m = TEX - 2 * b; // partie centrale de la texture
        int lc = l - 2 * r, hc = h - 2 * r;
        // coins
        bloc(g, tex, x, y, 0, 0, r, r, b, b, couleur);
        bloc(g, tex, x + l - r, y, TEX - b, 0, r, r, b, b, couleur);
        bloc(g, tex, x, y + h - r, 0, TEX - b, r, r, b, b, couleur);
        bloc(g, tex, x + l - r, y + h - r, TEX - b, TEX - b, r, r, b, b, couleur);
        // bords et centre
        if (lc > 0) {
            bloc(g, tex, x + r, y, b, 0, lc, r, m, b, couleur);
            bloc(g, tex, x + r, y + h - r, b, TEX - b, lc, r, m, b, couleur);
        }
        if (hc > 0) {
            bloc(g, tex, x, y + r, 0, b, r, hc, b, m, couleur);
            bloc(g, tex, x + l - r, y + r, TEX - b, b, r, hc, b, m, couleur);
        }
        if (lc > 0 && hc > 0) bloc(g, tex, x + r, y + r, b, b, lc, hc, m, m, couleur);
    }

    private static void bloc(GuiGraphicsExtractor g, Identifier tex, int x, int y, int u, int v, int l, int h, int lu, int hv, int couleur) {
        g.blit(RenderPipelines.GUI_TEXTURED, tex, x, y, u, v, l, h, lu, hv, TEX, TEX, couleur);
    }

    /** Rayon d'arrondi selon la taille (comme les border-radius de la maquette). */
    private static int rayon(int l, int h) {
        int c = Math.min(l, h);
        return c >= 60 ? 9 : c >= 18 ? 6 : c >= 12 ? 5 : 4;
    }

    /** Assombrit le jeu derrière l'écran, ou affiche l'image de fond du thème. */
    public static void fond(GuiGraphicsExtractor g, int largeur, int hauteur, Theme t) {
        if (t.fondImage() != null) {
            g.blit(RenderPipelines.GUI_TEXTURED, t.fondImage(), 0, 0, 0f, 0f, largeur, hauteur, largeur, hauteur);
        }
        g.fill(0, 0, largeur, hauteur, t.voile());
    }

    /** Grand panneau arrondi en verre sombre, avec un liseré clair. */
    public static void panneau(GuiGraphicsExtractor g, int x, int y, int l, int h, Theme t) {
        morceaux(g, T_LUEUR, BORD_LUEUR, x - 6, y - 4, l + 12, h + 16, 16, 0x8C000000); // ombre portée douce
        morceaux(g, T_PLEIN, BORD, x, y, l, h, 9, t.panneau());
        morceaux(g, contourTex(9), BORD, x, y, l, h, 9, t.bord());
    }

    /** Zone arrondie de couleur unie (cartes, fonds de colonne, bulles d'aide). */
    public static void plein(GuiGraphicsExtractor g, int x, int y, int l, int h, int couleur) {
        morceaux(g, T_PLEIN, BORD, x, y, l, h, rayon(l, h), couleur);
    }

    /** Disque (point d'état, bouton d'interrupteur). */
    public static void rond(GuiGraphicsExtractor g, int x, int y, int taille, int couleur) {
        bloc(g, T_DISQUE, x, y, 0, 0, taille, taille, TEX, TEX, couleur);
    }

    /** Lueur douce autour d'une zone (halo des boutons principaux, point lumineux). */
    public static void halo(GuiGraphicsExtractor g, int x, int y, int l, int h, int couleur) {
        morceaux(g, T_LUEUR, BORD_LUEUR, x - 10, y - 10, l + 20, h + 20, 16, couleur);
    }

    /** Contour arrondi d'1 unité. */
    public static void contour(GuiGraphicsExtractor g, int x, int y, int l, int h, int couleur) {
        int r = rayon(l, h);
        morceaux(g, contourTex(r), BORD, x, y, l, h, r, couleur);
    }

    /** Carte de la maquette : fond blanc 5 %, bord blanc 8 % (ou couleur du thème si choisie). */
    public static void carte(GuiGraphicsExtractor g, int x, int y, int l, int h, boolean choisie, Theme t) {
        plein(g, x, y, l, h, choisie ? Theme.alpha(t.accent(), 31) : 0x0DFFFFFF);
        contour(g, x, y, l, h, choisie ? t.accent() : 0x14FFFFFF);
    }

    /** Ligne de séparation horizontale (blanc 6 %). */
    public static void separateur(GuiGraphicsExtractor g, int x, int y, int l) {
        g.fill(x, y, x + l, y + 1, 0x0FFFFFFF);
    }

    /** Barre de progression arrondie (0 à 1). */
    public static void barre(GuiGraphicsExtractor g, int x, int y, int l, int h, float part, Theme t) {
        plein(g, x, y, l, h, 0x1AFFFFFF);
        int rempli = Math.round(l * Math.max(0f, Math.min(1f, part)));
        if (rempli >= h) plein(g, x, y, rempli, h, t.accent());
    }

    /** Carré arrondi couleur du thème avec une vraie icône Minecraft dedans (en-tête des écrans). */
    public static void icone(GuiGraphicsExtractor g, ItemStack objet, int x, int y, Theme t) {
        plein(g, x, y, 17, 17, t.accent());
        g.item(objet, x, y);
    }

    /**
     * Petit symbole net (textures/gui/kit/symboles/&lt;nom&gt;.png, 64 × 64, blanc) teinté et mis à la taille voulue :
     * « coche », « tourner_gauche », « tourner_droite », « info ».
     */
    public static void symbole(GuiGraphicsExtractor g, String nom, int x, int y, int taille, int couleur) {
        g.blit(RenderPipelines.GUI_TEXTURED, id("textures/gui/kit/symboles/" + nom + ".png"), x, y, 0f, 0f,
                taille, taille, 64, 64, 64, 64, couleur);
    }

    /** Vraie icône d'objet Minecraft réduite (taille en unités d'interface, 16 = taille normale). */
    public static void objet(GuiGraphicsExtractor g, ItemStack objet, int x, int y, int taille) {
        if (taille == 16) { g.item(objet, x, y); return; }
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(taille / 16f, taille / 16f);
        g.item(objet, 0, 0);
        g.pose().popMatrix();
    }

    /** Petit titre de section en capitales couleur du thème (« CACHE-CACHE », 13 px gras, espacé). */
    public static void section(GuiGraphicsExtractor g, String s, int x, int y, Theme t) {
        ecrire(g, s.toUpperCase(), 13, true, x, y, t.accent());
    }
}
