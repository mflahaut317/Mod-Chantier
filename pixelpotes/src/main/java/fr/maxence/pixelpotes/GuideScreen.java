package fr.maxence.pixelpotes;

import fr.maxence.pixelpotes.ui.Bouton;
import fr.maxence.pixelpotes.ui.Kit;
import fr.maxence.pixelpotes.ui.Theme;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/**
 * Guide du serveur (maquettes GuBienvenue, GuChantier, GuCamera) : 8 chapitres à gauche, illustration, titre,
 * accroche et points avec les touches en badges. S'ouvre tout seul à la première connexion, puis depuis
 * l'écran titre et le bouton « Guide » de l'inventaire.
 */
public class GuideScreen extends Screen {
    private static final int L = 410, H = 250, HAUT = 33, BAS = 32, COLONNE = 95, ILLU = 125;

    /** Un point du chapitre : touches affichées en badges devant le texte (peut être vide). */
    private record Point(String[] touches, String texte) {
        Point(String texte, String... touches) {
            this(touches, texte);
        }
    }

    private record Chapitre(String nom, int couleur, String image, String titre, String accroche, Point... points) { }

    private static final Chapitre[] CHAPITRES = {
            new Chapitre("Bienvenue", 0xFF5BD16B, "bienvenue", "Bienvenue sur Pixel Potes !",
                    "Une survie en difficile entre potes, avec des mods faits maison pour construire, se retrouver et s'amuser ensemble.",
                    new Point("Le monde est partagé : on construit, on récolte et on avance ensemble."),
                    new Point("Tout est installé par le launcher, rien à faire de ton côté."),
                    new Point("Ce guide présente tout en 2 minutes. Tu le retrouves sur l'écran titre et dans l'inventaire."),
                    new Point("Rejoins le Discord du serveur (bouton sur l'écran titre) : annonces, soirées et vocal.")),
            new Chapitre("Chantier", 0xFFFF8A3D, "chantier", "Chantier : vos gros builds",
                    "Choisis un schéma, pose son plan fantôme dans le monde et suis la construction bloc par bloc.",
                    new Point("ou le bouton Chantier de l'inventaire : plans, matériaux, équipe.", "H"),
                    new Point("La liste « À récolter » à gauche de l'écran compte les matières premières qui manquent."),
                    new Point("placer le plan, le tourner, le poser en visant.", "I", "R", "Entrée"),
                    new Point("Onglet Équipe : invite tes potes, chacun suit l'avancement.")),
            new Chapitre("Tes plans", 0xFFFF8A3D, "plans", "Importe et partage tes plans",
                    "Ramène tes propres schémas sur le serveur, ou pioche dans ceux des autres.",
                    new Point("Glisse un fichier .litematic, .schem ou .nbt dans la fenêtre Chantier (onglet Schémas) pour l'importer."),
                    new Point("Ou colle le lien d'un Google Sheets avec ta liste de matériaux."),
                    new Point("« Partager dans la galerie » : tout le serveur peut utiliser ton plan."),
                    new Point("« Choisir les coffres » : leur contenu compte dans ton stock.")),
            new Chapitre("Événements", 0xFF5BD16B, "evenements", "Des soirées événements",
                    "Cache-cache, et bientôt le loup-garou : on se retrouve tous dans un monde à part, puis retour en survie.",
                    new Point("ou le bouton Événement de l'inventaire : programme et parties.", "F7"),
                    new Point("Le launcher propose de rejoindre l'événement quand il commence."),
                    new Point("Cache-cache : 6 cartes, et tu peux te déguiser en bloc.")),
            new Chapitre("Ta caméra", 0xFFFF5C8A, "camera", "Ta caméra sur ton perso",
                    "Ta webcam s'affiche sur la tête de ton personnage : les autres te voient en jeu.",
                    new Point("allumer, éteindre et régler ta caméra.", "N"),
                    new Point("Pas de webcam ? L'appli DroidCam transforme ton téléphone en caméra."),
                    new Point("L'aperçu montre ce que voient tes potes, et tu coupes quand tu veux.")),
            new Chapitre("Journal", 0xFFF5C542, "journal", "Le journal du serveur",
                    "Les moments marquants de la survie, jour par jour, avec vos captures d'écran.",
                    new Point("ou le bouton Journal de l'inventaire.", "J"),
                    new Point("Ajoute un souvenir : un titre, une catégorie et une capture (F2 pour en prendre une)."),
                    new Point("Tout le monde voit le journal : c'est l'histoire du serveur.")),
            new Chapitre("Durabilité", 0xFF7CC4FF, "durabilite", "L'usure de ton équipement",
                    "Tes outils et ton armure affichent leur usure à l'écran, pour ne plus rien casser par surprise.",
                    new Point("Une petite jauge par outil et par pièce d'armure, en bas à droite."),
                    new Point("Un bandeau d'alerte en haut de l'écran quand un objet est presque cassé.")),
            new Chapitre("Les petits plus", 0xFFB18CFF, "petits_plus", "Les petits plus",
                    "Des mods pratiques pour jouer tranquille.",
                    new Point("grande carte du monde (la minimap reste à l'écran).", "M"),
                    new Point("À ta mort, une tombe garde tes affaires là où tu es tombé."),
                    new Point("voir la recette d'un objet, ses usages (liste à droite de l'inventaire).", "R", "U"),
                    new Point("Case poubelle dans l'inventaire, abattage d'arbres en entier à la hache, protection de ta base.")),
    };

    private static final Theme THEME = Theme.DEFAUT;
    private final Screen retour;
    /** Vue obligatoire (première fois) : pas de croix, ni « Passer », ni Échap ; seul « Terminer » ferme le guide. */
    private final boolean obligatoire;
    private int page = 0;
    private int x0, y0;

    public GuideScreen(Screen retour) {
        this(retour, false);
    }

    public GuideScreen(Screen retour, boolean obligatoire) {
        super(Component.literal("Guide du serveur"));
        this.retour = retour;
        this.obligatoire = obligatoire;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return !obligatoire;
    }

    @Override
    protected void init() {
        x0 = (width - L) / 2;
        y0 = (height - H) / 2;
        if (!obligatoire) addRenderableWidget(Bouton.fermer(x0, y0, L, THEME, this::onClose));
        Chapitre c = CHAPITRES[page];
        Theme accent = new Theme(c.couleur(), 0xFF0B1A0E, THEME.panneau(), THEME.carte(), THEME.bord(), THEME.texte(), THEME.doux(),
                THEME.voile(), THEME.fondImage());
        int yb = y0 + H - BAS + 6, hb = 19;
        boolean derniere = page == CHAPITRES.length - 1;
        String suivant = derniere ? "Terminer" : "Suivant";
        int ls = Kit.largeur(suivant, 13, true) + 22, lr = Kit.largeur("Retour", 13, true) + 18, lp = Kit.largeur("Passer le guide", 13, true) + 18;
        int x = x0 + L - 11 - ls;
        addRenderableWidget(new Bouton(x, yb, ls, hb, suivant, Bouton.Genre.PRINCIPAL, accent, () -> aller(page + 1))).taille(13);
        x -= 5 + lr;
        Bouton r = addRenderableWidget(new Bouton(x, yb, lr, hb, "Retour", Bouton.Genre.SECONDAIRE, THEME, () -> aller(page - 1)));
        r.taille(13);
        r.active = page > 0;
        x -= 5 + lp;
        if (!derniere && !obligatoire) addRenderableWidget(new Bouton(x, yb, lp, hb, "Passer le guide", Bouton.Genre.FILTRE, THEME, this::onClose)).taille(13);
    }

    private void aller(int p) {
        if (p >= CHAPITRES.length) {
            if (obligatoire) PixelPotes.guideTermine();
            minecraft.gui.setScreen(retour);
            return;
        }
        page = Math.max(0, p);
        rebuildWidgets();
    }

    @Override
    public void onClose() {
        if (!obligatoire) minecraft.gui.setScreen(retour);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent clic, boolean double_) {
        // Clic sur un chapitre de la colonne de gauche
        double mx = clic.x(), my = clic.y();
        if (mx >= x0 + 6 && mx < x0 + COLONNE - 6) {
            int i = (int) Math.floor((my - (y0 + HAUT + 7)) / 17);
            if (i >= 0 && i < CHAPITRES.length && my >= y0 + HAUT + 7) {
                aller(i);
                return true;
            }
        }
        return super.mouseClicked(clic, double_);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) { }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        Kit.fond(g, width, height, THEME);
        Kit.panneau(g, x0, y0, L, H, THEME);
        Chapitre c = CHAPITRES[page];
        // En-tête
        Kit.ecrireMilieu(g, "GUIDE DU SERVEUR", 17, true, x0 + 11, y0, HAUT, 0xFFFFFFFF);
        Kit.ecrireMilieu(g, "Tout ce qu'on peut faire sur Pixel Potes", 12, false, x0 + 11 + Kit.largeur("GUIDE DU SERVEUR", 17, true) + 6,
                y0, HAUT, THEME.doux());
        Kit.separateur(g, x0, y0 + HAUT, L);
        Kit.separateur(g, x0, y0 + H - BAS, L);
        g.fill(x0 + COLONNE, y0 + HAUT, x0 + COLONNE + 1, y0 + H - BAS, 0x14FFFFFF);
        // Chapitres
        for (int i = 0; i < CHAPITRES.length; i++) {
            int y = y0 + HAUT + 7 + i * 17, x = x0 + 6;
            boolean sur = mouseX >= x && mouseX < x0 + COLONNE - 6 && mouseY >= y && mouseY < y + 17;
            if (i == page) Kit.plein(g, x, y, COLONNE - 12, 17, 0x12FFFFFF);
            else if (sur) Kit.plein(g, x, y, COLONNE - 12, 17, 0x0AFFFFFF);
            int col = CHAPITRES[i].couleur();
            if (i <= page) Kit.rond(g, x + 5, y + 4, 8, col);
            else Kit.contour(g, x + 5, y + 4, 8, 8, 0xFF3A4656);
            if (i < page) Kit.symbole(g, "coche", x + 6, y + 5, 6, 0xFF0B1A0E);
            int texte = i == page ? 0xFFFFFFFF : i < page ? 0xFF8FA6BF : 0xFF5D6B7C;
            Kit.ecrireMilieu(g, CHAPITRES[i].nom(), 13, true, x + 18, y, 17, texte);
        }
        // Illustration
        int cx = x0 + COLONNE + 12, cy = y0 + HAUT + 10;
        Identifier image = Identifier.fromNamespaceAndPath(PixelPotes.MODID, "textures/gui/guide/" + c.image() + ".png");
        Kit.plein(g, cx - 1, cy - 1, ILLU + 2, ILLU + 2, 0x14FFFFFF);
        g.blit(RenderPipelines.GUI_TEXTURED, image, cx, cy, 0f, 0f, ILLU, ILLU, 320, 320, 320, 320);
        // Texte
        int tx = cx + ILLU + 11, lt = x0 + L - 12 - tx, ty = cy;
        Kit.ecrire(g, (page + 1) + " / " + CHAPITRES.length, 11, true, tx, ty, c.couleur());
        ty += 10;
        ty += lignes(g, c.titre(), 24, true, tx, ty, lt, 0xFFFFFFFF, 12) + 4;
        ty += lignes(g, c.accroche(), 13, false, tx, ty, lt, THEME.doux(), 7) + 6;
        for (Point p : c.points()) {
            Kit.rond(g, tx, ty + 2, 3, c.couleur());
            int px = tx + 7;
            for (String t : p.touches()) {
                int lk = Math.max(11, Kit.largeur(t, 12, true) + 6);
                Kit.plein(g, px, ty - 2, lk, 11, 0x1AFFFFFF);
                Kit.contour(g, px, ty - 2, lk, 11, 0x38FFFFFF);
                g.fill(px + 1, ty + 8, px + lk - 1, ty + 9, 0x38FFFFFF);
                Kit.ecrireCentre(g, t, 12, true, px + lk / 2, ty, 0xFFFFFFFF);
                px += lk + 3;
            }
            int h = lignesDecalees(g, p.texte(), tx + 7, px, ty, x0 + L - 12, 0xFFC9D6E3);
            ty += Math.max(h, 7) + 5;
        }
        // Progression
        int dx = x0 + 11, dy = y0 + H - BAS / 2 - 1;
        for (int i = 0; i < CHAPITRES.length; i++) {
            int l = i == page ? 9 : 3;
            Kit.plein(g, dx, dy, l, 3, i == page ? c.couleur() : 0x2EFFFFFF);
            dx += l + 3;
        }
        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    /** Texte sur plusieurs lignes, hauteur de ligne donnée. Renvoie la hauteur utilisée. */
    private int lignes(GuiGraphicsExtractor g, String s, int px, boolean gras, int x, int y, int largeur, int couleur, int pas) {
        List<FormattedCharSequence> ls = Kit.police().split(Kit.texte(s, px, gras), largeur);
        for (int i = 0; i < ls.size(); i++) g.text(Kit.police(), ls.get(i), x, y + i * pas - Kit.decalage(px), couleur, false);
        return ls.size() * pas;
    }

    /** Texte d'un point : la 1re ligne commence après les badges (x1), les suivantes à x. */
    private int lignesDecalees(GuiGraphicsExtractor g, String s, int x, int x1, int y, int droite, int couleur) {
        String reste = s;
        int ligne = 0;
        while (!reste.isEmpty()) {
            int debut = ligne == 0 ? x1 : x;
            int largeur = droite - debut;
            String ecrit = premiereLigne(reste, largeur);
            if (ecrit.isEmpty()) break;
            Kit.ecrire(g, ecrit, 12, false, debut, y + ligne * 7, couleur);
            reste = reste.substring(Math.min(reste.length(), ecrit.length())).stripLeading();
            ligne++;
        }
        return ligne * 7;
    }

    private static String premiereLigne(String s, int largeur) {
        String[] mots = s.split(" ");
        StringBuilder b = new StringBuilder();
        for (String m : mots) {
            String essai = b.isEmpty() ? m : b + " " + m;
            if (Kit.largeur(essai, 12, false) > largeur && !b.isEmpty()) break;
            b.setLength(0);
            b.append(essai);
        }
        return b.toString();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
