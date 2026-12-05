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
    /** Cache-cache : faire du bruit (marche même transformé en bloc, y compris dans un vrai bloc). */
    static final KeyMapping BRUIT = new KeyMapping("key.evenements.bruit", InputConstants.KEY_R, CATEGORIE);

    public EvenementsClient() {}

    @SubscribeEvent
    static void onTouches(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORIE);
        event.register(OUVRIR);
        event.register(BRUIT);
    }

    static boolean lgEnCours() {
        return Recu.lg != null && !Recu.lg.phase().equals("AUCUNE");
    }

    /** Pendant le Loup-Garou, écran fermé : le bandeau du maître du jeu et le minuteur restent en haut de l'écran. */
    @SubscribeEvent
    static void onHud(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!lgEnCours() || mc.gui.screen() instanceof LoupGarouScreen) return;
        var g = event.getGuiGraphics();
        int l = g.guiWidth();
        fr.maxence.pixelpotes.ui.Kit.plein(g, l / 2 - 150, 4, 300, 60, 0x8C05060F);
        LoupGarouScreen.bandeau(g, Recu.lg, l);
        if (Recu.lg.aMoi()) fr.maxence.pixelpotes.ui.Kit.ecrireCentre(g, "À toi de jouer : appuie sur F7", 11, true, l / 2, 70, LoupGarouScreen.ROUGE);
    }

    static void envoyer(String commande) {
        ClientPacketDistributor.sendToServer(new Paquets.Action(commande));
    }

    static void ouvrir() {
        envoyer("etat");
        Minecraft.getInstance().gui.setScreen(new EvenementScreen());
    }

    /** Cache-cache : un coup dans le vide ou sur un bloc (pas sur un joueur caché) est signalé au serveur. */
    @SubscribeEvent
    static void onCoup(net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered e) {
        Minecraft mc = Minecraft.getInstance();
        if (!e.isAttack() || mc.player == null || mc.player.isSpectator()
                || !fr.maxence.evenements.Evenements.estMonde(mc.player.level().dimension())) return;
        if (mc.hitResult == null || mc.hitResult.getType() != net.minecraft.world.phys.HitResult.Type.ENTITY) {
            ClientPacketDistributor.sendToServer(new Paquets.Action("rate"));
        }
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (BRUIT.consumeClick()) {
            if (mc.player != null && fr.maxence.evenements.Evenements.estMonde(mc.player.level().dimension())) {
                net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new fr.maxence.evenements.Paquets.Action("bruit"));
            }
        }
        while (OUVRIR.consumeClick()) {
            if (mc.player == null) continue;
            if (lgEnCours()) mc.gui.setScreen(new LoupGarouScreen());
            else ouvrir();
        }
        if (Recu.ouvrirVictoire && Recu.victoire != null) { // fin de manche / podium : par-dessus le jeu
            Recu.ouvrirVictoire = false;
            var ecran = mc.gui.screen();
            if (ecran == null || ecran instanceof VictoireScreen || ecran instanceof EvenementScreen)
                mc.gui.setScreen(new VictoireScreen(Recu.victoire));
        }
        if (Recu.ouvrirLg) { // le maître du jeu ouvre l'écran du Loup-Garou (rôle, nuit, vote…)
            Recu.ouvrirLg = false;
            var ecran = mc.gui.screen();
            if (ecran == null || ecran instanceof LoupGarouScreen || ecran instanceof EvenementScreen) mc.gui.setScreen(new LoupGarouScreen());
        }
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
