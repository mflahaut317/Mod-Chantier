package fr.maxence.pixelpotes;

import fr.maxence.pixelpotes.ui.Kit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** Niveau d'expérience au-dessus de la barre d'XP, en Montserrat gras (vert, contour sombre) au lieu de la police du jeu. */
@EventBusSubscriber(modid = PixelPotes.MODID, value = Dist.CLIENT)
final class HudNiveau {
    private HudNiveau() {}

    @SubscribeEvent
    static void avantCouche(RenderGuiLayerEvent.Pre event) {
        if (!event.getName().equals(VanillaGuiLayers.EXPERIENCE_LEVEL)) return;
        event.setCanceled(true);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null || !mc.gameMode.hasExperience() || mc.player.experienceLevel <= 0) return;
        GuiGraphicsExtractor g = event.getGuiGraphics();
        String s = String.valueOf(mc.player.experienceLevel);
        int px = 17;
        int l = Kit.largeur(s, px, true);
        int x = (g.guiWidth() - l) / 2, y = g.guiHeight() - 35;
        // contour sombre (4 décalages), puis le vert de l'expérience
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) Kit.ecrire(g, s, px, true, x + d[0], y + d[1], 0xC0000000);
        Kit.ecrire(g, s, px, true, x, y, 0xFF80FF20);
    }
}
