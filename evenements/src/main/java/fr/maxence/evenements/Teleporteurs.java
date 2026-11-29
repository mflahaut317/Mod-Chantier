package fr.maxence.evenements;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/**
 * Téléporteurs secrets des cartes Hide &amp; Seek (monde evenements:hideseek), refaits dans le mod :
 * la map d'origine les faisait avec des blocs de commande (retirés). Marcher sur la case — et, pour les vitraux,
 * regarder dans la bonne direction — t'envoie ailleurs dans la carte, comme dans la map d'origine.
 */
final class Teleporteurs {
    private Teleporteurs() {}

    private static final double N = Double.NaN;
    /** x, y, z de la case ; angle horizontal min..max ; angle vertical min..max (NaN = n'importe) ; destination. */
    private static final double[][] CASES = {
            {-180.0, 51.0, -20.0, N, N, N, N, -214, 56, 45},
            {-186.0, 54.0, 33.0, -124.9, -58.7, -27.0, 41.2, -153, 32, -10},
            {-251.0, 51.0, 45.0, N, N, N, N, -174, 55, 1.5},
            {-187.0, 54.0, 32.0, 146.6, -144.9, -26.9, 40.5, -149, 48, -37},
            {-187.0, 54.0, 34.0, -33.7, 35.1, -27.1, 40.2, -149, 48, -17},
            {-151.0, 47.0, -8.0, N, N, N, N, -167, 51, 28},
            {-149.0, 33.0, -37.0, N, N, N, N, -165, 51, 32},
            {-153.0, 32.0, -21.0, N, N, N, N, -165, 51, 28},
            {-153.0, 48.0, -32.0, N, N, N, N, -165, 51, 30},
            {-165.0, 32.0, 9.0, N, N, N, N, -181, 32, 38},
            {-180.0, 28.0, 38.0, N, N, N, N, -168, 32, 13},
            {-186.0, 33.0, -1.0, N, N, N, N, -173, 32, 38},
            {-174.0, 28.0, 38.0, N, N, N, N, -191, 32, 11},
            {-173.0, 32.0, 1.0, N, N, N, N, -177, 32, 42},
            {-188.0, 54.0, 33.0, 73.8, 109.3, -20.1, 32.6, -153, 33, -28},
            {-177.0, 28.0, 41.0, N, N, N, N, -178, 32, 13},
            {-179.0, 42.0, -14.0, N, N, N, N, -177, 32, 34},
            {-177.0, 28.0, 35.0, N, N, N, N, -183, 33, -13},
            {-164.0, 32.0, 48.0, N, N, N, N, -163, 43, 51},
            {-190.0, 32.0, 26.0, N, N, N, N, -191, 43, 23},
            {-178.0, 104.0, 76.0, N, N, N, N, -177, 101, 70},
            {-191.0, 93.0, 58.0, N, N, N, N, -191, 104, 70},
            {-167.0, 90.0, 59.0, N, N, N, N, -162, 105, 58},
            {-188.0, 69.0, 70.0, N, N, N, N, -179, 77, 59},
            {-179.0, 71.0, 59.0, N, N, N, N, -188, 77, 70},
            {-169.0, 44.0, 67.0, N, N, N, N, -179, 47, 64},
    };

    private static final Map<UUID, Long> ATTENTE = new HashMap<>();

    /** Joueurs à qui on a donné la vision nocturne (les cartes sont fermées et sans lumière, comme dans la map d'origine). */
    private static final java.util.Set<UUID> VISION = new java.util.HashSet<>();

    static void tick(ServerPlayer j) {
        boolean ici = j.level().dimension().identifier().toString().equals(Evenements.MODID + ":hideseek");
        if (ici && !j.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION)) {
            j.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION,
                    net.minecraft.world.effect.MobEffectInstance.INFINITE_DURATION, 0, false, false));
            VISION.add(j.getUUID());
        } else if (!ici && VISION.remove(j.getUUID())) {
            j.removeEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION);
        }
        if (!ici) return;
        long maintenant = j.level().getGameTime();
        Long fin = ATTENTE.get(j.getUUID());
        if (fin != null && maintenant < fin) return;
        AABB corps = j.getBoundingBox();
        float lacet = Mth.wrapDegrees(j.getYRot()), tangage = j.getXRot();
        for (double[] c : CASES) {
            if (!corps.intersects(c[0], c[1], c[2], c[0] + 1, c[1] + 1, c[2] + 1)) continue;
            if (!Double.isNaN(c[3]) && !dansIntervalle(lacet, c[3], c[4])) continue;
            if (!Double.isNaN(c[5]) && (tangage < c[5] || tangage > c[6])) continue;
            double x = c[7] == Math.floor(c[7]) ? c[7] + 0.5 : c[7];
            double z = c[9] == Math.floor(c[9]) ? c[9] + 0.5 : c[9];
            j.teleportTo(x, c[8], z);
            j.level().playSound(null, x, c[8], z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1f, 1f);
            ATTENTE.put(j.getUUID(), maintenant + 20); // une seconde avant de pouvoir repartir
            return;
        }
    }

    /** Comme y_rotation=a..b de Minecraft : si a > b, l'intervalle fait le tour par ±180°. */
    private static boolean dansIntervalle(float v, double a, double b) {
        return a <= b ? v >= a && v <= b : v >= a || v <= b;
    }
}
