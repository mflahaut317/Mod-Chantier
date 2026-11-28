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

    static final Identifier PANNEAU = id("kit/panneau");
    static final Identifier BLOC = id("kit/bouton");
    static final Identifier CONTOUR = id("kit/contour");
    static final Identifier PETIT = id("kit/petit");
    static final Identifier ROND = id("kit/rond");
    static final Identifier HALO = id("kit/halo");

    /** Tailles de police disponibles (px de maquette) : assets/pixelpotes/font/m&lt;px&gt;[g].json */
    private static final int[] TAILLES = {10, 11, 12, 13, 14, 15, 17, 18, 20, 24};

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

    // ---------- Formes ----------

    /** Assombrit le jeu derrière l'écran, ou affiche l'image de fond du thème. */
    public static void fond(GuiGraphicsExtractor g, int largeur, int hauteur, Theme t) {
        if (t.fondImage() != null) {
            g.blit(RenderPipelines.GUI_TEXTURED, t.fondImage(), 0, 0, 0f, 0f, largeur, hauteur, largeur, hauteur);
        }
        g.fill(0, 0, largeur, hauteur, t.voile());
    }

    /** Grand panneau arrondi en verre sombre, avec un liseré clair. */
    public static void panneau(GuiGraphicsExtractor g, int x, int y, int l, int h, Theme t) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, PANNEAU, x - 1, y - 1, l + 2, h + 2, t.bord());
        g.blitSprite(RenderPipelines.GUI_TEXTURED, PANNEAU, x, y, l, h, t.panneau());
    }

    /** Zone arrondie de couleur unie (cartes, fonds de colonne, bulles d'aide). */
    public static void plein(GuiGraphicsExtractor g, int x, int y, int l, int h, int couleur) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, h < 10 || l < 10 ? PETIT : BLOC, x, y, l, h, couleur);
    }

    /** Disque (point d'état, bouton d'interrupteur). */
    public static void rond(GuiGraphicsExtractor g, int x, int y, int taille, int couleur) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, ROND, x, y, taille, taille, couleur);
    }

    /** Lueur douce autour d'une zone (halo des boutons principaux, point lumineux). */
    public static void halo(GuiGraphicsExtractor g, int x, int y, int l, int h, int couleur) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, HALO, x - 8, y - 8, l + 16, h + 16, couleur);
    }

    /** Contour arrondi d'1 px. */
    public static void contour(GuiGraphicsExtractor g, int x, int y, int l, int h, int couleur) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, CONTOUR, x, y, l, h, couleur);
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

    /** Petit titre de section en capitales couleur du thème (« CACHE-CACHE », 13 px gras, espacé). */
    public static void section(GuiGraphicsExtractor g, String s, int x, int y, Theme t) {
        ecrire(g, s.toUpperCase(), 13, true, x, y, t.accent());
    }
}
