package fr.maxence.pixelpotes;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * Pixel Potes (côté joueur) : statut Discord pendant la partie, écran titre Pixel Potes. En quittant le serveur,
 * on revient à l'écran titre (le jeu ne se ferme plus : chacun profite des menus et de l'interface).
 */
@Mod(value = PixelPotes.MODID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = PixelPotes.MODID, value = Dist.CLIENT)
public class PixelPotes {
    public static final String MODID = "pixelpotes";

    private static boolean iconeFaite = false;

    /**
     * Le guide s'ouvre tout seul à la connexion au serveur, pour tous les joueurs (anciens et nouveaux), jusqu'à ce qu'il
     * soit lu en entier (« Terminer »). Changer VERSION_GUIDE le refait voir à tout le monde.
     */
    private static final String VERSION_GUIDE = "1";
    private static final java.nio.file.Path GUIDE_VU = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("pixelpotes-guide-vu.txt");
    private static boolean guideAOuvrir = false;


    public PixelPotes() {
        Discord.demarrer();
    }

    /**
     * Pack intégré « interface », toujours actif et placé au-dessus des mods : il habille les écrans d'autres mods
     * dont les images sont dans l'espace « minecraft » (TrashSlot), où l'ordre des mods ne garantit pas qui gagne.
     */
    @SubscribeEvent
    static void onPacks(net.neoforged.neoforge.event.AddPackFindersEvent event) {
        if (event.getPackType() != net.minecraft.server.packs.PackType.CLIENT_RESOURCES) return;
        event.addPackFinders(net.minecraft.resources.Identifier.fromNamespaceAndPath(MODID, "resourcepacks/interface"),
                net.minecraft.server.packs.PackType.CLIENT_RESOURCES, net.minecraft.network.chat.Component.literal("Pixel Potes : interface"),
                net.minecraft.server.packs.repository.PackSource.create(net.minecraft.server.packs.repository.PackSource.NO_DECORATION, true),
                true, net.minecraft.server.packs.repository.Pack.Position.TOP);
    }

    private static boolean guideLu() {
        try {
            return java.nio.file.Files.readString(GUIDE_VU).strip().equals("guide=" + VERSION_GUIDE);
        } catch (java.io.IOException e) {
            return false;
        }
    }

    /** Appelé quand le joueur a fini le guide obligatoire : il ne s'ouvrira plus tout seul. */
    static void guideTermine() {
        try {
            java.nio.file.Files.writeString(GUIDE_VU, "guide=" + VERSION_GUIDE + "\n");
        } catch (java.io.IOException ignored) {
            // tant pis : il se rouvrira à la prochaine connexion
        }
    }

    @SubscribeEvent
    static void onConnexion(ClientPlayerNetworkEvent.LoggingIn event) {
        guideAOuvrir = !guideLu();
        Discord.enPartie = true;
        Discord.debutPartie = System.currentTimeMillis() / 1000;
    }

    @SubscribeEvent
    static void onDeconnexion(ClientPlayerNetworkEvent.LoggingOut event) {
        Discord.enPartie = false;
        Discord.debutPartie = 0;
    }

    /** Nombre de joueurs connectés, pour le statut Discord (toutes les 5 s). */
    @SubscribeEvent
    static void onTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        if (!iconeFaite) {
            iconeFaite = true;
            Icone.appliquer();
        }
        Minecraft mc = Minecraft.getInstance();
        if (guideAOuvrir && mc.player != null && mc.gui.screen() == null && mc.player.tickCount > 40) {
            guideAOuvrir = false;
            mc.gui.setScreen(new GuideScreen(null, true));
        }
        if (mc.player == null || mc.player.tickCount % 100 != 0) return;
        var connexion = mc.getConnection();
        if (connexion != null) Discord.joueurs = connexion.getOnlinePlayers().size();
    }

    @SubscribeEvent
    static void onEcran(ScreenEvent.Opening event) {
        // Écran titre de Minecraft remplacé par celui de Pixel Potes (maquette VaTitreB)
        if (event.getNewScreen() instanceof TitleScreen) event.setNewScreen(new EcranTitre());
    }

    /** Bouton « Guide » sur le bord gauche de l'inventaire, sous Chantier, Journal et Événement. */
    @SubscribeEvent
    static void onInventaire(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen ecran)) return;
        event.addListener(new fr.maxence.pixelpotes.ui.Bouton(4, ecran.height / 2 + 62, 70, 20, "Guide", fr.maxence.pixelpotes.ui.Bouton.Genre.LATERAL,
                fr.maxence.pixelpotes.ui.Theme.DEFAUT, () -> Minecraft.getInstance().gui.setScreen(new GuideScreen(ecran))));
    }
}
