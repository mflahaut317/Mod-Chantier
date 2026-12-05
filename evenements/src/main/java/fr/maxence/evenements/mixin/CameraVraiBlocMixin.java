package fr.maxence.evenements.mixin;

import fr.maxence.evenements.Evenements;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cache-cache « blocs » : caché dans un vrai bloc (spectateur), la vue F5 partait de l'intérieur du bloc
 * et le jeu la collait à zéro (« vue bloquée »). On mesure la distance de la caméra à partir du bord de
 * son propre bloc, pour retrouver une vue F5 normale qui bute quand même sur les murs autour.
 */
@Mixin(Camera.class)
public abstract class CameraVraiBlocMixin {
    @Shadow private Level level;

    @Inject(method = "getMaxZoom", at = @At("HEAD"), cancellable = true)
    private void evenements$horsDuBloc(float max, CallbackInfoReturnable<Float> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isSpectator() || level == null || !Evenements.estMonde(level.dimension())) return;
        Camera camera = (Camera) (Object) this;
        Vec3 oeil = camera.position();
        if (!level.getBlockState(BlockPos.containing(oeil)).isSolidRender()) return;
        var f = camera.forwardVector();
        Vec3 arriere = new Vec3(-f.x(), -f.y(), -f.z());
        double sortie = 0.9; // au-delà de la case du caché (demi-diagonale ≈ 0,87)
        Vec3 depart = oeil.add(arriere.scale(sortie));
        Vec3 fin = oeil.add(arriere.scale(max));
        var touche = level.clip(new ClipContext(depart, fin, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
        double d = touche.getType() == HitResult.Type.MISS ? max : touche.getLocation().distanceTo(oeil) - 0.1;
        cir.setReturnValue((float) Math.max(sortie, Math.min(max, d)));
    }
}
