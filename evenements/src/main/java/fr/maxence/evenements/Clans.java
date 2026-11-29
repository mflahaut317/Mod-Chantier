package fr.maxence.evenements;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

/**
 * Pendant l'événement, la position d'un joueur n'est plus partagée avec son clan (Open Parties and Claims),
 * sinon Xaero l'affiche aux autres à travers les murs. Le réglage d'avant est gardé (fichier) et remis au retour.
 * Les classes d'Open Parties and Claims ne sont touchées que si le mod est installé.
 */
final class Clans {
    private Clans() {}

    private static Boolean present;

    static void masquer(ServerPlayer j, boolean evenement) {
        if (present == null) present = ModList.get().isLoaded("openpartiesandclaims");
        if (!present) return;
        MinecraftServer serveur = j.level().getServer();
        try {
            Properties p = lire(serveur);
            String cle = j.getUUID().toString();
            if (evenement) {
                if (!p.containsKey(cle)) { // première fois : on retient le réglage du joueur
                    p.setProperty(cle, Lien.lire(serveur, j.getUUID()));
                    ecrire(serveur, p);
                }
                Lien.regler(serveur, j.getUUID(), false, false);
            } else if (p.containsKey(cle)) {
                String[] v = p.getProperty(cle).split(",");
                Lien.regler(serveur, j.getUUID(), Boolean.parseBoolean(v[0]), v.length < 2 || Boolean.parseBoolean(v[1]));
                p.remove(cle);
                ecrire(serveur, p);
            }
        } catch (RuntimeException | IOException | LinkageError e) {
            Evenements.LOGGER.warn("Partage de position du clan non modifié pour {}", j.getScoreboardName(), e);
        }
    }

    private static Path fichier(MinecraftServer serveur) {
        return serveur.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("evenements").resolve("partage-clans.properties");
    }

    private static Properties lire(MinecraftServer serveur) throws IOException {
        Properties p = new Properties();
        Path f = fichier(serveur);
        if (Files.exists(f)) try (var in = Files.newBufferedReader(f)) { p.load(in); }
        return p;
    }

    private static void ecrire(MinecraftServer serveur, Properties p) throws IOException {
        Files.createDirectories(fichier(serveur).getParent());
        try (var out = Files.newBufferedWriter(fichier(serveur))) { p.store(out, "Partage de position des clans avant l'evenement (rendu au retour)"); }
    }

    /** Appels à Open Parties and Claims (classe chargée seulement si le mod est là). */
    private static final class Lien {
        private static xaero.pac.common.server.player.config.api.v2.IPlayerConfigAPI config(MinecraftServer s, UUID id) {
            return xaero.pac.common.server.api.OpenPACServerAPI.get(s).getPlayerConfigManager().getLoadedConfig(id);
        }

        static String lire(MinecraftServer s, UUID id) {
            var c = config(s, id);
            return c.getEffective(xaero.pac.common.server.player.config.api.v2.PlayerConfigOptions.SHARE_LOCATION_WITH_PARTY) + ","
                    + c.getEffective(xaero.pac.common.server.player.config.api.v2.PlayerConfigOptions.SHARE_LOCATION_WITH_PARTY_MUTUAL_ALLIES);
        }

        static void regler(MinecraftServer s, UUID id, boolean clan, boolean allies) {
            var c = config(s, id);
            c.tryToSet(xaero.pac.common.server.player.config.api.v2.PlayerConfigOptions.SHARE_LOCATION_WITH_PARTY, clan);
            c.tryToSet(xaero.pac.common.server.player.config.api.v2.PlayerConfigOptions.SHARE_LOCATION_WITH_PARTY_MUTUAL_ALLIES, allies);
        }
    }
}
