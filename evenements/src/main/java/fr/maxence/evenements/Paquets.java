package fr.maxence.evenements;

import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Paquets entre le serveur et l'écran « Événement » des joueurs. */
public final class Paquets {
    private Paquets() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String nom) {
        return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(Evenements.MODID, nom));
    }

    /** Serveur -> joueur : où en est l'événement (programme en JSON). ouvrir = ouvrir l'écran. */
    public record Etat(boolean ouvert, boolean organisateur, boolean aide, boolean dedans, boolean construction, boolean jeuEnCours,
                       boolean lgEnCours, List<String> participants, List<String> enLigne, String programme, boolean ouvrirEcran) implements CustomPacketPayload {
        public static final Type<Etat> TYPE = Paquets.type("etat");
        public static final StreamCodec<ByteBuf, Etat> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Etat::ouvert,
                ByteBufCodecs.BOOL, Etat::organisateur,
                ByteBufCodecs.BOOL, Etat::aide,
                ByteBufCodecs.BOOL, Etat::dedans,
                ByteBufCodecs.BOOL, Etat::construction,
                ByteBufCodecs.BOOL, Etat::jeuEnCours,
                ByteBufCodecs.BOOL, Etat::lgEnCours,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Etat::participants,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Etat::enLigne,
                ByteBufCodecs.STRING_UTF8, Etat::programme,
                ByteBufCodecs.BOOL, Etat::ouvrirEcran,
                Etat::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Joueur -> serveur : « etat » (demande), ou une commande /event ou /cachecache à exécuter en son nom. */
    public record Action(String commande) implements CustomPacketPayload {
        public static final Type<Action> TYPE = Paquets.type("action");
        public static final StreamCodec<ByteBuf, Action> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Action::commande, Action::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Serveur -> joueur : cartes enregistrées, carte active ("" = aucune) et jeu préparé pour la soirée. */
    /** jeux : le jeu de chaque carte, dans le même ordre que noms. */
    public record Cartes(List<String> noms, List<String> jeux, String active, String preset) implements CustomPacketPayload {
        /** Les cartes d'un jeu, dans l'ordre. */
        public List<String> de(String jeu) {
            List<String> l = new java.util.ArrayList<>();
            for (int i = 0; i < noms.size(); i++) if (i < jeux.size() && jeux.get(i).equals(jeu)) l.add(noms.get(i));
            return l;
        }

        public static final Type<Cartes> TYPE = Paquets.type("cartes");
        public static final StreamCodec<ByteBuf, Cartes> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Cartes::noms,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Cartes::jeux,
                ByteBufCodecs.STRING_UTF8, Cartes::active,
                ByteBufCodecs.STRING_UTF8, Cartes::preset,
                Cartes::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Serveur -> joueur : partie de Loup-Garou (joueurs : « nom|vivant|ROLE visible|votes »). */
    /**
     * Fin d'une manche de cache-cache (ou podium de fin de soirée) : gagnants « nom|points|détail »,
     * classement « nom|total », texte de la manche suivante, durée d'affichage.
     */
    public record Victoire(String haut, String titre, String sousTitre, int couleur, List<String> gagnants,
                           List<String> classement, String suivant, boolean finale, int secondes) implements CustomPacketPayload {
        public static final Type<Victoire> TYPE = Paquets.type("victoire");
        public static final StreamCodec<ByteBuf, Victoire> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Victoire::haut,
                ByteBufCodecs.STRING_UTF8, Victoire::titre,
                ByteBufCodecs.STRING_UTF8, Victoire::sousTitre,
                ByteBufCodecs.INT, Victoire::couleur,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Victoire::gagnants,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Victoire::classement,
                ByteBufCodecs.STRING_UTF8, Victoire::suivant,
                ByteBufCodecs.BOOL, Victoire::finale,
                ByteBufCodecs.INT, Victoire::secondes,
                Victoire::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Lg(String phase, int secondes, String titre, String sousTitre, String role, List<String> joueurs,
                     String info, String monVote, boolean aMoi, boolean ouvrir) implements CustomPacketPayload {
        public static final Type<Lg> TYPE = Paquets.type("loupgarou");
        public static final StreamCodec<ByteBuf, Lg> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Lg::phase,
                ByteBufCodecs.VAR_INT, Lg::secondes,
                ByteBufCodecs.STRING_UTF8, Lg::titre,
                ByteBufCodecs.STRING_UTF8, Lg::sousTitre,
                ByteBufCodecs.STRING_UTF8, Lg::role,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Lg::joueurs,
                ByteBufCodecs.STRING_UTF8, Lg::info,
                ByteBufCodecs.STRING_UTF8, Lg::monVote,
                ByteBufCodecs.BOOL, Lg::aMoi,
                ByteBufCodecs.BOOL, Lg::ouvrir,
                Lg::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
