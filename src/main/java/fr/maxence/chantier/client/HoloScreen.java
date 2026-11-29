package fr.maxence.chantier.client;

import fr.maxence.chantier.ActionPayload;
import fr.maxence.pixelpotes.ui.Bouton;
import fr.maxence.pixelpotes.ui.Kit;
import fr.maxence.pixelpotes.ui.Theme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * « Sur le terrain » (maquette ChTerrain) : panneau sombre à gauche pour régler l'hologramme,
 * le monde reste visible et net à droite, et on peut marcher pendant que le panneau est ouvert.
 * « Poser le plan d'un coup » n'existe que dans le monde d'événement (ou en créatif).
 */
public class HoloScreen extends Screen {
    private static final int X = 12, Y = 12, L = 150, P = 8, LI = L - 2 * P;
    private static final int VERT = 0xFF5BD16B;

    private final Screen parent;
    private Theme theme = Theme.DEFAUT;
    private int hauteur;
    private String message = "";

    public HoloScreen(Screen parent) {
        super(Component.literal("Sur le terrain"));
        this.parent = parent;
    }

    private Bouton bouton(String texte, int x, int y, int l, boolean choisi, Runnable action) {
        return addRenderableWidget(new Bouton(X + x, Y + y, l, 16, texte, Bouton.Genre.CARTE, theme, () -> {
            action.run();
            rebuildWidgets();
        })).choisi(choisi).centrer(true).taille(11);
    }

    /** Trois boutons sur une ligne. */
    private void ligne3(int y, String a, Runnable ra, String b, Runnable rb, boolean bChoisi, String c, Runnable rc) {
        int l = (LI - 6) / 3;
        bouton(a, P, y, l, false, ra);
        bouton(b, P + l + 3, y, LI - 2 * l - 6, bChoisi, rb);
        bouton(c, P + LI - l, y, l, false, rc);
    }

    private static boolean posePossible() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return false;
        return mc.level.dimension().identifier().getNamespace().equals("evenements") || mc.player.isCreative();
    }

    @Override
    protected void init() {
        theme = Theme.charger(fr.maxence.chantier.Chantier.MODID, "chantier");
        hauteur = Math.min(266, height - 2 * Y);
        addRenderableWidget(Bouton.fermer(X, Y, L, theme, this::onClose));
        int bas = hauteur - P - 17;
        int dl = (LI - 4) / 2;
        if (Hologramme.plan == null) {
            addRenderableWidget(new Bouton(X + P, Y + 46, LI, 20, "Choisir un schéma", Bouton.Genre.PRINCIPAL, theme,
                    () -> minecraft.gui.setScreen(new ChantierScreen(ChantierScreen.Onglet.SCHEMAS)))).taille(13);
            addRenderableWidget(new Bouton(X + P, Y + bas, LI, 17, "Fermer", Bouton.Genre.SECONDAIRE, theme, this::onClose)).taille(11);
            return;
        }
        int l3 = (LI - 6) / 3;
        bouton("En visant", P, 41, l3, Hologramme.suivre, () -> {
            Hologramme.commencerSuivi();
            minecraft.gui.setScreen(null);
        });
        bouton("Libre", P + l3 + 3, 41, LI - 2 * l3 - 6, Hologramme.edition, () -> {
            Hologramme.edition = true;
            minecraft.gui.setScreen(null);
        });
        bouton("Tourner", P + LI - l3, 41, l3, false, Hologramme::tourner);
        ligne3(60, "Avancer", () -> Hologramme.deplacer(1, 0, 0), "Reculer", () -> Hologramme.deplacer(-1, 0, 0), false,
                "Monter", () -> Hologramme.deplacer(0, 0, 1));
        ligne3(79, "Gauche", () -> Hologramme.deplacer(0, -1, 0), "Droite", () -> Hologramme.deplacer(0, 1, 0), false,
                "Baisser", () -> Hologramme.deplacer(0, 0, -1));
        String couche = Hologramme.couche < 0 ? "Toutes" : "Couche " + (Hologramme.couche + 1);
        ligne3(105, "−", () -> Hologramme.changerCouche(-1), couche, Hologramme::toutesLesCouches, Hologramme.couche >= 0,
                "+", () -> Hologramme.changerCouche(1));
        bouton(Hologramme.modeBlocs ? "Rendu : blocs" : "Rendu : cubes", P, 131, dl, false,
                () -> Hologramme.modeBlocs = !Hologramme.modeBlocs);
        bouton(Hologramme.parDessus ? "À travers : oui" : "À travers : non", P + LI - dl, 131, dl, Hologramme.parDessus,
                () -> Hologramme.parDessus = !Hologramme.parDessus);
        bouton(Hologramme.partage ? "Partagé" : "Partager", P, 150, dl, Hologramme.partage,
                () -> { if (!Hologramme.partage) message = Hologramme.partagerAvecGroupe(); }).actif(!Hologramme.partage);
        bouton(Hologramme.visible ? "Masquer" : "Afficher", P + LI - dl, 150, dl, false, Hologramme::basculerVisible);
        if (posePossible()) {
            addRenderableWidget(new Bouton(X + P, Y + bas - 6 - 28, LI, 20, "Poser le plan d'un coup", Bouton.Genre.PRINCIPAL, theme, () -> {
                if (!Hologramme.partage) Hologramme.partagerAvecGroupe(); // le serveur a besoin du plan
                ClientPacketDistributor.sendToServer(new ActionPayload("holo_poser", ""));
                message = "Pose du plan…";
            })).taille(13);
        }
        addRenderableWidget(new Bouton(X + P, Y + bas, dl, 17, Hologramme.partage ? "Retirer (groupe)" : "Retirer",
                Bouton.Genre.SECONDAIRE, theme, () -> { Hologramme.retirer(); rebuildWidgets(); })).taille(11);
        addRenderableWidget(new Bouton(X + P + LI - dl, Y + bas, dl, 17, "Fermer", Bouton.Genre.SECONDAIRE, theme, this::onClose)).taille(11);
    }

    /**
     * On peut marcher pendant que le panneau est ouvert : avancer, reculer, côtés, sauter, s'accroupir, courir.
     * (Les menus coupent normalement ces touches ; on les relit nous-mêmes à chaque tick.)
     */
    @Override
    public void tick() {
        super.tick();
        var o = minecraft.options;
        for (net.minecraft.client.KeyMapping m : new net.minecraft.client.KeyMapping[]{
                o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint}) {
            com.mojang.blaze3d.platform.InputConstants.Key k = m.getKey();
            if (k.getValue() < 32) continue; // boutons de souris : on ne touche pas
            m.setDown(com.mojang.blaze3d.platform.InputConstants.isKeyDown(k.getValue()));
        }
        var c = fr.maxence.chantier.ConfigRecue.get();
        if (c != null && c != dernier) {
            dernier = c;
            if (!c.message().isEmpty()) message = c.message();
        }
    }

    private fr.maxence.chantier.ConfigPayload dernier = fr.maxence.chantier.ConfigRecue.get();

    @Override
    public void removed() {
        super.removed();
        var o = minecraft.options;
        for (net.minecraft.client.KeyMapping m : new net.minecraft.client.KeyMapping[]{
                o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint}) m.setDown(false);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    /** Rien derrière le panneau : le monde reste net. */
    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        Kit.panneau(g, X, Y, L, hauteur, theme);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        int x = X + P, y = Y;
        Kit.plein(g, x, y + P, 15, 15, theme.accent());
        Kit.objet(g, new ItemStack(Items.STONE_BRICKS), x + 2, y + P + 2, 11);
        Kit.ecrire(g, "SUR LE TERRAIN", 14, true, x + 20, y + 9, theme.texte());
        var plan = Hologramme.plan;
        if (plan == null) {
            Kit.ecrire(g, "Aucun hologramme affiché", 10, false, x + 20, y + 18, theme.doux());
            Kit.paragraphe(g, "Choisis un schéma : il apparaît devant toi et suit ton regard jusqu'à ce que tu cliques.",
                    11, x, y + 30, LI, 0xFFC9D6E3);
            if (!message.isEmpty()) Kit.ecrire(g, Kit.couper(message, 11, true, LI), 11, true, x, y + 72, theme.accent());
            astuce(g);
            return;
        }
        String dims = Hologramme.largeur() + " × " + Hologramme.profondeur() + " × " + plan.sy + (plan.tronque ? " (tronqué)" : "");
        Kit.ecrire(g, Kit.couper(Hologramme.nom + " · " + dims, 10, false, LI - 46), 10, false, x + 20, y + 18, theme.doux());
        int total = Hologramme.blocsTotal(), poses = Hologramme.blocsPoses();
        int pc = total == 0 ? 0 : poses * 100 / total;
        Kit.ecrireDroite(g, pc + " %", 18, true, x + LI, y + 10, theme.accent());
        Kit.barre(g, x, y + 28, LI, 3, pc / 100f, theme);
        Kit.ecrire(g, "PLACER", 10, true, x, y + 35, theme.doux());
        Kit.ecrire(g, "COUCHES", 10, true, x, y + 99, theme.doux());
        Kit.ecrire(g, "AFFICHAGE", 10, true, x, y + 125, theme.doux());
        // Légende
        int ly = y + 172;
        contour(g, x, ly, 5, 5, 0xE6C8E6FF);
        Kit.ecrire(g, "à poser", 10, true, x + 8, ly + 1, 0xFFDFE7F0);
        int x2 = x + 8 + Kit.largeur("à poser", 10, true) + 8;
        contour(g, x2, ly, 5, 5, 0xFFFF6B6B);
        contour(g, x2 + 1, ly + 1, 3, 3, 0xFFFF6B6B);
        Kit.ecrire(g, "à changer", 10, true, x2 + 8, ly + 1, 0xFFDFE7F0);
        int x3 = x2 + 8 + Kit.largeur("à changer", 10, true) + 8;
        Kit.ecrire(g, Kit.couper("bien posé : rien", 10, false, x + LI - x3), 10, false, x3, ly + 1, theme.doux());
        if (!message.isEmpty()) Kit.paragraphe(g, message, 11, x, y + 184, LI, theme.accent());
        if (posePossible()) {
            int bas = hauteur - P - 17;
            Kit.ecrireCentre(g, "Seulement dans le monde d'événement (créatif)", 10, false, x + LI / 2, y + bas - 6 - 5, theme.doux());
        }
        if (total > 0 && poses == total) Kit.ecrire(g, "Construction terminée !", 11, true, x, y + 184, VERT);
        astuce(g);
    }

    private void astuce(GuiGraphicsExtractor g) {
        String t = "Tu peux marcher pendant que le panneau est ouvert";
        int l = Kit.largeur(t, 10, true) + 11;
        Kit.plein(g, width - 10 - l, height - 9 - 14, l, 14, 0xBF0A1626);
        Kit.ecrire(g, t, 10, true, width - 10 - l + 6, height - 9 - 14 + 5, 0xFFDFE7F0);
    }

    private static void contour(GuiGraphicsExtractor g, int x, int y, int l, int h, int c) {
        g.fill(x, y, x + l, y + 1, c);
        g.fill(x, y + h - 1, x + l, y + h, c);
        g.fill(x, y, x + 1, y + h, c);
        g.fill(x + l - 1, y, x + l, y + h, c);
    }
}
