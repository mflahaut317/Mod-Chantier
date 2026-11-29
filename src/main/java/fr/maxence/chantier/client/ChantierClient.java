package fr.maxence.chantier.client;

import fr.maxence.chantier.Chantier;
import fr.maxence.chantier.ConfigRecue;
import fr.maxence.chantier.EtatPayload;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ScreenEvent;
import fr.maxence.chantier.EtatRecu;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

/** Affiche la liste du chantier en haut à gauche de l'écran. Chargé uniquement côté joueur. */
@Mod(value = Chantier.MODID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = Chantier.MODID, value = Dist.CLIENT)
public class ChantierClient {
    private static final int FOND = 0x90000000;
    private static final int OR = 0xFFFFD24A;
    private static final int BLANC = 0xFFFFFFFF;
    private static final int VERT = 0xFF55FF55;
    private static final int GRIS = 0xFFAAAAAA;

    public ChantierClient() {
        // Permet à /chantier (côté serveur) d'ouvrir l'écran.
        ConfigRecue.ouvrirEcran = () -> Minecraft.getInstance().execute(
                () -> Minecraft.getInstance().gui.setScreen(new ChantierScreen()));
    }

    @SubscribeEvent
    static void onCalques(RegisterGuiLayersEvent event) {
        event.registerAboveAll(Identifier.fromNamespaceAndPath(Chantier.MODID, "liste"), ChantierClient::dessiner);
    }

    @SubscribeEvent
    static void onTouches(net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent event) {
        Touches.enregistrer(event);
    }

    /** Pendant le placement en visant : clic droit pose l'hologramme, clic gauche le tourne. */
    @SubscribeEvent
    static void onClic(net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        if (!Hologramme.suivre) return;
        if (event.isUseItem()) Hologramme.poser();
        else if (event.isAttack()) Hologramme.tourner();
        else return;
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    @SubscribeEvent
    static void onTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        Touches.traiter(mc);
        Hologramme.tick();
    }

    @SubscribeEvent
    static void onDeconnexion(ClientPlayerNetworkEvent.LoggingOut event) {
        BlocsFantomes.vider();
        Hologramme.deconnexion();
        fr.maxence.chantier.HoloRecu.vider();
        EtatRecu.vider();
        ConfigRecue.vider();
    }

    /** Ajoute le bouton « Chantier » au milieu du bord gauche de l'inventaire. */
    @SubscribeEvent
    static void onEcranOuvert(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof InventoryScreen ecran)) return;
        event.addListener(new fr.maxence.pixelpotes.ui.Bouton(4, ecran.height / 2 - 10, 70, 20, "Chantier", fr.maxence.pixelpotes.ui.Bouton.Genre.LATERAL,
                fr.maxence.pixelpotes.ui.Theme.charger("chantier", "chantier"), () -> Minecraft.getInstance().gui.setScreen(new ChantierScreen())));
    }


    static void dessiner(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        Block attendu = Hologramme.blocVise();
        if (attendu != null && mc.player != null) {
            // Sous le viseur : le bloc à poser ici
            ItemStack pile = new ItemStack(attendu.asItem());
            String nom = (Hologramme.viseFaux ? "À remplacer par : " : "") + attendu.getName().getString();
            int l = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
            int largeur = 22 + mc.font.width(nom);
            int x = l / 2 - largeur / 2, y = h / 2 + 12;
            g.fill(x - 3, y - 2, x + largeur + 3, y + 18, 0xB0000000);
            if (!pile.isEmpty()) g.item(pile, x, y);
            g.text(mc.font, nom, x + 20, y + 5, Hologramme.viseFaux ? 0xFFFF7070 : 0xFFFFFFFF);
        }
        if (Hologramme.edition && Hologramme.plan != null && mc.player != null) Touches.dessinerAide(g, mc);
        if (Hologramme.suivre && mc.player != null) {
            String aide = "Clic droit : poser ici · Clic gauche : tourner · " + Touches.VISER.getKey().getDisplayName().getString() + " : annuler";
            int l = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
            int x = l / 2 - mc.font.width(aide) / 2, y = h / 2 + 16;
            g.fill(x - 4, y - 3, x + mc.font.width(aide) + 4, y + 11, 0xA0000000);
            g.text(mc.font, aide, x, y, 0xFFFFD24A);
        }
        EtatPayload etat = EtatRecu.get();
        if (etat == null || mc.player == null || mc.level == null) return;
        // Pas de liste de chantier pendant les événements : c'est la survie
        if (mc.level.dimension().identifier().getNamespace().equals("evenements")) return;
        // Taille réglable (onglet Matériaux) : on dessine à l'échelle voulue
        float e = ReglagesClient.tailleListe() / 100f;
        g.pose().pushMatrix();
        g.pose().scale(e, e);
        panneauListe(g, mc, etat, e);
        g.pose().popMatrix();
    }

    private static fr.maxence.pixelpotes.ui.Theme theme;

    /**
     * La liste du chantier à gauche de l'écran, au style du kit Pixel Potes : titre et %, barre,
     * flèche vers le coffre, puis ce qui reste avec les vraies icônes (comme l'onglet Plan).
     */
    private static void panneauListe(GuiGraphicsExtractor g, Minecraft mc, EtatPayload etat, float echelle) {
        if (theme == null) theme = fr.maxence.pixelpotes.ui.Theme.charger(Chantier.MODID, "chantier");
        var t = theme;
        boolean place = Hologramme.place();
        int pourcent;
        if (place) {
            int total = Hologramme.blocsTotal();
            pourcent = total == 0 ? 0 : (int) ((long) Hologramme.blocsPoses() * 100 / total);
        } else {
            long total = 0, fait = 0;
            for (EtatPayload.Ligne l : etat.lignes()) { total += l.requis(); fait += Math.min(l.requis(), l.possede()); }
            pourcent = total == 0 ? 0 : (int) (fait * 100 / total);
        }
        // Les matières premières à aller chercher (escaliers → planches → bûches…), déjà moins le stock et le posé
        List<ChantierScreen.Reste> restes = new ArrayList<>();
        for (EtatPayload.Ligne l : etat.recolte()) {
            ItemStack p = ChantierScreen.pile(l.item());
            if (p.isEmpty() || l.requis() <= 0) continue;
            restes.add(new ChantierScreen.Reste(p, p.getHoverName().getString(), 0, l.requis()));
        }
        restes.sort((r1, r2) -> Integer.compare(r2.total(), r1.total()));
        int visibles = Math.min(restes.size(), ReglagesClient.lignesListe());
        int caches = restes.size() - visibles;
        String fleche = flecheCoffre(mc, etat);
        final int W = 118, P = 6;
        int h = P + 9 + 4 + 2 + 5 + (fleche != null ? 9 : 0) + 10 + Math.max(1, visibles) * 13 + (caches > 0 ? 10 : 0) + P - 3;
        // Centré verticalement sur le bord gauche, pour ne pas passer sous une minicarte en haut à gauche.
        int x = 4, y = Math.max(4, (Math.round(mc.getWindow().getGuiScaledHeight() / echelle) - h) / 2);
        fr.maxence.pixelpotes.ui.Kit.plein(g, x, y, W, h, 0xD90A1626);
        fr.maxence.pixelpotes.ui.Kit.contour(g, x, y, W, h, 0x1AFFFFFF);
        String pc = pourcent + " %";
        int lp = fr.maxence.pixelpotes.ui.Kit.largeur(pc, 13, true);
        fr.maxence.pixelpotes.ui.Kit.ecrire(g, fr.maxence.pixelpotes.ui.Kit.couper(etat.titre(), 12, true, W - 2 * P - lp - 4),
                12, true, x + P, y + P + 1, t.texte());
        fr.maxence.pixelpotes.ui.Kit.ecrireDroite(g, pc, 13, true, x + W - P, y + P + 1, pourcent >= 100 ? 0xFF5BD16B : t.accent());
        int ly = y + P + 11;
        fr.maxence.pixelpotes.ui.Kit.barre(g, x + P, ly, W - 2 * P, 2, pourcent / 100f, t);
        ly += 7;
        if (fleche != null) {
            fr.maxence.pixelpotes.ui.Kit.ecrire(g, fleche, 10, true, x + P, ly, t.doux());
            ly += 9;
        }
        fr.maxence.pixelpotes.ui.Kit.ecrire(g, "À RÉCOLTER", 10, true, x + P, ly, t.doux());
        ly += 10;
        if (restes.isEmpty()) {
            fr.maxence.pixelpotes.ui.Kit.symbole(g, "coche", x + P, ly + 2, 7, 0xFF5BD16B);
            fr.maxence.pixelpotes.ui.Kit.ecrire(g, "Tout est récolté !", 11, true, x + P + 11, ly + 3, 0xFF5BD16B);
        }
        for (int i = 0; i < visibles; i++) {
            ChantierScreen.Reste r = restes.get(i);
            fr.maxence.pixelpotes.ui.Kit.objet(g, r.objet(), x + P, ly, 11);
            String q = ChantierScreen.quantite(r.total());
            int lq = fr.maxence.pixelpotes.ui.Kit.largeur(q, 11, true);
            fr.maxence.pixelpotes.ui.Kit.ecrire(g, fr.maxence.pixelpotes.ui.Kit.couper(r.nom(), 11, true, W - 2 * P - 15 - lq - 4), 11, true,
                    x + P + 15, ly + 3, t.texte());
            fr.maxence.pixelpotes.ui.Kit.ecrireDroite(g, q, 11, true, x + W - P, ly + 3, t.accent());
            ly += 13;
        }
        if (caches > 0) fr.maxence.pixelpotes.ui.Kit.ecrire(g, "+ " + caches + " autres", 10, false, x + P, ly + 1, t.doux());
    }

    private static final String[] FLECHES = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

    /**
     * « Coffre ↗ 23 m » vers le coffre choisi le plus proche, ou null (pas de coffre, autre dimension, ou à moins de 6 m).
     */
    static String flecheCoffre(Minecraft mc, EtatPayload etat) {
        if (mc.player == null || mc.level == null || etat.coffres().size() < 3) return null;
        if (!mc.level.dimension().identifier().toString().equals(etat.dimension())) return null;
        double px = mc.player.getX(), pz = mc.player.getZ();
        double meilleur = Double.MAX_VALUE, dx = 0, dz = 0;
        List<Integer> c = etat.coffres();
        for (int i = 0; i + 2 < c.size(); i += 3) {
            double ex = c.get(i) + 0.5 - px, ez = c.get(i + 2) + 0.5 - pz;
            double d = ex * ex + ez * ez;
            if (d < meilleur) { meilleur = d; dx = ex; dz = ez; }
        }
        double distance = Math.sqrt(meilleur);
        if (distance < 6) return null;
        // Angle du coffre dans le repère Minecraft (0° = sud, 90° = ouest), relatif à la direction du regard
        double angle = Math.toDegrees(Math.atan2(-dx, dz)) - mc.player.getYRot();
        angle = ((angle % 360) + 360) % 360;
        String f = FLECHES[(int) Math.round(angle / 45.0) % 8];
        return "Coffre " + f + " " + Math.round(distance) + " m";
    }

    /** 150 -> "2 st + 22", 64 -> "1 st", 40 -> "40". */
    static String quantite(int n) {
        if (n < 64) return String.valueOf(n);
        int stacks = n / 64, reste = n % 64;
        return stacks + " st" + (reste > 0 ? " + " + reste : "");
    }
}
