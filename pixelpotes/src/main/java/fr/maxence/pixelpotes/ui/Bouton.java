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
        JOUR,
        /** Filtre en pastille grise (« Blocs du plan » / « À récolter ») : choisi = fond blanc 12 %, texte blanc. */
        FILTRE,
        /** Action dangereuse : fond rouge 12 %, contour rouge, texte rouge clair (« Supprimer »). */
        DANGER,
        /** Bouton posé sur le jeu (bord de l'inventaire) : verre sombre, point couleur du mod, contour accent au survol. */
        LATERAL,
        /** Pastille ronde « × » posée sur le coin haut-droit d'une fenêtre : la ferme (voir {@link #fermer}). */
        FERMER
    }

    /** Bouton « × » rond à cheval sur le coin haut-droit du panneau (x0, y0, largeur l) : ferme l'écran. */
    public static Bouton fermer(int x0, int y0, int l, Theme theme, Runnable action) {
        return new Bouton(x0 + l - 10, y0 - 6, 16, 16, "Fermer", Genre.FERMER, theme, action);
    }

    private final Genre genre;
    private final Theme theme;
    private final Runnable action;
    private String texte;
    private String etiquette = "";
    private boolean choisi;
    private int taille;
    private boolean centrer;
    private String symbole;
    // Animation douce du survol (0 = repos, 1 = survolé), comme les transitions de la maquette
    private float survolAnime;
    private long dernierDessin;

    public Bouton(int x, int y, int l, int h, String texte, Genre genre, Theme theme, Runnable action) {
        super(x, y, l, h, Kit.gras(texte));
        this.texte = texte;
        this.genre = genre;
        this.theme = theme;
        this.action = action;
        this.taille = switch (genre) {
            case PRINCIPAL -> 14;
            case SECONDAIRE, ONGLET, JOUR, FILTRE, DANGER, LATERAL, FERMER -> 12;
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

    /** Carte sans étiquette : texte centré au lieu d'aligné à gauche. */
    public Bouton centrer(boolean c) {
        this.centrer = c;
        return this;
    }

    /** Symbole du kit (« tourner_gauche »…) dessiné au centre à la place du texte. */
    public Bouton symbole(String nom) {
        this.symbole = nom;
        return this;
    }

    public void texte(String t) {
        this.texte = t;
        setMessage(Kit.gras(t));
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
        long maintenant = System.nanoTime();
        float dt = dernierDessin == 0 ? 1f : Math.min(0.1f, (maintenant - dernierDessin) / 1e9f);
        dernierDessin = maintenant;
        survolAnime += ((survol ? 1f : 0f) - survolAnime) * Math.min(1f, dt * 14f);
        float a = survolAnime;
        switch (genre) {
            case PRINCIPAL -> {
                // lueur douce autour du bouton (box-shadow 0 0 22px de la maquette)
                if (active) Kit.halo(g, x, y, l, h, Theme.alpha(theme.accent(), Math.round(90 + 60 * a)));
                Kit.plein(g, x, y, l, h, active ? theme.accent() : Theme.alpha(theme.accent(), 110));
                if (a > 0.01f) Kit.plein(g, x, y, l, h, Theme.alpha(0xFFFFFF, Math.round(31 * a)));
                centre(g, true, theme.surAccent());
            }
            case SECONDAIRE -> {
                if (a > 0.01f) Kit.plein(g, x, y, l, h, Theme.alpha(0xFFFFFF, Math.round(15 * a)));
                Kit.contour(g, x, y, l, h, Theme.alpha(0xFFFFFF, Math.round(31 + 33 * a)));
                centre(g, true, active ? 0xFFD7D8DA : theme.doux());
            }
            case LATERAL -> {
                Kit.plein(g, x, y, l, h, theme.panneau());
                if (a > 0.01f) Kit.plein(g, x, y, l, h, Theme.alpha(theme.accent(), Math.round(30 * a)));
                Kit.contour(g, x, y, l, h, a > 0.01f ? Theme.alpha(theme.accent(), Math.round(90 + 165 * a)) : 0x22FFFFFF);
                Kit.rond(g, x + 6, y + h / 2 - 2, 4, theme.accent());
                int tl = Kit.largeur(texte, taille, true);
                Kit.ecrireMilieu(g, texte, taille, true, x + 10 + (l - 10 - tl) / 2, y, h, active ? 0xFFFFFFFF : theme.doux());
            }
            case FILTRE -> {
                if (choisi) Kit.plein(g, x, y, l, h, 0x1FFFFFFF);
                else if (a > 0.01f) Kit.plein(g, x, y, l, h, Theme.alpha(0xFFFFFF, Math.round(15 * a)));
                centre(g, true, choisi ? theme.texte() : melange(theme.doux(), theme.texte(), a));
            }
            case DANGER -> {
                Kit.plein(g, x, y, l, h, Theme.alpha(0xE84D4D, Math.round(31 + 25 * a)));
                Kit.contour(g, x, y, l, h, 0x99E84D4D);
                centre(g, true, active ? 0xFFFF8F8F : theme.doux());
            }
            case CARTE -> {
                Kit.carte(g, x, y, l, h, choisi, theme);
                if (a > 0.01f && !choisi) Kit.contour(g, x, y, l, h, Theme.alpha(0xFFFFFF, Math.round(48 * a)));
                int px = 6; // padding 12 px de maquette
                if (etiquette.isEmpty() && centrer) {
                    centre(g, true, active ? theme.texte() : theme.doux());
                } else if (etiquette.isEmpty()) {
                    Kit.ecrireMilieu(g, texte, taille, true, x + px, y, h, active ? theme.texte() : theme.doux());
                } else {
                    Kit.ecrire(g, etiquette, 11, false, x + px, y + px, theme.doux());
                    Kit.ecrire(g, Kit.couper(texte, taille, true, l - 2 * px), taille, true, x + px, y + px + 9,
                            active ? theme.texte() : theme.doux());
                }
            }
            case ONGLET -> {
                if (choisi) Kit.plein(g, x, y, l, h, theme.accent());
                else if (a > 0.01f) Kit.plein(g, x, y, l, h, Theme.alpha(0xFFFFFF, Math.round(15 * a)));
                centre(g, choisi, choisi ? theme.surAccent() : melange(theme.doux(), theme.texte(), a));
            }
            case PETIT -> {
                Kit.plein(g, x, y, l, h, Theme.alpha(0xFFFFFF, Math.round(26 + 20 * a)));
                int c = active ? theme.texte() : theme.doux();
                // « − » et « + » dessinés au trait : parfaitement centrés (les glyphes de police ne le sont pas)
                if (texte.equals("−") || texte.equals("-") || texte.equals("+")) {
                    int cx = x + l / 2, cy = y + h / 2, d = Math.max(2, Math.min(l, h) / 4);
                    g.fill(cx - d, cy, cx + d + 1, cy + 1, c);
                    if (texte.equals("+")) g.fill(cx, cy - d, cx + 1, cy + d + 1, c);
                } else {
                    centre(g, true, c);
                }
            }
            case FERMER -> {
                // contour clair, fond verre sombre qui vire au rouge au survol
                Kit.rond(g, x, y, l, Theme.alpha(0xFFFFFF, Math.round(40 + 60 * a)));
                Kit.rond(g, x + 1, y + 1, l - 2, melange(0xF2161A22, 0xFFE84D4D, a));
                Kit.symbole(g, "fermer", x + 5, y + 5, l - 10, melange(0xFFC8D0DA, 0xFFFFFFFF, a));
            }
            case JOUR -> {
                if (choisi) Kit.plein(g, x, y, l, h, theme.accent());
                else Kit.plein(g, x, y, l, h, Theme.alpha(0xFFFFFF, Math.round(15 + 11 * a)));
                centre(g, true, choisi ? theme.surAccent() : (active ? theme.texte() : 0xFF555A66));
            }
        }
    }

    /** Mélange de deux couleurs (t = 0 : a, t = 1 : b). */
    static int melange(int a, int b, float t) {
        int r = 0;
        for (int dec = 0; dec <= 24; dec += 8) {
            int ca = (a >>> dec) & 0xFF, cb = (b >>> dec) & 0xFF;
            r |= (Math.round(ca + (cb - ca) * t) & 0xFF) << dec;
        }
        return r;
    }

    private void centre(GuiGraphicsExtractor g, boolean gras, int couleur) {
        if (symbole != null) {
            int t = Math.max(6, Math.min(getWidth(), getHeight()) - 7);
            Kit.symbole(g, symbole, getX() + (getWidth() - t) / 2, getY() + (getHeight() - t) / 2, t, couleur);
            return;
        }
        int tl = Kit.largeur(texte, taille, gras);
        Kit.ecrireMilieu(g, texte, taille, gras, getX() + (getWidth() - tl) / 2, getY(), getHeight(), couleur);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput sortie) {
        defaultButtonNarrationText(sortie);
    }
}
