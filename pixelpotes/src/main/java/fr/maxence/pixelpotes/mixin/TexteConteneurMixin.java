package fr.maxence.pixelpotes.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Les panneaux des coffres et de l'inventaire sont désormais sombres :
 * leurs titres (« Inventaire », « Coffre », « Artisanat »…) passent du gris foncé du jeu à un gris clair lisible.
 */
@Mixin({AbstractContainerScreen.class, InventoryScreen.class, MerchantScreen.class})
public class TexteConteneurMixin {

    @ModifyConstant(method = "*", constant = @Constant(intValue = -12566464))
    private int pixelpotes$texteClair(int couleur) {
        return 0xFFDDE2E8;
    }
}
