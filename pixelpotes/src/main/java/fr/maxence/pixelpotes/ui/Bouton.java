package fr.maxence.pixelpotes.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;

/** Bouton du kit Pixel Potes. */
public class Bouton extends AbstractButton {

    public enum Genre {
        /** Action principale : plein, couleur du thème. */
        PRINCIPAL,
        /** Action secondaire : contour clair. */
        SECONDAIRE,
        /** Choix / réglage : carte claire, texte blanc (ex. « Mode : Blocs »). */
        CHOIX,
        /** Onglet ; « choisi » = onglet ouvert. */
        ONGLET
    }

    private final Genre genre;
    private final Theme theme;
    private final Runnable action;
    private final String texte;
    private boolean choisi;

    public Bouton(int x, int y, int l, int h, String texte, Genre genre, Theme theme, Runnable action) {
        super(x, y, l, h, Kit.gras(texte));
        this.texte = texte;
        this.genre = genre;
        this.theme = theme;
        this.action = action;
    }

    /** Onglet ouvert, ou carte de choix sélectionnée (liseré couleur du thème). */
    public Bouton choisi(boolean c) {
        this.choisi = c;
        return this;
    }

    public Bouton actif(boolean a) {
        this.active = a;
        return this;
    }

    @Override
    public void onPress(InputWithModifiers entree) {
        action.run();
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float pt) {
        int x = getX(), y = getY(), l = getWidth(), h = getHeight();
        boolean survol = isHoveredOrFocused() && active;
        int couleurTexte = theme.texte();
        switch (genre) {
            case PRINCIPAL -> {
                int fond = active ? theme.accent() : Theme.alpha(theme.accent(), 90);
                if (survol) Kit.plein(g, x - 1, y - 1, l + 2, h + 2, Theme.alpha(theme.accent(), 70));
                Kit.plein(g, x, y, l, h, fond);
                if (survol) Kit.plein(g, x, y, l, h, 0x22FFFFFF);
                couleurTexte = theme.surAccent();
            }
            case SECONDAIRE -> {
                if (survol) Kit.plein(g, x, y, l, h, 0x14FFFFFF);
                Kit.contour(g, x, y, l, h, survol ? 0x66FFFFFF : 0x33FFFFFF);
                couleurTexte = active ? 0xFFD7D8DA : theme.doux();
            }
            case CHOIX -> {
                Kit.plein(g, x, y, l, h, survol ? 0x1FFFFFFF : 0x12FFFFFF);
                if (choisi) Kit.contour(g, x, y, l, h, theme.accent());
                couleurTexte = active ? theme.texte() : theme.doux();
            }
            case ONGLET -> {
                if (choisi) Kit.plein(g, x, y, l, h, theme.accent());
                else if (survol) Kit.plein(g, x, y, l, h, 0x14FFFFFF);
                couleurTexte = choisi ? theme.surAccent() : (survol ? theme.texte() : theme.doux());
            }
        }
        var c = Kit.gras(texte);
        int tl = Kit.largeur(c);
        g.text(Kit.police(), c, x + (l - tl) / 2, y + (h - 8) / 2, couleurTexte, false);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput sortie) {
        defaultButtonNarrationText(sortie);
    }
}
