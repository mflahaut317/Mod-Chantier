package fr.maxence.pixelpotes.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;

/** Bouton du kit Pixel Potes, dessiné comme dans les maquettes. */
public class Bouton extends AbstractButton {

    public enum Genre {
        /** Grande action : plein couleur du thème, texte sombre, halo (« Lancer la partie »). */
        PRINCIPAL,
        /** Action secondaire : contour blanc 12 %, texte gris clair (« Arrêter »). */
        SECONDAIRE,
        /** Carte de réglage : petite étiquette grise + valeur blanche (« Mode / Blocs »). */
        CARTE,
        /** Onglet en pastille (« Accueil », « Programme », « Jeux »). */
        ONGLET,
        /** Petit bouton carré « − » / « + ». */
        PETIT,
        /** Jour du calendrier. */
        JOUR
    }

    private final Genre genre;
    private final Theme theme;
    private final Runnable action;
    private String texte;
    private String etiquette = "";
    private boolean choisi;
    private int taille;

    public Bouton(int x, int y, int l, int h, String texte, Genre genre, Theme theme, Runnable action) {
        super(x, y, l, h, Kit.gras(texte));
        this.texte = texte;
        this.genre = genre;
        this.theme = theme;
        this.action = action;
        this.taille = switch (genre) {
            case PRINCIPAL -> 14;
            case SECONDAIRE, ONGLET, JOUR -> 12;
            case CARTE -> 11;
            case PETIT -> 14;
        };
    }

    /** Onglet ouvert, carte de réglage sélectionnée, jour choisi. */
    public Bouton choisi(boolean c) {
        this.choisi = c;
        return this;
    }

    public Bouton actif(boolean a) {
        this.active = a;
        return this;
    }

    /** Petite étiquette grise au-dessus de la valeur (cartes de réglage). */
    public Bouton etiquette(String e) {
        this.etiquette = e;
        return this;
    }

    /** Taille du texte en px de maquette. */
    public Bouton taille(int px) {
        this.taille = px;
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
        switch (genre) {
            case PRINCIPAL -> {
                // halo doux autour du bouton (comme l'ombre lumineuse de la maquette)
                Kit.plein(g, x - 3, y - 3, l + 6, h + 6, Theme.alpha(theme.accent(), survol ? 55 : 30));
                Kit.plein(g, x, y, l, h, active ? theme.accent() : Theme.alpha(theme.accent(), 110));
                if (survol) Kit.plein(g, x, y, l, h, 0x1FFFFFFF);
                centre(g, true, theme.surAccent());
            }
            case SECONDAIRE -> {
                if (survol) Kit.plein(g, x, y, l, h, 0x0FFFFFFF);
                Kit.contour(g, x, y, l, h, survol ? 0x40FFFFFF : 0x1FFFFFFF);
                centre(g, true, active ? 0xFFD7D8DA : theme.doux());
            }
            case CARTE -> {
                Kit.carte(g, x, y, l, h, choisi, theme);
                if (survol && !choisi) Kit.contour(g, x, y, l, h, 0x30FFFFFF);
                int px = 6; // padding 12 px de maquette
                if (etiquette.isEmpty()) {
                    Kit.ecrire(g, texte, taille, true, x + px, y + (h - taille / 2) / 2, active ? theme.texte() : theme.doux());
                } else {
                    Kit.ecrire(g, etiquette, 11, false, x + px, y + px, theme.doux());
                    Kit.ecrire(g, Kit.couper(texte, taille, true, l - 2 * px), taille, true, x + px, y + px + 8,
                            active ? theme.texte() : theme.doux());
                }
            }
            case ONGLET -> {
                if (choisi) Kit.plein(g, x, y, l, h, theme.accent());
                else if (survol) Kit.plein(g, x, y, l, h, 0x0FFFFFFF);
                centre(g, choisi, choisi ? theme.surAccent() : (survol ? theme.texte() : theme.doux()));
            }
            case PETIT -> {
                Kit.plein(g, x, y, l, h, survol ? 0x2EFFFFFF : 0x1AFFFFFF);
                centre(g, true, active ? theme.texte() : theme.doux());
            }
            case JOUR -> {
                if (choisi) Kit.plein(g, x, y, l, h, theme.accent());
                else Kit.plein(g, x, y, l, h, survol ? 0x1AFFFFFF : 0x0FFFFFFF);
                centre(g, true, choisi ? theme.surAccent() : (active ? theme.texte() : 0xFF555A66));
            }
        }
    }

    private void centre(GuiGraphicsExtractor g, boolean gras, int couleur) {
        int tl = Kit.largeur(texte, taille, gras);
        Kit.ecrire(g, texte, taille, gras, getX() + (getWidth() - tl) / 2, getY() + (getHeight() - taille / 2) / 2 + 1, couleur);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput sortie) {
        defaultButtonNarrationText(sortie);
    }
}
