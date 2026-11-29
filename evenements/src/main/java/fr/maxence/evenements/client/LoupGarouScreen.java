package fr.maxence.evenements.client;

import fr.maxence.evenements.Evenements;
import fr.maxence.evenements.Paquets;
import fr.maxence.evenements.Recu;
import fr.maxence.pixelpotes.ui.Bouton;
import fr.maxence.pixelpotes.ui.Kit;
import fr.maxence.pixelpotes.ui.Theme;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Écran du Loup-Garou (maquettes LgRole, LgNuit, LgVoyante, LgVote, LgFin) : voile sombre transparent sur le jeu,
 * bandeau du maître du jeu en haut, minuteur, et selon la phase la carte de rôle, le choix d'un joueur ou le résultat.
 */
public class LoupGarouScreen extends Screen {
    static final int ROUGE = 0xFFE84D4D;
    private static final Theme THEME = new Theme(ROUGE, 0xFF2A0606, 0xD8161922, 0x10FFFFFF, 0x22FFFFFF, 0xFFFFFFFF, 0xFF8FA6BF,
            0x00000000, null);
    private static final Map<String, String[]> ROLES = Map.of(
            "LOUP", new String[]{"loup", "LOUP-GAROU", "CAMP DES LOUPS", "Chaque nuit, dévore un villageois avec ta meute. Le jour, fais-toi passer pour un innocent."},
            "VILLAGEOIS", new String[]{"villageois", "VILLAGEOIS", "CAMP DU VILLAGE", "Pas de pouvoir, mais ta voix compte : démasque les loups au vote du jour."},
            "VOYANTE", new String[]{"voyante", "VOYANTE", "CAMP DU VILLAGE", "Chaque nuit, découvre le vrai rôle d'un joueur. Guide le village sans te faire repérer."},
            "SORCIERE", new String[]{"sorciere", "SORCIÈRE", "CAMP DU VILLAGE", "Une potion de vie pour sauver la victime des loups, une potion de mort pour éliminer quelqu'un."},
            "CHASSEUR", new String[]{"chasseur", "CHASSEUR", "CAMP DU VILLAGE", "Si tu meurs, tu emportes un joueur de ton choix avec toi."});
    private static final Map<String, Integer> COULEURS = Map.of("LOUP", ROUGE, "VILLAGEOIS", 0xFF7AB0E8, "VOYANTE", 0xFFB18CFF,
            "SORCIERE", 0xFF5BD16B, "CHASSEUR", 0xFFF5C542);

    private record Joueur(String nom, boolean vivant, String role, int votes) {}

    private record Zone(int x, int y, int l, int h, String nom) {}

    private final List<Zone> zones = new ArrayList<>();
    private int versionVue = -1;
    private boolean modePoison = false;

    public LoupGarouScreen() {
        super(Component.literal("Loup-Garou"));
    }

    private static Paquets.Lg etat() { return Recu.lg; }

    private static List<Joueur> joueurs() {
        List<Joueur> l = new ArrayList<>();
        Paquets.Lg e = etat();
        if (e == null) return l;
        for (String s : e.joueurs()) {
            String[] p = s.split("\\|", -1);
            if (p.length >= 4) l.add(new Joueur(p[0], p[1].equals("1"), p[2], Integer.parseInt(p[3])));
        }
        return l;
    }

    private String moi() {
        return minecraft.player == null ? "" : minecraft.player.getScoreboardName();
    }

    @Override
    protected void init() {
        Paquets.Lg e = etat();
        if (e == null) return;
        versionVue = Recu.version;
        int cx = width / 2, bas = height - 40;
        switch (e.phase()) {
            case "SORCIERE" -> {
                if (!e.aMoi()) break;
                String[] i = e.info().split("\\|", -1);
                boolean vie = i.length > 1 && i[1].equals("1"), mort = i.length > 2 && i[2].equals("1"), sauvee = i.length > 3 && i[3].equals("1");
                String victime = i.length > 0 ? i[0] : "";
                int x = cx - 165;
                if (vie && !victime.isEmpty() && !sauvee) {
                    addRenderableWidget(new Bouton(x, bas, 110, 24, "Sauver " + victime, Bouton.Genre.PRINCIPAL,
                            new Theme(0xFF5BD16B, 0xFF0B1A0E, 0, 0, 0, 0xFFFFFFFF, 0xFF8FA6BF, 0, null), () -> agir("sauver", null))).taille(12);
                }
                if (mort) addRenderableWidget(new Bouton(x + 115, bas, 110, 24, modePoison ? "Choisis ta cible…" : "Empoisonner…", Bouton.Genre.DANGER, THEME,
                        () -> { modePoison = !modePoison; rebuildWidgets(); })).taille(12);
                addRenderableWidget(new Bouton(x + 230, bas, 100, 24, "Terminer", Bouton.Genre.SECONDAIRE, THEME, () -> agir("fini", null))).taille(12);
            }
            case "FIN" -> addRenderableWidget(new Bouton(cx - 60, bas, 120, 24, "Fermer", Bouton.Genre.SECONDAIRE, THEME, this::onClose)).taille(12);
            default -> { }
        }
        addRenderableWidget(new Bouton(width - 24, 6, 16, 16, "Fermer", Bouton.Genre.FERMER, THEME, this::onClose));
    }

    private void agir(String action, String cible) {
        EvenementsClient.envoyer("lg " + action + (cible == null ? "" : " " + cible));
        modePoison = false;
    }

    @Override
    public void tick() {
        if (Recu.version != versionVue) rebuildWidgets();
        Paquets.Lg e = etat();
        if (e == null || e.phase().equals("AUCUNE")) onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent clic, boolean double_) {
        Paquets.Lg e = etat();
        if (e != null && e.aMoi()) {
            for (Zone z : zones) {
                if (clic.x() >= z.x && clic.x() < z.x + z.l && clic.y() >= z.y && clic.y() < z.y + z.h) {
                    String action = switch (e.phase()) {
                        case "LOUPS", "VOTE" -> "vote";
                        case "VOYANTE" -> "sonder";
                        case "CHASSEUR" -> "tirer";
                        case "SORCIERE" -> modePoison ? "tuer" : null;
                        default -> null;
                    };
                    if (action != null) {
                        agir(action, z.nom);
                        minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(clic, double_);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) { }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // Voile sombre transparent : on devine le monde derrière
        g.fill(0, 0, width, height, 0xB8050610);
        Paquets.Lg e = etat();
        zones.clear();
        if (e == null) return;
        bandeau(g, e, width);
        int cx = width / 2;
        List<Joueur> js = joueurs();
        String moi = moi();
        switch (e.phase()) {
            case "ROLES" -> carteEtTexte(g, e.role(), cx, js);
            case "LOUPS" -> {
                if (e.aMoi()) grille(g, js, j -> j.vivant && !j.role.equals("LOUP"), e.monVote(), "Qui dévorer cette nuit ?", mouseX, mouseY, true);
                else dort(g, cx);
            }
            case "VOYANTE" -> {
                if (e.aMoi()) {
                    Joueur sonde = null;
                    for (Joueur j : js) if (!j.nom.equals(moi) && j.vivant && !j.role.isEmpty()) sonde = j;
                    grille(g, js, j -> j.vivant && !j.nom.equals(moi), "", "Découvre le rôle d'un joueur", mouseX, mouseY, false);
                    if (sonde != null) {
                        Kit.ecrireCentre(g, sonde.nom.toUpperCase() + " EST…", 13, true, cx, height - 70, 0xFFB18CFF);
                        Kit.ecrireCentre(g, ROLES.get(sonde.role)[1], 20, true, cx, height - 58, COULEURS.get(sonde.role));
                    }
                } else dort(g, cx);
            }
            case "SORCIERE" -> {
                if (e.aMoi()) {
                    String victime = e.info().split("\\|", -1)[0];
                    Kit.ecrireCentre(g, victime.isEmpty() ? "Les loups n'ont tué personne cette nuit." : "Les loups ont choisi : " + victime,
                            15, true, cx, 92, 0xFFFFFFFF);
                    if (modePoison) grille(g, js, j -> j.vivant && !j.nom.equals(moi), "", "Qui empoisonner ?", mouseX, mouseY, false);
                } else dort(g, cx);
            }
            case "CHASSEUR" -> {
                if (e.aMoi()) grille(g, js, j -> j.vivant, "", "Qui emportes-tu avec toi ?", mouseX, mouseY, false);
            }
            case "VOTE" -> {
                if (e.aMoi()) grille(g, js, j -> j.vivant, e.monVote(), "Qui est le loup-garou ?", mouseX, mouseY, true);
                else Kit.ecrireCentre(g, "Tu es mort : regarde le village voter…", 15, true, cx, height / 2, 0xFF8FA6BF);
            }
            case "FIN" -> fin(g, js);
            default -> { }
        }
        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    /** Bandeau du maître du jeu (aussi utilisé par le HUD) et minuteur. */
    static void bandeau(GuiGraphicsExtractor g, Paquets.Lg e, int largeur) {
        int cx = largeur / 2;
        Kit.ecrireCentre(g, "LE MAÎTRE DU JEU", 11, true, cx, 14, ROUGE);
        String t = e.titre();
        int px = Kit.largeur(t, 30, true) > largeur - 40 ? 20 : 30;
        Kit.ecrireCentre(g, t, px, true, cx + 1, 27, 0x99000000);
        Kit.ecrireCentre(g, t, px, true, cx, 26, 0xFFFFFFFF);
        Kit.ecrireCentre(g, e.sousTitre(), 13, false, cx, 26 + Kit.hauteur(px) + 5, 0xFFC9D6E3);
        if (e.secondes() > 0) {
            String m = (e.secondes() / 60) + ":" + String.format("%02d", e.secondes() % 60);
            int l = Kit.largeur(m, 14, true) + 16;
            Kit.plein(g, largeur - 34 - l, 6, l, 16, 0xC00A0C18);
            Kit.contour(g, largeur - 34 - l, 6, l, 16, ROUGE);
            Kit.ecrireMilieu(g, m, 14, true, largeur - 34 - l + 8, 6, 16, 0xFFFFFFFF);
        }
    }

    private void dort(GuiGraphicsExtractor g, int cx) {
        Kit.ecrireCentre(g, "Tu dors… garde les yeux fermés.", 15, true, cx, height / 2, 0xFF8FA6BF);
    }

    private void carte(GuiGraphicsExtractor g, String role, int x, int y, int l) {
        String[] r = ROLES.get(role);
        if (r == null) return;
        int h = l * 300 / 220;
        int c = COULEURS.get(role);
        Kit.halo(g, x, y, l, h, Theme.alpha(c, 110));
        g.blit(RenderPipelines.GUI_TEXTURED, Identifier.fromNamespaceAndPath(Evenements.MODID, "textures/gui/lg/role_" + r[0] + ".png"),
                x, y, 0f, 0f, l, h, 220, 300, 220, 300);
        Kit.contour(g, x, y, l, h, c);
    }

    private void carteEtTexte(GuiGraphicsExtractor g, String role, int cx, List<Joueur> js) {
        String[] r = ROLES.get(role);
        if (r == null) return;
        int c = COULEURS.get(role);
        int y = 90, lc = 90;
        carte(g, role, cx - 160, y, lc);
        Kit.ecrireCentre(g, r[1], 17, true, cx - 160 + lc / 2, y + lc * 300 / 220 + 6, 0xFFFFFFFF);
        Kit.ecrireCentre(g, r[2], 10, true, cx - 160 + lc / 2, y + lc * 300 / 220 + 17, c);
        int x = cx - 50, l = 210;
        Kit.plein(g, x, y, l, 120, 0xC80A0C18);
        Kit.contour(g, x, y, l, 120, 0x22FFFFFF);
        Kit.ecrire(g, "TON RÔLE SECRET", 10, true, x + 10, y + 10, c);
        Kit.paragraphe(g, r[3], 13, x + 10, y + 22, l - 20, 0xFFE6E8EC);
        if (role.equals("LOUP")) {
            Kit.ecrire(g, "TA MEUTE", 10, true, x + 10, y + 78, 0xFF8FA6BF);
            int xx = x + 10;
            for (Joueur j : js) {
                if (!j.role.equals("LOUP") || j.nom.equals(moi())) continue;
                tete(g, j.nom, xx, y + 90, 14, true);
                Kit.ecrire(g, j.nom, 12, true, xx + 18, y + 93, 0xFFFFFFFF);
                xx += 22 + Kit.largeur(j.nom, 12, true) + 8;
            }
        }
        Kit.ecrireCentre(g, "Ne montre pas ton écran · tout se dit en vocal sur Discord", 11, false, cx, height - 22, 0xFF8FA6BF);
    }

    private void grille(GuiGraphicsExtractor g, List<Joueur> js, java.util.function.Predicate<Joueur> filtre, String monVote, String question,
                        int mx, int my, boolean votes) {
        List<Joueur> liste = new ArrayList<>();
        for (Joueur j : js) if (filtre.test(j)) liste.add(j);
        int l = 54, h = 70, ecart = 8, n = liste.size();
        int parLigne = Math.max(1, Math.min(n, (width - 60) / (l + ecart)));
        int lignes = (n + parLigne - 1) / parLigne;
        int y0 = Math.max(96, height / 2 - (lignes * (h + ecart)) / 2);
        Kit.ecrireCentre(g, question, 15, true, width / 2, y0 - 16, 0xFFFFFFFF);
        for (int i = 0; i < n; i++) {
            Joueur j = liste.get(i);
            int ligne = i / parLigne, col = i % parLigne;
            int dansLigne = Math.min(parLigne, n - ligne * parLigne);
            int x = width / 2 - (dansLigne * (l + ecart) - ecart) / 2 + col * (l + ecart);
            int y = y0 + ligne * (h + ecart);
            boolean choisi = j.nom.equals(monVote), sur = mx >= x && mx < x + l && my >= y && my < y + h;
            Kit.plein(g, x, y, l, h, choisi ? Theme.alpha(ROUGE, 50) : sur ? 0x26FFFFFF : 0xC00A0C18);
            Kit.contour(g, x, y, l, h, choisi ? ROUGE : 0x22FFFFFF);
            tete(g, j.nom, x + 11, y + 8, 32, j.vivant);
            Kit.ecrireCentre(g, Kit.couper(j.nom, 11, true, l - 6), 11, true, x + l / 2, y + 46, 0xFFFFFFFF);
            if (votes && j.votes > 0) Kit.ecrireCentre(g, j.votes + (j.votes > 1 ? " votes" : " vote"), 10, true, x + l / 2, y + 57, ROUGE);
            zones.add(new Zone(x, y, l, h, j.nom));
        }
    }

    private void fin(GuiGraphicsExtractor g, List<Joueur> js) {
        int l = 52, ecart = 10, n = js.size();
        int parLigne = Math.max(1, Math.min(n, (width - 40) / (l + ecart)));
        for (int i = 0; i < n; i++) {
            Joueur j = js.get(i);
            int ligne = i / parLigne, col = i % parLigne, dansLigne = Math.min(parLigne, n - ligne * parLigne);
            int x = width / 2 - (dansLigne * (l + ecart) - ecart) / 2 + col * (l + ecart);
            int y = 92 + ligne * 112;
            if (!j.role.isEmpty()) carte(g, j.role, x, y, l);
            tete(g, j.nom, x, y + 74, 10, j.vivant);
            Kit.ecrire(g, Kit.couper(j.nom, 10, true, l - 12), 10, true, x + 12, y + 75, 0xFFFFFFFF);
            if (!j.role.isEmpty()) Kit.ecrireCentre(g, ROLES.get(j.role)[1], 9, true, x + l / 2, y + 87, COULEURS.get(j.role));
        }
    }

    /** Tête du skin d'un joueur connecté (grise si mort). */
    private void tete(GuiGraphicsExtractor g, String nom, int x, int y, int taille, boolean vivant) {
        var connexion = minecraft.getConnection();
        PlayerInfo info = connexion == null ? null : connexion.getPlayerInfo(nom);
        if (info != null) PlayerFaceExtractor.extractRenderState(g, info.getSkin(), x, y, taille, vivant ? 0xFFFFFFFF : 0xFF555555);
        else Kit.plein(g, x, y, taille, taille, 0xFF3A4656);
    }
}
