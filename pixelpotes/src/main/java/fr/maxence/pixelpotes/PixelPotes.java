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
 * Pixel Potes (côté joueur) : statut Discord pendant la partie ; quand on quitte le serveur (bouton « Se déconnecter »), le jeu se ferme
 * au lieu de revenir aux menus. Après une déconnexion forcée (serveur coupé, expulsion), l'écran d'erreur
 * reste affiché pour qu'on puisse le lire.
 */
@Mod(value = PixelPotes.MODID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = PixelPotes.MODID, value = Dist.CLIENT)
public class PixelPotes {
    public static final String MODID = "pixelpotes";

    private static boolean enPartie = false;
    private static boolean iconeFaite = false;

    /** Réglé par le launcher (config/pixelpotes.properties) : faux quand la connexion automatique est désactivée. */
    private static boolean fermerEnPartant = true;

    public PixelPotes() {
        Discord.demarrer();
        try (var in = java.nio.file.Files.newBufferedReader(
                net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("pixelpotes.properties"))) {
            java.util.Properties p = new java.util.Properties();
            p.load(in);
            fermerEnPartant = !"false".equalsIgnoreCase(p.getProperty("fermer_en_quittant_le_serveur", "true").trim());
        } catch (Exception ignored) {
            // pas de fichier : comportement par défaut (le jeu se ferme en quittant le serveur)
        }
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

    @SubscribeEvent
    static void onConnexion(ClientPlayerNetworkEvent.LoggingIn event) {
        enPartie = true;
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
        if (mc.player == null || mc.player.tickCount % 100 != 0) return;
        var connexion = mc.getConnection();
        if (connexion != null) Discord.joueurs = connexion.getOnlinePlayers().size();
    }

    @SubscribeEvent
    static void onEcran(ScreenEvent.Opening event) {
        if (enPartie && fermerEnPartant
                && (event.getNewScreen() instanceof TitleScreen || event.getNewScreen() instanceof JoinMultiplayerScreen)) {
            enPartie = false;
            Minecraft.getInstance().stop();
            return;
        }
        // Écran titre de Minecraft remplacé par celui de Pixel Potes (maquette VaTitreC)
        if (event.getNewScreen() instanceof TitleScreen) event.setNewScreen(new EcranTitre());
    }
}
