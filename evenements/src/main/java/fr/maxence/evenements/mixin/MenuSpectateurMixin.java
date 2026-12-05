package fr.maxence.evenements.mixin;

import fr.maxence.evenements.Evenements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.spectator.SpectatorGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cache-cache « blocs » : le caché caché dans un vrai bloc est en spectateur pour Minecraft.
 * Son menu de spectateur (molette, chiffres, clic molette : « se téléporter à un joueur »…) est coupé
 * dans le monde d'événement, et la barre de spectateur n'est pas affichée.
 */
@Mixin(SpectatorGui.class)
public abstract class MenuSpectateurMixin {
    private static boolean evenements$dansEvenement() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.isSpectator() && Evenements.estMonde(mc.player.level().dimension());
    }

    @Inject(method = {"onHotbarSelected", "onMouseScrolled"}, at = @At("HEAD"), cancellable = true)
    private void evenements$pasDeMenu(int valeur, CallbackInfo ci) {
        if (evenements$dansEvenement()) ci.cancel();
    }

    @Inject(method = "onHotbarActionKeyPressed", at = @At("HEAD"), cancellable = true)
    private void evenements$pasDeMenuClic(CallbackInfo ci) {
        if (evenements$dansEvenement()) ci.cancel();
    }

    @Inject(method = {"extractHotbar", "extractAction"}, at = @At("HEAD"), cancellable = true)
    private void evenements$pasDeBarre(net.minecraft.client.gui.GuiGraphicsExtractor g, CallbackInfo ci) {
        if (evenements$dansEvenement()) ci.cancel();
    }
}
