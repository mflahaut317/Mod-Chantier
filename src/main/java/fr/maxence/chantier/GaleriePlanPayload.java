package fr.maxence.chantier;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Joueur -> serveur : un morceau du plan complet (bloc pour bloc) d'un schéma qu'il va partager dans la galerie.
 * Envoyé juste avant le PartagePayload : il sert à afficher l'hologramme quand quelqu'un utilise ce schéma.
 */
public record GaleriePlanPayload(int morceau, int total, byte[] donnees) implements CustomPacketPayload {
    public static final Type<GaleriePlanPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(Chantier.MODID, "galerie_plan"));

    public static final StreamCodec<ByteBuf, GaleriePlanPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GaleriePlanPayload::morceau,
            ByteBufCodecs.VAR_INT, GaleriePlanPayload::total,
            ByteBufCodecs.BYTE_ARRAY, GaleriePlanPayload::donnees,
            GaleriePlanPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
