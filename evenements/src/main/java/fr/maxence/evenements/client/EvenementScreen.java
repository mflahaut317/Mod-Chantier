package fr.maxence.evenements.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.maxence.evenements.Paquets;
import fr.maxence.evenements.Recu;
import fr.maxence.pixelpotes.ui.Bouton;
import fr.maxence.pixelpotes.ui.Kit;
import fr.maxence.pixelpotes.ui.Theme;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Écran « Événement » (F7), dessiné à l'identique des maquettes du kit Pixel Potes (style A, verre sombre) :
 * Accueil, Programme, Nouvel événement et Jeux. 1 px de maquette = ½ unité d'interface : le panneau de
 * 820 × 500 px de la maquette fait 410 × 250 ici.
 * Chaque bouton envoie la commande correspondante au serveur, qui fait les mêmes vérifications qu'au clavier.
 */
public class EvenementScreen extends Screen {
    private static final int L = 410, H = 250;
    /** Colonne de gauche / colonne de droite (maquette : 22 px de marge, colonne droite de 250 px). */
    private static final int G = 11, LG = 254, XD = 274, LD = 125, HAUT = 43, BAS = 240;
    private static final DateTimeFormatter LISIBLE = DateTimeFormatter.ofPattern("EEEE d MMMM 'à' HH'h'mm", Locale.FRENCH);

    private enum Onglet { ACCUEIL, PROGRAMME, NOUVEAU, JEUX }

    private Onglet onglet = Onglet.ACCUEIL;
    private int versionVue = -1;
    private int x0, y0;
    private Theme theme = Theme.DEFAUT;

    // Nouvel événement
    private YearMonth mois = YearMonth.now();
    private LocalDate jour = LocalDate.now();
    private int heure = 21, minute = 0;
    private String titre = "", description = "";
    private String jeuPrevu = "cachecache";
    private boolean blocsPrevu = true, autoPrevu = true;
    private String cartePrevue = "";
    private int secondesPrevues = 30, minutesPrevues = 5;

    // Cache-cache
    private int chercheur = 0; // 0 = au hasard, sinon index dans les participants + 1
    private int secondes = 30, minutes = 5;
    /** Onglet Jeux : jeu affiché (« cachecache » ou « loupgarou », vide = pas encore choisi) et durée du débat. */
    private String jeuOnglet = "";
    /** Cache-cache en plusieurs manches, carte tirée au hasard à chaque manche. */
    private int manchesChoisies = 1;
    private boolean carteHasard = false;
    private int debat = 90;
    private static final int ROUGE = 0xFFE84D4D;
    private static final Theme THEME_LG = new Theme(ROUGE, 0xFFFFFFFF, 0xD8161922, 0x10FFFFFF, 0x22FFFFFF, 0xFFFFFFFF,
            0xFF8A8F9C, 0x00000000, null);
    private static boolean blocs;
    private static String dernierPreset = "";
    private String nomCarte = "";
    private int invite = 0;
    // Interrupteur « Ouvrir tout seul » : le bouton glisse en douceur
    private float interrupteur = 1f;
    private long dernierDessin;

    private record Soiree(String date, String titre, String description, String jeu, String jeuId, String reglages, boolean auto) {}

    /** Numéro (1, 2…) de la soirée en cours de modification, 0 = nouvel événement. */
    private int modifie = 0;

    public EvenementScreen() {
        super(Component.literal("Événement"));
    }

    private static Paquets.Etat etat() { return Recu.etat; }

    private boolean organisateur() { return etat() != null && etat().organisateur(); }

    private List<Soiree> programme() {
        List<Soiree> liste = new ArrayList<>();
        if (etat() == null) return liste;
        try {
            for (JsonElement e : JsonParser.parseString(etat().programme()).getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject();
                liste.add(new Soiree(o.get("date").getAsString(), o.get("titre").getAsString(),
                        o.has("description") ? o.get("description").getAsString() : "",
                        nomDuJeu(o.has("jeu") ? o.get("jeu").getAsString() : ""),
                        o.has("jeu_id") ? o.get("jeu_id").getAsString() : "",
                        o.has("reglages") ? o.get("reglages").getAsString() : "",
                        o.has("auto") && o.get("auto").getAsBoolean()));
            }
        } catch (Exception ignored) { }
        return liste;
    }

    private void commande(String c) {
        EvenementsClient.envoyer(c);
    }

    // ---------- Boutons du kit (coordonnées relatives au panneau) ----------

    private Bouton bouton(Bouton.Genre genre, String texte, int x, int y, int l, int h, Consumer<Bouton> action) {
        Bouton[] b = new Bouton[1];
        b[0] = addRenderableWidget(new Bouton(x0 + x, y0 + y, l, h, texte, genre, theme, () -> action.accept(b[0])));
        return b[0];
    }

    private Bouton carte(String etiquette, String valeur, int x, int y, int l, int h, Runnable action) {
        return bouton(Bouton.Genre.CARTE, valeur, x, y, l, h, b -> action.run()).etiquette(etiquette);
    }

    // ---------- Listes déroulantes ----------

    /** Liste ouverte sous une carte : options, choix actuel, et ce qu'on fait du choix. */
    private record Menu(int x, int y, int l, List<String> options, int choisi, java.util.function.IntConsumer choix) {}

    private static final int LIGNE_MENU = 14, MENU_MAX = 8;
    private Menu menu;
    private int menuDefil;
    /** Cartes qui ouvrent une liste : un petit chevron est dessiné à droite. */
    private final List<int[]> chevrons = new ArrayList<>();

    /** Carte de réglage qui ouvre une liste déroulante au clic. */
    private Bouton deroulant(String etiquette, String valeur, int x, int y, int l, int h, List<String> options, int choisi,
                             java.util.function.IntConsumer choix) {
        chevrons.add(new int[]{x0 + x + l - 13, y0 + y + h / 2 - 1});
        return carte(etiquette, valeur, x, y, l, h, () -> {
            int haut = Math.min(options.size(), MENU_MAX) * LIGNE_MENU + 4;
            int ym = y0 + y + h + 2;
            if (ym + haut > height - 4) ym = y0 + y - 2 - haut; // pas de place dessous : la liste s'ouvre vers le haut
            menu = new Menu(x0 + x, ym, l, options, choisi, choix);
            menuDefil = Math.max(0, Math.min(choisi - MENU_MAX / 2, options.size() - MENU_MAX));
        });
    }

    private int menuHauteur() { return Math.min(menu.options().size(), MENU_MAX) * LIGNE_MENU + 4; }

    private int ligneSous(double mx, double my) {
        if (menu == null || mx < menu.x() || mx >= menu.x() + menu.l() || my < menu.y() + 2 || my >= menu.y() + menuHauteur() - 2) return -1;
        int i = menuDefil + (int) ((my - menu.y() - 2) / LIGNE_MENU);
        return i < menu.options().size() ? i : -1;
    }

    private void dessinerMenu(GuiGraphicsExtractor g, int mx, int my) {
        int h = menuHauteur();
        Kit.halo(g, menu.x(), menu.y(), menu.l(), h, 0x66000000);
        Kit.plein(g, menu.x(), menu.y(), menu.l(), h, 0xF5161922);
        Kit.contour(g, menu.x(), menu.y(), menu.l(), h, 0x26FFFFFF);
        int survol = ligneSous(mx, my);
        int fin = Math.min(menu.options().size(), menuDefil + MENU_MAX);
        for (int i = menuDefil; i < fin; i++) {
            int ly = menu.y() + 2 + (i - menuDefil) * LIGNE_MENU;
            if (i == survol) Kit.plein(g, menu.x() + 2, ly, menu.l() - 4, LIGNE_MENU, 0x1AFFFFFF);
            boolean c = i == menu.choisi();
            Kit.ecrireMilieu(g, Kit.couper(menu.options().get(i), 12, c, menu.l() - 22), 12, c, menu.x() + 7, ly, LIGNE_MENU,
                    c ? theme.accent() : theme.texte());
            if (c) Kit.symbole(g, "coche", menu.x() + menu.l() - 13, ly + 3, 8, theme.accent());
        }
        if (menu.options().size() > MENU_MAX) {
            int hb = Math.max(8, (h - 4) * MENU_MAX / menu.options().size());
            int yb = menu.y() + 2 + (h - 4 - hb) * menuDefil / (menu.options().size() - MENU_MAX);
            Kit.plein(g, menu.x() + menu.l() - 3, yb, 2, hb, 0x40FFFFFF);
        }
    }

    /** Petit chevron « vers le bas » dessiné au trait. */
    private static void chevron(GuiGraphicsExtractor g, int x, int y, int c) {
        for (int i = 0; i < 3; i++) {
            g.fill(x + i, y + i, x + i + 1, y + i + 1, c);
            g.fill(x + 4 - i, y + i, x + 5 - i, y + i + 1, c);
        }
    }

    private Bouton petit(String signe, int x, int y, Runnable action) {
        return bouton(Bouton.Genre.PETIT, signe, x, y, 11, 11, b -> action.run()).taille(13);
    }

    private EditBox champ(int x, int y, int l, int h, String valeur, String indice, int max, Consumer<String> rappel) {
        // texte centré dans la zone arrondie (même correction de ligne de base que Kit.ecrire)
        int yt = y + (h - Kit.hauteur(12) + 1) / 2 - Kit.decalage(12);
        EditBox e = addRenderableWidget(new EditBox(font, x0 + x + 6, y0 + yt, l - 12, 9, Component.literal(indice)));
        e.setBordered(false);
        e.setMaxLength(max);
        e.setTextColor(theme.texte());
        e.setTextShadow(false);
        e.addFormatter((s, curseur) -> Kit.formater(s, 12));
        e.setHint(Kit.texte(indice, 12, false).withColor(theme.doux()));
        e.setValue(valeur);
        e.setResponder(rappel);
        return e;
    }

    /** Champ de compteur : au clic il se vide pour taper le nombre ; s'il reste vide, l'ancienne valeur revient. */
    private final class ChampNombre extends EditBox {
        final String suffixe;
        final int px, centre;
        String avant = "";
        boolean modifiable = true;

        @Override
        public void setEditable(boolean e) {
            modifiable = e;
            super.setEditable(e);
        }

        ChampNombre(net.minecraft.client.gui.Font f, int x, int y, String suffixe, int px, int centre) {
            super(f, x, y, 20, 9, Component.literal(suffixe));
            this.suffixe = suffixe;
            this.px = px;
            this.centre = centre;
        }

        @Override
        public void setFocused(boolean focus) {
            if (focus && !isFocused()) {
                avant = getValue();
                setValue("");
            } else if (!focus && isFocused() && getValue().isEmpty()) {
                setValue(avant);
            }
            super.setFocused(focus);
        }

        /** Entrée valide la saisie : le champ perd la main et l'unité revient. */
        @Override
        public boolean keyPressed(net.minecraft.client.input.KeyEvent touche) {
            if (touche.isConfirmation()) {
                EvenementScreen.this.setFocused(null);
                setFocused(false);
                return true;
            }
            return super.keyPressed(touche);
        }

        /** Nombre + unité centrés entre « − » et « + » (recalculé à chaque image, car la largeur change en tapant). */
        void placer() {
            String v = getValue().isEmpty() ? " " : getValue();
            // pendant la saisie : le nombre et le curseur seuls ; sinon : nombre + unité
            int ln = Kit.largeur(v, px, true), total = ln + (isFocused() ? 4 : Kit.largeur(suffixe, px, true));
            setX(centre - total / 2);
            // largeur fixe généreuse : Minecraft mesure avec sa police pixel (plus large que Montserrat) et ferait
            // défiler le texte, cachant les premiers chiffres tapés
            if (getWidth() != 40) setWidth(40);
        }
    }

    private final List<ChampNombre> nombres = new ArrayList<>();

    /**
     * Valeur de compteur qu'on peut aussi taper au clavier (clic dessus, puis chiffres).
     * x..x+l = l'espace entre les boutons « − » et « + » ; la valeur est bornée entre min et max.
     */
    private ChampNombre nombre(int x, int y, int l, int h, int valeur, int px, String suffixe, int min, int max,
                               java.util.function.IntConsumer rappel) {
        int yt = y + (h - Kit.hauteur(px) + 1) / 2 - Kit.decalage(px);
        ChampNombre e = addRenderableWidget(new ChampNombre(font, x0 + x, y0 + yt, suffixe, px, x0 + x + l / 2));
        e.setBordered(false);
        e.setMaxLength(3);
        e.setTextColor(theme.texte());
        e.setTextColorUneditable(theme.doux());
        e.setTextShadow(false);
        e.addFormatter((s, curseur) -> net.minecraft.util.FormattedCharSequence.forward(s,
                net.minecraft.network.chat.Style.EMPTY.withFont(Kit.police(px, true))));
        e.setValue(String.valueOf(valeur));
        e.setResponder(v -> {
            String chiffres = v.replaceAll("[^0-9]", "");
            if (!chiffres.equals(v)) { e.setValue(chiffres); return; }
            if (chiffres.isEmpty()) return;
            rappel.accept(Math.max(min, Math.min(max, Integer.parseInt(chiffres))));
        });
        nombres.add(e);
        e.placer();
        return e;
    }

    private void aller(Onglet o) {
        onglet = o;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        nombres.clear();
        chevrons.clear();
        menu = null;
        x0 = (width - L) / 2;
        y0 = (height - H) / 2;
        versionVue = Recu.version;
        // Un seul thème pour tout l'écran Événement (vert Pixel Potes, comme les maquettes)
        theme = Theme.charger(fr.maxence.evenements.Evenements.MODID, "evenements");
        addRenderableWidget(fr.maxence.pixelpotes.ui.Bouton.fermer(x0, y0, L, theme, this::onClose));
        // Onglets en pastille, à droite de l'en-tête
        List<String> noms = new ArrayList<>(List.of("Accueil", "Programme"));
        if (organisateur()) noms.add("Jeux");
        int x = L - G - 2;
        for (int i = noms.size() - 1; i >= 0; i--) {
            String n = noms.get(i);
            int l = Kit.largeur(n, 12, true) + 16;
            x -= l;
            Onglet o = switch (n) { case "Accueil" -> Onglet.ACCUEIL; case "Programme" -> Onglet.PROGRAMME; default -> Onglet.JEUX; };
            bouton(Bouton.Genre.ONGLET, n, x, 9, l, 15, b -> aller(o))
                    .choisi(onglet == o || (o == Onglet.PROGRAMME && onglet == Onglet.NOUVEAU));
            x -= 3;
        }
        if (etat() == null) return;
        switch (onglet) {
            case ACCUEIL -> initAccueil();
            case PROGRAMME -> initProgramme();
            case NOUVEAU -> initNouveau();
            case JEUX -> initJeux();
        }
    }

    private int debutOnglets() {
        int n = organisateur() ? 3 : 2;
        int l = 0;
        for (String s : List.of("Accueil", "Programme", "Jeux").subList(0, n)) l += Kit.largeur(s, 12, true) + 16;
        return L - G - 2 - l - 3 * (n - 1);
    }

    // ---------- Accueil ----------

    private void initAccueil() {
        var e = etat();
        boolean peut = e.ouvert() || e.organisateur() || e.aide();
        bouton(Bouton.Genre.PRINCIPAL, e.dedans() ? "Tu es dans l'événement" : "Rejoindre l'événement", G, 79, LG - 85, 23,
                b -> commande("event rejoindre")).actif(!e.dedans() && peut);
        bouton(Bouton.Genre.SECONDAIRE, "Revenir en survie", G + LG - 80, 79, 80, 23, b -> commande("event quitter")).actif(e.dedans());
        int lc = (LG - 5) / 2;
        if (e.organisateur()) {
            carte("Accès", e.ouvert() ? "Fermer l'événement" : "Ouvrir à tout le monde", G, 118, lc, 28,
                    () -> commande(e.ouvert() ? "event fermer" : "event ouvrir"));
            carte("Préparer", "Seul, en créatif", G + lc + 5, 118, lc, 28, () -> commande("event preparer"));
            carte("Construction", e.construction() ? "Activée" : "Désactivée", G, 151, lc, 28, () -> commande("event construire"))
                    .choisi(e.construction()).actif(e.dedans());
            carte("Arrivée", "Placer ici", G + lc + 5, 151, lc, 28, () -> commande("event spawn")).actif(e.dedans());
            List<String> enLigne = e.enLigne();
            if (invite >= enLigne.size()) invite = 0;
            bouton(Bouton.Genre.CARTE, enLigne.isEmpty() ? "Personne d'autre en ligne" : "Aide : " + enLigne.get(invite) + "  ▸",
                    G, 184, LG - 45, 18, b -> { invite = (invite + 1) % Math.max(1, enLigne.size()); rebuildWidgets(); })
                    .taille(12).actif(enLigne.size() > 1);
            bouton(Bouton.Genre.SECONDAIRE, "Inviter", G + LG - 40, 184, 40, 18,
                    b -> commande("event inviter " + enLigne.get(invite))).actif(!enLigne.isEmpty());
        } else if (e.aide()) {
            carte("Construction", e.construction() ? "Activée" : "Désactivée", G, 118, lc, 28, () -> commande("event construire"))
                    .choisi(e.construction()).actif(e.dedans());
        }
    }

    // ---------- Programme ----------

    private void initProgramme() {
        if (!organisateur()) return;
        List<Soiree> liste = programme();
        for (int i = 0; i < Math.min(liste.size(), 3); i++) {
            final int numero = i + 1;
            bouton(Bouton.Genre.SECONDAIRE, "Retirer", L - G - 7 - 40, 52 + i * 44 + 11, 40, 17,
                    b -> commande("event annuler " + numero));
            Soiree s = liste.get(i);
            bouton(Bouton.Genre.SECONDAIRE, "Modifier", L - G - 7 - 40 - 5 - 46, 52 + i * 44 + 11, 46, 17,
                    b -> modifier(numero, s));
        }
        bouton(Bouton.Genre.PRINCIPAL, "+ Nouvel événement", G, 217, L - 2 * G, 23, b -> {
            modifie = 0;
            jour = LocalDate.now();
            mois = YearMonth.now();
            aller(Onglet.NOUVEAU);
        });
    }

    /** Ouvre le formulaire rempli avec la soirée choisie ; « Enregistrer » la remplace. */
    private void modifier(int numero, Soiree s) {
        modifie = numero;
        try {
            var d = java.time.OffsetDateTime.parse(s.date()).atZoneSameInstant(java.time.ZoneId.of("Europe/Paris"));
            jour = d.toLocalDate();
            mois = YearMonth.from(jour);
            heure = d.getHour();
            minute = d.getMinute();
        } catch (Exception ignored) {
            jour = LocalDate.now();
            mois = YearMonth.now();
        }
        titre = s.titre();
        description = s.description();
        jeuPrevu = s.jeuId();
        autoPrevu = s.auto();
        cartePrevue = "";
        for (String r : s.reglages().split(";")) {
            String[] kv = r.split("=", 2);
            if (kv.length < 2) continue;
            switch (kv[0].trim()) {
                case "mode" -> blocsPrevu = kv[1].trim().equals("blocs");
                case "carte" -> cartePrevue = kv[1].trim();
                case "s" -> { try { secondesPrevues = Integer.parseInt(kv[1].trim()); } catch (NumberFormatException ignored) { } }
                case "m" -> { try { minutesPrevues = Integer.parseInt(kv[1].trim()); } catch (NumberFormatException ignored) { } }
                default -> { }
            }
        }
        aller(Onglet.NOUVEAU);
    }

    // ---------- Nouvel événement ----------

    private void initNouveau() {
        // Calendrier (colonne gauche, 150 de large)
        bouton(Bouton.Genre.PETIT, "‹", 18, 50, 15, 15, b -> { mois = mois.minusMonths(1); rebuildWidgets(); })
                .actif(mois.isAfter(YearMonth.now()));
        bouton(Bouton.Genre.PETIT, "›", 139, 50, 15, 15, b -> { mois = mois.plusMonths(1); rebuildWidgets(); });
        int decalage = mois.atDay(1).getDayOfWeek().getValue() - 1;
        for (int d = 1; d <= mois.lengthOfMonth(); d++) {
            LocalDate date = mois.atDay(d);
            int c = decalage + d - 1;
            bouton(Bouton.Genre.JOUR, String.valueOf(d), 20 + (c % 7) * 19, 79 + (c / 7) * 17, 17, 15, b -> {
                jour = date;
                rebuildWidgets();
            }).choisi(date.equals(jour)).actif(!date.isBefore(LocalDate.now()));
        }
        // Heure : deux compteurs sous le calendrier
        petit("−", 30, 216, () -> { heure = (heure + 23) % 24; rebuildWidgets(); });
        petit("+", 64, 216, () -> { heure = (heure + 1) % 24; rebuildWidgets(); });
        petit("−", 97, 216, () -> { minute = (minute + 55) % 60; rebuildWidgets(); });
        petit("+", 131, 216, () -> { minute = (minute + 5) % 60; rebuildWidgets(); });
        nombre(42, 216, 21, 11, heure, 18, "", 0, 23, v -> heure = v).setValue(String.format(Locale.ROOT, "%02d", heure));
        nombre(109, 216, 21, 11, minute, 18, "", 0, 59, v -> minute = v).setValue(String.format(Locale.ROOT, "%02d", minute));
        // Titre et description
        champ(170, 51, 90, 18, titre, "Soirée cache-cache", 60, v -> titre = v);
        champ(265, 51, 134, 18, description, "Venez nombreux !", 200, v -> description = v);
        // Jeu préparé
        boolean aJeu = !jeuPrevu.isEmpty();
        boolean jeu = "cachecache".equals(jeuPrevu); // réglages propres au cache-cache (mode, temps)
        // Seules les cartes rattachées au jeu choisi sont proposées
        List<String> cartes = aJeu ? Recu.cartes.de(jeuPrevu) : List.of();
        if (!cartes.contains(cartePrevue)) cartePrevue = "";
        // Clic : Cache-cache → Loup-Garou → Aucun → Cache-cache
        carte("Jeu", aJeu ? nomDuJeu(jeuPrevu) : "Aucun", 170, 86, 112, 28, () -> {
            jeuPrevu = switch (jeuPrevu) {
                case "cachecache" -> "loupgarou";
                case "loupgarou" -> "";
                default -> "cachecache";
            };
            rebuildWidgets();
        }).choisi(aJeu);
        deroulant("Mode", blocsPrevu ? "Blocs (Prop Hunt)" : "Classique", 287, 86, 112, 28,
                List.of("Classique", "Blocs (Prop Hunt)"), blocsPrevu ? 1 : 0, i -> { blocsPrevu = i == 1; rebuildWidgets(); }).actif(jeu);
        List<String> choixCartes = new ArrayList<>();
        choixCartes.add("Celle du moment");
        choixCartes.addAll(cartes);
        deroulant("Carte", cartePrevue.isEmpty() ? "Celle du moment" : cartePrevue, 170, 119, 112, 28, choixCartes,
                cartePrevue.isEmpty() ? 0 : cartes.indexOf(cartePrevue) + 1,
                i -> { cartePrevue = i == 0 ? "" : cartes.get(i - 1); rebuildWidgets(); }).actif(aJeu && !cartes.isEmpty());
        petit("−", 293, 133, () -> { secondesPrevues = Math.max(5, secondesPrevues - 5); rebuildWidgets(); }).actif(jeu);
        petit("+", 325, 133, () -> { secondesPrevues = Math.min(300, secondesPrevues + 5); rebuildWidgets(); }).actif(jeu);
        petit("−", 343, 133, () -> { minutesPrevues = Math.max(1, minutesPrevues - 1); rebuildWidgets(); }).actif(jeu);
        petit("+", 382, 133, () -> { minutesPrevues = Math.min(60, minutesPrevues + 1); rebuildWidgets(); }).actif(jeu);
        nombre(305, 133, 20, 11, secondesPrevues, 11, " s", 5, 300, v -> secondesPrevues = v).setEditable(jeu);
        nombre(355, 133, 27, 11, minutesPrevues, 11, " min", 1, 60, v -> minutesPrevues = v).setEditable(jeu);
        // Publier / Annuler
        bouton(Bouton.Genre.PRINCIPAL, modifie > 0 ? "Enregistrer" : "Publier", 170, 217, 174, 23, b -> publier());
        bouton(Bouton.Genre.SECONDAIRE, "Annuler", 349, 217, 50, 23, b -> { modifie = 0; titre = ""; description = ""; aller(Onglet.PROGRAMME); });
    }

    /** L'interrupteur « Ouvrir tout seul » se clique sur toute sa ligne. */
    @Override
    public boolean mouseClicked(MouseButtonEvent clic, boolean double_) {
        // Liste ouverte : un clic choisit une ligne, ailleurs il la ferme (et rien d'autre ne réagit)
        if (menu != null) {
            int i = ligneSous(clic.x(), clic.y());
            Menu m = menu;
            menu = null;
            if (i >= 0) m.choix().accept(i);
            return true;
        }
        // Clic en dehors d'un compteur en cours de saisie : on valide (l'unité revient)
        for (ChampNombre n : nombres) {
            if (n.isFocused() && !n.isMouseOver(clic.x(), clic.y())) {
                setFocused(null);
                n.setFocused(false);
            }
        }
        if (onglet == Onglet.NOUVEAU) {
            double x = clic.x() - x0, y = clic.y() - y0;
            if (x >= 170 && x <= 399 && y >= 153 && y <= 178) {
                autoPrevu = !autoPrevu;
                return true;
            }
        }
        return super.mouseClicked(clic, double_);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (menu != null) {
            menuDefil = Math.max(0, Math.min(menu.options().size() - MENU_MAX, menuDefil - (int) Math.signum(vertical)));
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent touche) {
        if (menu != null && touche.key() == 256) { // Échap ferme seulement la liste
            menu = null;
            return true;
        }
        return super.keyPressed(touche);
    }

    private void publier() {
        String t = titre.replace("|", "/").trim();
        if (t.isEmpty()) return;
        String date = jour.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        String h = String.format(Locale.ROOT, "%02d:%02d", heure, minute);
        String d = description.replace("|", "/").replace("\n", " ").trim();
        StringBuilder options = new StringBuilder();
        if (!jeuPrevu.isEmpty()) {
            options.append("jeu=").append(jeuPrevu);
            if (jeuPrevu.equals("cachecache")) options.append(";mode=").append(blocsPrevu ? "blocs" : "classique")
                    .append(";s=").append(secondesPrevues).append(";m=").append(minutesPrevues);
            if (!cartePrevue.isEmpty()) options.append(";carte=").append(cartePrevue);
        }
        if (autoPrevu) options.append(options.isEmpty() ? "" : ";").append("auto=1");
        // Modification : l'ancienne version est retirée, puis la nouvelle est programmée
        if (modifie > 0) commande("event annuler " + modifie);
        modifie = 0;
        commande("event planifier " + date + " " + h + " " + t + " | " + d + (options.isEmpty() ? "" : " | " + options));
        titre = "";
        description = "";
        aller(Onglet.PROGRAMME);
    }

    // ---------- Jeux ----------

    private void initJeux() {
        var e = etat();
        // Jeu préparé pour la soirée : appliqué une fois à l'arrivée des réglages
        String preset = Recu.cartes.preset();
        if (!preset.equals(dernierPreset)) {
            dernierPreset = preset;
            var r = new java.util.HashMap<String, String>();
            for (String m : preset.split(";")) {
                int egal = m.indexOf('=');
                if (egal > 0) r.put(m.substring(0, egal), m.substring(egal + 1));
            }
            if (r.containsKey("mode")) blocs = "blocs".equals(r.get("mode"));
            try { if (r.containsKey("s")) secondes = Integer.parseInt(r.get("s")); } catch (NumberFormatException ignored) { }
            try { if (r.containsKey("m")) minutes = Integer.parseInt(r.get("m")); } catch (NumberFormatException ignored) { }
            try { if (r.containsKey("d")) debat = Integer.parseInt(r.get("d")); } catch (NumberFormatException ignored) { }
            if (r.containsKey("jeu")) jeuOnglet = r.get("jeu");
        }
        if (e.lgEnCours()) jeuOnglet = "loupgarou";
        else if (e.jeuEnCours()) jeuOnglet = "cachecache";
        if (jeuOnglet.isEmpty()) jeuOnglet = "cachecache";
        // Choix du jeu (le bouton Loup-Garou est rouge, comme ses écrans)
        bouton(Bouton.Genre.ONGLET, "Cache-cache", G + 1, 37, 69, 15, b -> { jeuOnglet = "cachecache"; rebuildWidgets(); })
                .choisi(jeuOnglet.equals("cachecache"));
        Theme normal = theme;
        theme = THEME_LG;
        bouton(Bouton.Genre.ONGLET, "Loup-Garou", G + 72, 37, 69, 15, b -> { jeuOnglet = "loupgarou"; rebuildWidgets(); })
                .choisi(jeuOnglet.equals("loupgarou"));
        if (jeuOnglet.equals("loupgarou")) {
            initLoupGarou(e);
            theme = normal;
            return;
        }
        theme = normal;
        List<String> noms = e.participants();
        if (chercheur > noms.size()) chercheur = 0;
        int lc = (LG - 5) / 2;
        List<String> joueursChoix = new ArrayList<>();
        joueursChoix.add("Au hasard");
        joueursChoix.addAll(noms);
        deroulant("Chercheur", chercheur == 0 ? "Au hasard" : noms.get(chercheur - 1), G, 57, lc, 28, joueursChoix, chercheur,
                i -> { chercheur = i; rebuildWidgets(); });
        deroulant("Mode", blocs ? "Blocs (Prop Hunt)" : "Classique", G + lc + 5, 57, lc, 28,
                List.of("Classique", "Blocs (Prop Hunt)"), blocs ? 1 : 0, i -> { blocs = i == 1; rebuildWidgets(); }).choisi(blocs);
        var cartes = Recu.cartes;
        List<String> liste = cartes.de("cachecache"); // onglet Jeux = cache-cache : ses cartes seulement
        List<String> choix = new ArrayList<>();
        choix.add("Au hasard");
        choix.addAll(liste);
        deroulant("Carte", carteHasard ? "Au hasard" : cartes.active().isEmpty() ? "Aucune" : cartes.active(), G, 90, lc, 28, choix,
                carteHasard ? 0 : liste.indexOf(cartes.active()) + 1, i -> {
                    if (i == 0) { carteHasard = true; rebuildWidgets(); }
                    else { carteHasard = false; commande("event carte choisir " + liste.get(i - 1)); }
                })
                .actif(!liste.isEmpty() && !e.jeuEnCours() && !e.lgEnCours());
        petit("−", G + 6, 137, () -> { manchesChoisies = Math.max(1, manchesChoisies - 1); rebuildWidgets(); });
        petit("+", G + 74, 137, () -> { manchesChoisies = Math.min(10, manchesChoisies + 1); rebuildWidgets(); });
        int xt = G + lc + 5;
        petit("−", xt + 6, 104, () -> { secondes = Math.max(5, secondes - 5); rebuildWidgets(); });
        petit("+", xt + 42, 104, () -> { secondes = Math.min(300, secondes + 5); rebuildWidgets(); });
        petit("−", xt + 64, 104, () -> { minutes = Math.max(1, minutes - 1); rebuildWidgets(); });
        petit("+", xt + 106, 104, () -> { minutes = Math.min(60, minutes + 1); rebuildWidgets(); });
        nombre(xt + 18, 104, 23, 11, secondes, 11, " s", 5, 300, v -> secondes = v);
        nombre(xt + 76, 104, 29, 11, minutes, 11, " min", 1, 60, v -> minutes = v);
        champ(G, 167, LG - 53, 16, nomCarte, "Nom de la nouvelle carte", 24, v -> nomCarte = v);
        bouton(Bouton.Genre.SECONDAIRE, "Enregistrer ici", G + LG - 48, 167, 48, 16, b -> {
            String n = nomCarte.trim().replaceAll("\\s+", "_").replaceAll("[^A-Za-z0-9_-]", "");
            if (n.isEmpty()) return;
            commande("event carte ajouter " + n);
            nomCarte = "";
        }).taille(11).actif(e.dedans());
        bouton(Bouton.Genre.PRINCIPAL, "Lancer la partie", G, 217, LG - 55, 23, b -> {
            String qui = chercheur == 0 ? "hasard" : noms.get(chercheur - 1);
            commande("cachecache soiree " + qui + " " + secondes + " " + minutes + " " + manchesChoisies + " "
                    + (carteHasard ? "hasard" : "actuelle") + (blocs ? " blocs" : ""));
        }).actif(!e.jeuEnCours() && !e.lgEnCours() && noms.size() >= 2);
        bouton(Bouton.Genre.SECONDAIRE, "Arrêter", G + LG - 50, 217, 50, 23, b -> commande("cachecache stop")).actif(e.jeuEnCours());
    }


    private void initLoupGarou(Paquets.Etat e) {
        int lc = (LG - 5) / 2, xt = G + lc + 5;
        List<String> liste = Recu.cartes.de("loupgarou");
        String active = Recu.cartes.active();
        boolean carteLg = liste.contains(active);
        boolean libre = !e.lgEnCours() && !e.jeuEnCours();
        deroulant("Carte", carteLg ? active : liste.isEmpty() ? "Aucune" : "À choisir", G, 57, lc, 28, liste,
                liste.indexOf(active), i -> commande("event carte choisir " + liste.get(i)))
                .actif(!liste.isEmpty() && libre);
        petit("−", xt + 6, 71, () -> { debat = Math.max(30, debat - 15); rebuildWidgets(); }).actif(libre);
        petit("+", xt + 72, 71, () -> { debat = Math.min(600, debat + 15); rebuildWidgets(); }).actif(libre);
        champ(G, 160, LG - 53, 16, nomCarte, "Nom de la nouvelle carte", 24, v -> nomCarte = v);
        bouton(Bouton.Genre.SECONDAIRE, "Enregistrer ici", G + LG - 48, 160, 48, 16, b -> {
            String n = nomCarte.trim().replaceAll("\\s+", "_").replaceAll("[^A-Za-z0-9_-]", "");
            if (n.isEmpty()) return;
            commande("event carte ajouter " + n + " loupgarou");
            nomCarte = "";
        }).taille(11).actif(e.dedans());
        bouton(Bouton.Genre.PRINCIPAL, "Lancer la partie", G, 217, LG - 55, 23, b -> commande("lg lancer " + debat))
                .actif(libre && carteLg && e.participants().size() >= 4);
        bouton(Bouton.Genre.SECONDAIRE, "Arrêter", G + LG - 50, 217, 50, 23, b -> commande("lg stop")).actif(e.lgEnCours());
    }

    // ---------- Dessin ----------

    @Override
    public void tick() {
        super.tick();
        // Nouvel état reçu : on redessine (sauf pendant la saisie d'un événement)
        if (Recu.version != versionVue && onglet != Onglet.NOUVEAU) rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // Fond (sous les boutons) : le jeu est assombri derrière, comme le fond de la maquette
        Kit.fond(g, width, height, theme);
        Kit.panneau(g, x0, y0, L, H, theme);
        Kit.separateur(g, x0, y0 + 33, L);
        int od = debutOnglets();
        Kit.plein(g, x0 + od - 2, y0 + 7, L - G - od + 2, 19, 0x4D000000);
        var e = etat();
        if (e != null) fondOnglet(g, e);
        for (ChampNombre n : nombres) n.placer();
        super.extractRenderState(g, mouseX, mouseY, delta);
        // unité (« s », « min ») juste après le nombre tapé
        for (ChampNombre n : nombres) {
            if (n.suffixe.isEmpty() || n.isFocused()) continue;
            String v = n.getValue().isEmpty() ? " " : n.getValue();
            int xs = n.getX() + Kit.largeur(v, n.px, true);
            g.text(font, Kit.texte(n.suffixe, n.px, true), xs, n.getY(), n.modifiable ? theme.texte() : theme.doux(), false);
        }
        // Textes (par-dessus)
        enTete(g, e);
        if (e == null) {
            Kit.ecrire(g, "Chargement…", 12, false, x0 + G, y0 + HAUT, theme.doux());
            return;
        }
        switch (onglet) {
            case ACCUEIL -> textesAccueil(g, e);
            case PROGRAMME -> textesProgramme(g);
            case NOUVEAU -> textesNouveau(g);
            case JEUX -> textesJeux(g, e);
        }
        for (int[] c : chevrons) chevron(g, c[0], c[1], theme.doux());
        if (menu != null) dessinerMenu(g, mouseX, mouseY);
    }

    private void enTete(GuiGraphicsExtractor g, Paquets.Etat e) {
        ItemStack icone = new ItemStack(switch (onglet) {
            case ACCUEIL -> Items.BELL;
            case PROGRAMME -> Items.CLOCK;
            case NOUVEAU -> Items.WRITABLE_BOOK;
            case JEUX -> Items.SPYGLASS;
        });
        Kit.icone(g, icone, x0 + G, y0 + 8, theme);
        int n = e == null ? 0 : e.participants().size();
        String joueurs = n + " joueur" + (n > 1 ? "s" : "") + " dans le monde";
        String titreEcran = onglet == Onglet.NOUVEAU ? (modifie > 0 ? "MODIFIER L'ÉVÉNEMENT" : "NOUVEL ÉVÉNEMENT") : "ÉVÉNEMENT";
        String sous = switch (onglet) {
            case ACCUEIL -> (e != null && e.ouvert() ? "Événement ouvert" : "Pas d'événement ouvert") + " · " + joueurs;
            case PROGRAMME -> {
                int p = programme().size();
                yield p == 0 ? "Aucune soirée prévue" : p + " soirée" + (p > 1 ? "s" : "") + " prévue" + (p > 1 ? "s" : "")
                        + " · affichées aussi dans le launcher";
            }
            case NOUVEAU -> "Tout est prêt à l'avance : le serveur ouvre l'événement à l'heure";
            case JEUX -> "Soirée cache-cache · " + joueurs;
        };
        Kit.ecrire(g, titreEcran, 17, true, x0 + 35, y0 + 9, theme.texte());
        Kit.ecrire(g, Kit.couper(sous, 11, false, debutOnglets() - 45), 11, false, x0 + 35, y0 + 20, theme.doux());
    }

    private void fondOnglet(GuiGraphicsExtractor g, Paquets.Etat e) {
        int x = x0, y = y0;
        switch (onglet) {
            case ACCUEIL -> {
                // Carte d'état
                if (e.ouvert()) {
                    Kit.plein(g, x + G, y + HAUT, LG, 30, Theme.alpha(theme.accent(), 26));
                    Kit.contour(g, x + G, y + HAUT, LG, 30, Theme.alpha(theme.accent(), 89));
                } else {
                    Kit.carte(g, x + G, y + HAUT, LG, 30, false, theme);
                }
                if (e.ouvert()) Kit.halo(g, x + G + 8, y + HAUT + 12, 5, 5, Theme.alpha(theme.accent(), 150));
                Kit.rond(g, x + G + 8, y + HAUT + 12, 5, e.ouvert() ? theme.accent() : theme.doux());
                colonneJoueurs(g, e);
                List<Soiree> p = programme();
                if (!p.isEmpty()) Kit.plein(g, x + XD + 7, y + BAS - 37, LD - 14, 30, Theme.alpha(theme.accent(), 26));
            }
            case PROGRAMME -> {
                List<Soiree> liste = programme();
                for (int i = 0; i < Math.min(liste.size(), 3); i++) {
                    int yc = y + 52 + i * 44;
                    Kit.carte(g, x + G, yc, L - 2 * G, 39, i == 0, theme);
                    Kit.plein(g, x + G + 7, yc + 6, 27, 27, i == 0 ? theme.accent() : 0x14FFFFFF);
                }
            }
            case NOUVEAU -> {
                Kit.plein(g, x + G, y + HAUT, 150, BAS - HAUT, 0x40000000);
                // compteurs d'heure
                Kit.carte(g, x + 26, y + 210, 56, 23, false, theme);
                Kit.carte(g, x + 93, y + 210, 56, 23, false, theme);
                Kit.plein(g, x + 170, y + 51, 90, 18, 0x59000000);
                Kit.contour(g, x + 170, y + 51, 90, 18, 0x1AFFFFFF);
                Kit.plein(g, x + 265, y + 51, 134, 18, 0x59000000);
                Kit.contour(g, x + 265, y + 51, 134, 18, 0x1AFFFFFF);
                Kit.carte(g, x + 287, y + 119, 112, 28, false, theme);
                // interrupteur « Ouvrir tout seul »
                long maintenant = System.nanoTime();
                float dt = dernierDessin == 0 ? 1f : Math.min(0.1f, (maintenant - dernierDessin) / 1e9f);
                dernierDessin = maintenant;
                interrupteur += ((autoPrevu ? 1f : 0f) - interrupteur) * Math.min(1f, dt * 12f);
                float t = interrupteur;
                Kit.plein(g, x + 170, y + 153, 229, 25, melange(0x0DFFFFFF, Theme.alpha(theme.accent(), 26), t));
                Kit.plein(g, x + 176, y + 160, 17, 10, melange(0x33FFFFFF, theme.accent(), t));
                Kit.rond(g, x + 177 + Math.round(7 * t), y + 161, 8, melange(0xFF8A8F9C, theme.surAccent(), t));
            }
            case JEUX -> {
                int lc = (LG - 5) / 2;
                Kit.plein(g, x + G, y + 36, 142, 17, 0x4D000000); // choix du jeu
                colonneJoueurs(g, e);
                if (jeuOnglet.equals("loupgarou")) {
                    Kit.carte(g, x + G + lc + 5, y + 57, lc, 28, false, theme);
                    Kit.plein(g, x + G, y + 90, LG, 54, Theme.alpha(ROUGE, 22));
                    Kit.contour(g, x + G, y + 90, LG, 54, Theme.alpha(ROUGE, 80));
                    Kit.plein(g, x + G, y + 160, LG - 53, 16, 0x59000000);
                    Kit.contour(g, x + G, y + 160, LG - 53, 16, 0x1AFFFFFF);
                    Kit.plein(g, x + XD + 7, y + BAS - 45, LD - 14, 38, Theme.alpha(ROUGE, 26));
                } else {
                    Kit.carte(g, x + G + lc + 5, y + 90, lc, 28, false, theme);
                    Kit.carte(g, x + G, y + 123, lc, 28, manchesChoisies > 1, theme);
                    Kit.carte(g, x + G + lc + 5, y + 123, lc, 28, false, theme);
                    Kit.plein(g, x + G, y + 167, LG - 53, 16, 0x59000000);
                    Kit.contour(g, x + G, y + 167, LG - 53, 16, 0x1AFFFFFF);
                    Kit.plein(g, x + XD + 7, y + BAS - 35, LD - 14, 28, Theme.alpha(theme.accent(), 26));
                }
            }
        }
    }

    private void colonneJoueurs(GuiGraphicsExtractor g, Paquets.Etat e) {
        Kit.plein(g, x0 + XD, y0 + HAUT, LD, BAS - HAUT, 0x40000000);
    }

    private void listeJoueurs(GuiGraphicsExtractor g, Paquets.Etat e, String statut) {
        int x = x0 + XD + 7, y = y0 + HAUT + 7;
        Kit.ecrire(g, "JOUEURS", 11, true, x, y, theme.doux());
        String moi = minecraft != null && minecraft.player != null ? minecraft.player.getScoreboardName() : "";
        int i = 0;
        for (String nom : e.participants()) {
            if (i >= 14) break;
            int yl = y + 13 + i * 10;
            Kit.ecrire(g, Kit.couper(nom, 12, true, LD - 50), 12, true, x, yl, theme.texte());
            boolean orga = nom.equals(moi) && e.organisateur();
            Kit.ecrireDroite(g, orga ? "organise" : nom.equals(moi) ? "toi" : statut, 12, false, x + LD - 14, yl,
                    orga ? theme.accent() : theme.doux());
            i++;
        }
        if (e.participants().isEmpty()) Kit.ecrire(g, "Personne pour l'instant", 11, false, x, y + 13, theme.doux());
    }

    private void textesAccueil(GuiGraphicsExtractor g, Paquets.Etat e) {
        int x = x0, y = y0;
        Kit.ecrire(g, e.ouvert() ? "L'événement est ouvert" : "Pas d'événement ouvert", 14, true, x + G + 18, y + HAUT + 7, theme.texte());
        String sous = e.dedans()
                ? "Tu es dans le monde d'événement" + (e.construction() ? " (construction)" : "") + " · tes affaires de survie sont à l'abri"
                : e.ouvert() ? "Rejoins-nous : tes affaires de survie seront mises à l'abri" : "Tu es en survie";
        Kit.ecrire(g, Kit.couper(sous, 11, false, LG - 26), 11, false, x + G + 18, y + HAUT + 17, theme.doux());
        if (e.organisateur()) Kit.section(g, "Organisation", x + G, y + 110, theme);
        else if (e.aide()) Kit.section(g, "Préparation", x + G, y + 110, theme);
        listeJoueurs(g, e, "là");
        List<Soiree> p = programme();
        if (!p.isEmpty()) {
            int px = x + XD + 12, py = y + BAS - 33;
            Kit.ecrire(g, "PROCHAIN", 10, true, px, py, theme.accent());
            Kit.ecrire(g, Kit.couper(p.get(0).titre(), 12, true, LD - 24), 12, true, px, py + 8, theme.texte());
            Kit.ecrire(g, Kit.couper(lisible(p.get(0).date()), 11, false, LD - 24), 11, false, px, py + 17, theme.doux());
        }
    }

    private void textesProgramme(GuiGraphicsExtractor g) {
        int x = x0, y = y0;
        Kit.section(g, "À venir", x + G, y + HAUT, theme);
        List<Soiree> liste = programme();
        if (liste.isEmpty()) {
            Kit.ecrire(g, "Aucune soirée prévue pour le moment.", 12, false, x + G, y + 56, theme.doux());
        }
        for (int i = 0; i < Math.min(liste.size(), 3); i++) {
            Soiree s = liste.get(i);
            int yc = y + 52 + i * 44;
            ZonedDateTime d;
            try { d = ZonedDateTime.parse(s.date()); } catch (Exception ex) { continue; }
            // Tuile calendrier
            int tx = x + G + 7, cx = tx + 13;
            int c1 = i == 0 ? theme.surAccent() : theme.doux(), c2 = i == 0 ? theme.surAccent() : theme.texte();
            Kit.ecrireCentre(g, d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.FRENCH).replace(".", "").toUpperCase(),
                    10, true, cx, yc + 11, c1);
            Kit.ecrireCentre(g, String.valueOf(d.getDayOfMonth()), 20, true, cx, yc + 16, c2);
            Kit.ecrireCentre(g, d.getMonth().getDisplayName(TextStyle.SHORT, Locale.FRENCH).replace(".", "").toUpperCase(),
                    10, true, cx, yc + 26, c1);
            int largeurTexte = L - 2 * G - 49 - (organisateur() ? 52 : 0) - (i == 0 ? 50 : 0);
            Kit.ecrire(g, Kit.couper(s.titre(), 14, true, largeurTexte), 14, true, x + G + 42, yc + 11, theme.texte());
            String sous = String.format(Locale.ROOT, "%02dh%02d", d.getHour(), d.getMinute())
                    + (s.jeu().isEmpty() ? "" : " · " + s.jeu()) + (s.description().isBlank() ? "" : " · " + s.description());
            Kit.ecrire(g, Kit.couper(sous, 11, false, largeurTexte), 11, false, x + G + 42, yc + 21, theme.doux());
            if (i == 0) {
                long j = ChronoUnit.DAYS.between(LocalDate.now(), d.toLocalDate());
                String quand = j <= 0 ? "AUJOURD'HUI" : j == 1 ? "DEMAIN" : "DANS " + j + " JOURS";
                Kit.ecrireDroite(g, quand, 11, true, x + L - G - 7 - (organisateur() ? 98 : 0), yc + 16, theme.accent());
            }
        }
        if (!organisateur()) Kit.ecrireCentre(g, "Les organisateurs programment les soirées.", 12, false, x + L / 2, y + 226, theme.doux());
    }

    private void textesNouveau(GuiGraphicsExtractor g) {
        int x = x0, y = y0;
        String nomMois = mois.getMonth().getDisplayName(TextStyle.FULL, Locale.FRENCH);
        nomMois = Character.toUpperCase(nomMois.charAt(0)) + nomMois.substring(1) + " " + mois.getYear();
        Kit.ecrireCentre(g, nomMois, 14, true, x + 86, y + 54, theme.texte());
        String[] j = {"L", "M", "M", "J", "V", "S", "D"};
        for (int i = 0; i < 7; i++) Kit.ecrireCentre(g, j[i], 10, true, x + 20 + i * 19 + 8, y + 70, theme.doux());
        Kit.section(g, "Heure", x + 18, y + 198, theme);
        Kit.ecrireMilieu(g, ":", 18, true, x + 88 - Kit.largeur(":", 18, true) / 2, y + 216, 11, theme.texte());
        Kit.ecrire(g, "Titre", 11, false, x + 170, y + HAUT, theme.doux());
        Kit.ecrire(g, "Description", 11, false, x + 265, y + HAUT, theme.doux());
        Kit.section(g, "Jeu préparé", x + 170, y + 78, theme);
        boolean jeu = "cachecache".equals(jeuPrevu);
        Kit.ecrire(g, "Temps", 11, false, x + 293, y + 125, theme.doux());
        int c = jeu ? theme.texte() : theme.doux();
        String quand = jour.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH))
                + String.format(Locale.ROOT, " à %02dh%02d", heure, minute);
        Kit.ecrire(g, Kit.couper(autoPrevu ? "Ouvrir tout seul " + quand : "Ouverture à la main (" + quand + ")", 12, true, 199),
                12, true, x + 198, y + 158, theme.texte());
        Kit.ecrire(g, Kit.couper(autoPrevu ? "Rappel aux joueurs 15 min avant · le jeu est prêt dans l'onglet Jeux"
                : "Clique pour que le serveur ouvre l'événement tout seul", 10, false, 199), 10, false, x + 198, y + 168, theme.doux());
    }

    private void textesJeux(GuiGraphicsExtractor g, Paquets.Etat e) {
        int x = x0, y = y0;
        int lc = (LG - 5) / 2, xt = x + G + lc + 5;
        if (jeuOnglet.equals("loupgarou")) {
            textesLoupGarou(g, e);
            return;
        }
        if (e.jeuEnCours()) Kit.ecrire(g, "Partie en cours", 11, true, x + G + 150, y + 41, theme.accent());
        Kit.ecrire(g, "Temps", 11, false, xt + 6, y + 96, theme.doux());
        Kit.ecrire(g, "Manches", 11, false, x + G + 6, y + 129, theme.doux());
        Kit.ecrireCentre(g, manchesChoisies + (manchesChoisies > 1 ? " manches" : " manche"), 12, true, x + G + 48, y + 139, theme.texte());
        Kit.ecrire(g, "Chercheur suivant", 11, false, xt + 6, y + 129, theme.doux());
        Kit.ecrire(g, manchesChoisies > 1 ? "Le 1er trouvé de la manche" : "Une seule manche", 12, true, xt + 6, y + 139,
                manchesChoisies > 1 ? theme.texte() : theme.doux());
        Kit.ecrire(g, "Nouvelle carte", 11, false, x + G, y + 159, theme.doux());
        listeJoueurs(g, e, "prêt");
        String aide = e.participants().size() < 2 ? "Il faut au moins 2 joueurs dans le monde d'événement."
                : blocs ? "Clic droit sur un bloc pour le copier. Accroupis-toi pour te figer."
                : "Un coup de poing sur un caché = trouvé !";
        Kit.paragraphe(g, aide, 11, x + XD + 12, y + BAS - 30, LD - 24, 0xFFE9E0C4);
    }


    private void textesLoupGarou(GuiGraphicsExtractor g, Paquets.Etat e) {
        int x = x0, y = y0;
        int lc = (LG - 5) / 2, xt = x + G + lc + 5;
        if (e.lgEnCours()) Kit.ecrire(g, "Partie en cours", 11, true, x + G + 150, y + 41, ROUGE);
        Kit.ecrire(g, "Débat du jour", 11, false, xt + 6, y + 63, theme.doux());
        String duree = debat >= 60 ? (debat / 60) + " min" + (debat % 60 == 0 ? "" : String.format(Locale.ROOT, " %02d", debat % 60)) : debat + " s";
        Kit.ecrireCentre(g, duree, 12, true, xt + 45, y + 73, theme.texte());
        // Rôles qui seront distribués (même tirage que le serveur)
        int n = e.participants().size();
        int calcul = Math.max(4, n);
        int loups = Math.max(1, calcul / 4);
        List<String[]> roles = new ArrayList<>();
        roles.add(new String[]{"loup", "Loup-Garou", loups > 1 ? "×" + loups : ""});
        roles.add(new String[]{"voyante", "Voyante", ""});
        if (calcul >= 5) roles.add(new String[]{"sorciere", "Sorcière", ""});
        if (calcul >= 6) roles.add(new String[]{"chasseur", "Chasseur", ""});
        int villageois = calcul - loups - 1 - (calcul >= 5 ? 1 : 0) - (calcul >= 6 ? 1 : 0);
        if (villageois > 0) roles.add(new String[]{"villageois", "Villageois", villageois > 1 ? "×" + villageois : ""});
        Kit.ecrire(g, "Rôles distribués", 12, true, x + G + 7, y + 95, theme.texte());
        Kit.ecrireDroite(g, n < 4 ? "exemple pour 4 joueurs" : n + " joueurs · tirés au hasard", 10, false, x + G + LG - 7, y + 96, theme.doux());
        for (int i = 0; i < roles.size(); i++) {
            String[] r = roles.get(i);
            int cx = x + G + 22 + i * 40;
            g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,
                    net.minecraft.resources.Identifier.fromNamespaceAndPath(fr.maxence.evenements.Evenements.MODID, "textures/gui/lg/role_" + r[0] + ".png"),
                    cx - 10, y + 105, 0f, 0f, 20, 27, 220, 300, 220, 300);
            Kit.contour(g, cx - 10, y + 105, 20, 27, 0x40FFFFFF);
            if (!r[2].isEmpty()) {
                int lb = Kit.largeur(r[2], 9, true) + 6;
                Kit.plein(g, cx + 12 - lb, y + 102, lb, 9, ROUGE);
                Kit.ecrireCentre(g, r[2], 9, true, cx + 12 - lb / 2, y + 103, 0xFFFFFFFF);
            }
            Kit.ecrireCentre(g, r[1], 9, true, cx, y + 135, 0xFFD7D8DA);
        }
        Kit.ecrire(g, "Nouvelle carte de Loup-Garou", 11, false, x + G, y + 152, theme.doux());
        // Joueurs, avec leur tête
        int jx = x + XD + 7, jy = y + HAUT + 7;
        Kit.ecrire(g, "JOUEURS · EN CERCLE", 11, true, jx, jy, theme.doux());
        String moi = minecraft != null && minecraft.player != null ? minecraft.player.getScoreboardName() : "";
        int i = 0;
        for (String nom : e.participants()) {
            if (i >= 12) break;
            int yl = jy + 13 + i * 11;
            var connexion = minecraft == null ? null : minecraft.getConnection();
            var info = connexion == null ? null : connexion.getPlayerInfo(nom);
            if (info != null) net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(g, info.getSkin(), jx, yl - 1, 8, 0xFFFFFFFF);
            else Kit.plein(g, jx, yl - 1, 8, 8, 0xFF3A4656);
            Kit.ecrire(g, Kit.couper(nom, 12, true, LD - 60), 12, true, jx + 11, yl, theme.texte());
            boolean orga = nom.equals(moi) && e.organisateur();
            Kit.ecrireDroite(g, orga ? "organise" : nom.equals(moi) ? "toi" : "prêt", 12, false, jx + LD - 14, yl, orga ? ROUGE : theme.doux());
            i++;
        }
        if (e.participants().isEmpty()) Kit.ecrire(g, "Personne pour l'instant", 11, false, jx, jy + 13, theme.doux());
        boolean carteLg = Recu.cartes.de("loupgarou").contains(Recu.cartes.active());
        String aide = e.lgEnCours() ? "Partie en cours. F7 ouvre l'écran du jeu."
                : n < 4 ? "Il faut au moins 4 joueurs dans le monde d'événement."
                : !carteLg ? "Choisis une carte de Loup-Garou pour lancer."
                : "Au lancement, chacun est assis en cercle autour du point de départ. Le débat se fait en vocal sur Discord.";
        Kit.paragraphe(g, aide, 11, x + XD + 12, y + BAS - 40, LD - 24, 0xFFF1D6D6);
    }

    private static int melange(int a, int b, float t) {
        int r = 0;
        for (int dec = 0; dec <= 24; dec += 8) {
            int ca = (a >>> dec) & 0xFF, cb = (b >>> dec) & 0xFF;
            r |= (Math.round(ca + (cb - ca) * t) & 0xFF) << dec;
        }
        return r;
    }

    private static String nomDuJeu(String id) {
        return switch (id) {
            case "cachecache" -> "Cache-cache";
            case "loupgarou" -> "Loup-Garou";
            default -> id;
        };
    }

    private static String lisible(String iso) {
        try {
            return ZonedDateTime.parse(iso).format(LISIBLE);
        } catch (Exception e) {
            return iso;
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
