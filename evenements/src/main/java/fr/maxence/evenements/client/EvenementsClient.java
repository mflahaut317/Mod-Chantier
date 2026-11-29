package fr.maxence.evenements.client;

import com.mojang.blaze3d.platform.InputConstants;
import fr.maxence.evenements.Evenements;
import fr.maxence.evenements.Paquets;
import fr.maxence.evenements.Recu;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** Côté joueur : touche F7, bouton « Événement » dans l'inventaire, commande /event. */
@Mod(value = Evenements.MODID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = Evenements.MODID, value = Dist.CLIENT)
public class EvenementsClient {
    static final KeyMapping.Category CATEGORIE = new KeyMapping.Category(Identifier.fromNamespaceAndPath(Evenements.MODID, "evenements"));
    static final KeyMapping OUVRIR = new KeyMapping("key.evenements.menu", InputConstants.KEY_F7, CATEGORIE);

    public EvenementsClient() {}

    @SubscribeEvent
    static void onTouches(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORIE);
        event.register(OUVRIR);
    }

    static void envoyer(String commande) {
        ClientPacketDistributor.sendToServer(new Paquets.Action(commande));
    }

    static void ouvrir() {
        envoyer("etat");
        Minecraft.getInstance().gui.setScreen(new EvenementScreen());
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (OUVRIR.consumeClick()) if (mc.player != null) ouvrir();
        rejoindreDepuisLeLauncher(mc);
        if (Recu.ouvrir) { // commande /event
            Recu.ouvrir = false;
            if (!(mc.gui.screen() instanceof EvenementScreen)) mc.gui.setScreen(new EvenementScreen());
        }
    }

    // Bouton « Rejoindre l'événement » du launcher : il écrit rejoindre_evenement=true dans config/pixelpotes.properties,
    // et on envoie « /event rejoindre » 3 s après l'arrivée sur le serveur (une seule fois par lancement).
    private static boolean rejoindreFait;
    private static int attente;

    private static void rejoindreDepuisLeLauncher(Minecraft mc) {
        if (rejoindreFait || mc.player == null || mc.getConnection() == null) return;
        if (++attente < 60) return;
        rejoindreFait = true;
        var fichier = new java.io.File(mc.gameDirectory, "config/pixelpotes.properties");
        var p = new java.util.Properties();
        try (var in = new java.io.FileReader(fichier)) {
            p.load(in);
        } catch (java.io.IOException e) {
            return;
        }
        if (Boolean.parseBoolean(p.getProperty("rejoindre_evenement", "false"))) envoyer("event rejoindre");
    }

    /** Bouton « Événement » sur le bord gauche de l'inventaire (sous ceux de Chantier et du Journal). */
    @SubscribeEvent
    static void onEcranOuvert(ScreenEvent.Init.Post event) {
        var ecran = event.getScreen();
        // Inventaire normal, et aussi celui du mode créatif (pendant la construction d'un événement)
        boolean creatif = ecran instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
        if (!(ecran instanceof InventoryScreen) && !creatif) return;
        event.addListener(new fr.maxence.pixelpotes.ui.Bouton(4, creatif ? 4 : ecran.height / 2 + 38, 70, 20, "Événement", fr.maxence.pixelpotes.ui.Bouton.Genre.LATERAL,
                fr.maxence.pixelpotes.ui.Theme.charger("evenements", "evenements"), EvenementsClient::ouvrir));
    }
}
