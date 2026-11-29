package fr.maxence.pixelpotes.mixin;

import fr.maxence.pixelpotes.ui.Kit;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Chiffres et barre d'usure des objets (inventaire, barre d'objets, coffres) au style Pixel Potes :
 * quantité en Montserrat gras avec ombre, barre d'usure fine avec reflet sur fond sombre.
 */
@Mixin(GuiGraphicsExtractor.class)
public class DecorationsObjetMixin {

    @Inject(method = "itemCount", at = @At("HEAD"), cancellable = true)
    private void pixelpotes$quantite(Font font, ItemStack objet, int x, int y, String texte, CallbackInfo ci) {
        if (objet.getCount() == 1 && texte == null) return;
        String s = texte == null ? String.valueOf(objet.getCount()) : texte;
        GuiGraphicsExtractor g = (GuiGraphicsExtractor) (Object) this;
        int px = 14;
        int l = Kit.largeur(s, px, true);
        g.text(Kit.police(), Kit.texte(s, px, true), x + 17 - l, y + 10 - Kit.decalage(px), 0xFFFFFFFF, true);
        ci.cancel();
    }

    @Inject(method = "itemBar", at = @At("HEAD"), cancellable = true)
    private void pixelpotes$usure(ItemStack objet, int x, int y, CallbackInfo ci) {
        if (!objet.isBarVisible()) return;
        GuiGraphicsExtractor g = (GuiGraphicsExtractor) (Object) this;
        // fond sombre un peu plus large que la barre, coins adoucis (1 px de transparence aux extrémités)
        g.fill(x + 2, y + 13, x + 15, y + 15, 0xCC0A0D12);
        int l = Math.max(1, objet.getBarWidth());
        g.fill(x + 2, y + 13, x + 2 + l, y + 15, 0xFF000000 | objet.getBarColor());
        g.fill(x + 2, y + 13, x + 2 + l, y + 14, 0x40FFFFFF);
        ci.cancel();
    }
}
