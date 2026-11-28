package fr.maxence.pixelpotes.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

/**
 * Kit d'interface Pixel Potes (style « verre sombre » du launcher), commun à tous nos mods :
 * panneaux, cartes, barres, textes en Montserrat. Les couleurs viennent d'un {@link Theme}.
 */
public final class Kit {
    private Kit() {}

    static final Identifier PANNEAU = id("kit/panneau");
    static final Identifier BLOC = id("kit/bouton");
    static final Identifier CONTOUR = id("kit/contour");
    static final Identifier PETIT = id("kit/petit");

    public static final FontDescription POLICE = new FontDescription.Resource(id("montserrat"));
    public static final FontDescription POLICE_GRAS = new FontDescription.Resource(id("montserrat_gras"));

    private static Identifier id(String chemin) {
        return Identifier.fromNamespaceAndPath("pixelpotes", chemin);
    }

    public static Font police() {
        return Minecraft.getInstance().font;
    }

    /** Texte en Montserrat (semi-gras). */
    public static MutableComponent texte(String s) {
        return Component.literal(s).withStyle(st -> st.withFont(POLICE));
    }

    /** Texte en Montserrat gras (titres, boutons). */
    public static MutableComponent gras(String s) {
        return Component.literal(s).withStyle(st -> st.withFont(POLICE_GRAS));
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
        g.blitSprite(RenderPipelines.GUI_TEXTURED, PANNEAU, x - 1, y - 1, l + 2, h + 2, t.bord());
        g.blitSprite(RenderPipelines.GUI_TEXTURED, PANNEAU, x, y, l, h, t.panneau());
    }

    /** Carte (zone légèrement plus claire à l'intérieur d'un panneau). */
    public static void carte(GuiGraphicsExtractor g, int x, int y, int l, int h, Theme t) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, BLOC, x, y, l, h, t.carte());
    }

    /** Rectangle arrondi plein d'une couleur au choix. */
    public static void plein(GuiGraphicsExtractor g, int x, int y, int l, int h, int couleur) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, h < 10 ? PETIT : BLOC, x, y, l, h, couleur);
    }

    /** Contour arrondi (bouton secondaire, carte sélectionnée). */
    public static void contour(GuiGraphicsExtractor g, int x, int y, int l, int h, int couleur) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, CONTOUR, x, y, l, h, couleur);
    }

    /** Barre de progression arrondie (0 à 1). */
    public static void barre(GuiGraphicsExtractor g, int x, int y, int l, int h, float part, Theme t) {
        plein(g, x, y, l, h, Theme.alpha(0xFFFFFF, 26));
        int rempli = Math.round(l * Math.max(0f, Math.min(1f, part)));
        if (rempli >= h) plein(g, x, y, rempli, h, t.accent());
    }

    /** Petit titre en capitales couleur accent (« CACHE-CACHE »). */
    public static void surtitre(GuiGraphicsExtractor g, String s, int x, int y, Theme t) {
        g.text(police(), gras(s.toUpperCase()), x, y, t.accent(), false);
    }

    public static void titre(GuiGraphicsExtractor g, String s, int x, int y, Theme t) {
        g.text(police(), gras(s), x, y, t.texte(), false);
    }

    public static void ligne(GuiGraphicsExtractor g, String s, int x, int y, int couleur) {
        g.text(police(), texte(s), x, y, couleur, false);
    }

    /** Texte sur plusieurs lignes, coupé à la largeur donnée. Renvoie la hauteur utilisée. */
    public static int paragraphe(GuiGraphicsExtractor g, String s, int x, int y, int largeur, int couleur) {
        return g.textWithWordWrap(police(), texte(s), x, y, largeur, couleur, false);
    }

    public static int largeur(Component c) {
        return police().width(c);
    }
}
