package fr.maxence.evenements;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

/**
 * Ce qui est gardé sur le disque (dossier « evenements » du monde) :
 * - l'inventaire et la position de survie de chaque joueur parti en événement (rendus au retour, même après un redémarrage) ;
 * - le point d'apparition du monde d'événement et la liste des organisateurs.
 */
final class Etat {
    private Etat() {}

    static double spawnX = 0.5, spawnY = -60, spawnZ = 0.5;
    static float spawnYaw = 0;
    /** Cartes du monde d'événement : nom -> {x, y, z, yaw}. La carte active donne le point d'apparition. */
    static final java.util.LinkedHashMap<String, double[]> CARTES = new java.util.LinkedHashMap<>();
    static String carteActive = "";
    /** Monde de chaque carte (evenements:arene par défaut) et monde du point d'apparition actuel. */
    static final java.util.Map<String, String> CARTES_MONDE = new java.util.HashMap<>();
    static String spawnMonde = Evenements.MODID + ":arene";
    /** Jeu de chaque carte : « cachecache » (par défaut) ou « loupgarou ». */
    static final java.util.Map<String, String> CARTES_JEU = new java.util.HashMap<>();

    static String jeuDe(String carte) {
        return CARTES_JEU.getOrDefault(carte, "cachecache");
    }

    /**
     * Cartes fournies avec le mod, chacune dans son propre monde (data/evenements/dimension/<monde>.json) :
     * ajoutées toutes seules dès que le monde est installé sur le serveur (par maj-serveur.sh).
     */
    private static final String[][] INTEGREES = {
            // Ultimate Multiplayer Hide & Seek : 6 cartes dans le même monde (départ des cachés de chaque carte)
            {"nether", "hideseek", "-188.5", "32", "71.5", "-90"},
            {"end", "hideseek", "-179.5", "48", "71.5", "-90"},
            {"ciel", "hideseek", "-187.5", "68", "80.5", "-145"},
            {"terre_geante", "hideseek", "-189.5", "90", "70.5", "-90"},
            {"neon_city", "hideseek", "-176.5", "32", "31.5", "0"},
            {"quartier", "hideseek", "-176.5", "51", "49.5", "-180"},
    };

    static void cartesIntegrees(MinecraftServer serveur) {
        boolean change = false;
        for (String[] c : INTEGREES) {
            java.nio.file.Path region = serveur.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                    .resolve("dimensions").resolve(Evenements.MODID).resolve(c[1]).resolve("region");
            if (!Files.isDirectory(region) || CARTES.containsKey(c[0])) continue;
            CARTES.put(c[0], new double[]{Double.parseDouble(c[2]), Double.parseDouble(c[3]), Double.parseDouble(c[4]), Double.parseDouble(c[5])});
            CARTES_MONDE.put(c[0], Evenements.MODID + ":" + c[1]);
            change = true;
            Evenements.LOGGER.info("Carte « {} » ajoutée (monde {})", c[0], c[1]);
        }
        // Cartes installées par installer-carte.sh : dimensions/evenements/<monde>/carte.properties (nom, jeu, depart)
        java.nio.file.Path mondes = serveur.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("dimensions").resolve(Evenements.MODID);
        if (Files.isDirectory(mondes)) {
            try (var dossiers = Files.list(mondes)) {
                for (java.nio.file.Path d : (Iterable<java.nio.file.Path>) dossiers::iterator) {
                    java.nio.file.Path f = d.resolve("carte.properties");
                    if (!Files.isRegularFile(f) || !Files.isDirectory(d.resolve("region"))) continue;
                    Properties c = new Properties();
                    try (var in = Files.newBufferedReader(f)) { c.load(in); }
                    String nom = c.getProperty("nom", "").trim().toLowerCase(Locale.ROOT);
                    if (nom.isEmpty() || CARTES.containsKey(nom)) continue;
                    String[] v = c.getProperty("depart", "0.5,64,0.5,0").split(",");
                    CARTES.put(nom, new double[]{Double.parseDouble(v[0]), Double.parseDouble(v[1]),
                            Double.parseDouble(v[2]), Double.parseDouble(v[3])});
                    CARTES_MONDE.put(nom, Evenements.MODID + ":" + d.getFileName());
                    CARTES_JEU.put(nom, c.getProperty("jeu", "cachecache").trim());
                    change = true;
                    Evenements.LOGGER.info("Carte « {} » ajoutée (monde {})", nom, d.getFileName());
                }
            } catch (IOException | RuntimeException e) {
                Evenements.LOGGER.warn("Cartes installées illisibles", e);
            }
        }
        if (change) sauver(serveur);
    }
    static final Set<String> ORGANISATEURS = new LinkedHashSet<>();

    private static Path dossier(MinecraftServer serveur) {
        return serveur.getWorldPath(LevelResource.ROOT).resolve("evenements");
    }

    private static Path fichierJoueur(MinecraftServer serveur, ServerPlayer joueur) {
        return dossier(serveur).resolve("joueurs").resolve(joueur.getUUID() + ".dat");
    }

    // ---------- Réglages ----------

    static void charger(MinecraftServer serveur) {
        Path f = dossier(serveur).resolve("reglages.properties");
        ORGANISATEURS.clear();
        if (!Files.exists(f)) return;
        Properties p = new Properties();
        try (var in = Files.newBufferedReader(f)) {
            p.load(in);
        } catch (IOException e) {
            Evenements.LOGGER.warn("Réglages des événements illisibles", e);
            return;
        }
        spawnX = Double.parseDouble(p.getProperty("spawn_x", "0.5"));
        spawnY = Double.parseDouble(p.getProperty("spawn_y", "-60"));
        spawnZ = Double.parseDouble(p.getProperty("spawn_z", "0.5"));
        spawnYaw = Float.parseFloat(p.getProperty("spawn_yaw", "0"));
        CARTES.clear();
        for (String cle : p.stringPropertyNames()) {
            if (!cle.startsWith("carte.")) continue;
            try {
                String[] v = p.getProperty(cle).split(",");
                CARTES.put(cle.substring(6), new double[]{Double.parseDouble(v[0]), Double.parseDouble(v[1]),
                        Double.parseDouble(v[2]), Double.parseDouble(v[3])});
            } catch (RuntimeException e) {
                Evenements.LOGGER.warn("Carte illisible : {}", cle);
            }
        }
        CARTES_MONDE.clear();
        for (String cle : p.stringPropertyNames()) {
            if (cle.startsWith("carte_monde.")) CARTES_MONDE.put(cle.substring(12), p.getProperty(cle));
        }
        CARTES_JEU.clear();
        for (String cle : p.stringPropertyNames()) {
            if (cle.startsWith("carte_jeu.")) CARTES_JEU.put(cle.substring(10), p.getProperty(cle));
        }
        spawnMonde = p.getProperty("spawn_monde", Evenements.MODID + ":arene");
        carteActive = p.getProperty("carte_active", "");
        if (!CARTES.containsKey(carteActive)) carteActive = "";
        for (String n : p.getProperty("organisateurs", "").split(",")) {
            if (!n.isBlank()) ORGANISATEURS.add(n.trim().toLowerCase(Locale.ROOT));
        }
    }

    static void sauver(MinecraftServer serveur) {
        Properties p = new Properties();
        p.setProperty("spawn_x", Double.toString(spawnX));
        p.setProperty("spawn_y", Double.toString(spawnY));
        p.setProperty("spawn_z", Double.toString(spawnZ));
        p.setProperty("spawn_yaw", Float.toString(spawnYaw));
        p.setProperty("organisateurs", String.join(",", ORGANISATEURS));
        p.setProperty("carte_active", carteActive);
        CARTES.forEach((nom, c) -> p.setProperty("carte." + nom, c[0] + "," + c[1] + "," + c[2] + "," + c[3]));
        CARTES_MONDE.forEach((nom, m) -> p.setProperty("carte_monde." + nom, m));
        CARTES_JEU.forEach((nom, jeu) -> p.setProperty("carte_jeu." + nom, jeu));
        p.setProperty("spawn_monde", spawnMonde);
        try {
            Files.createDirectories(dossier(serveur));
            try (var out = Files.newBufferedWriter(dossier(serveur).resolve("reglages.properties"))) {
                p.store(out, "Evenements : point d'apparition du monde d'evenement et organisateurs");
            }
        } catch (IOException e) {
            Evenements.LOGGER.warn("Impossible d'enregistrer les réglages des événements", e);
        }
    }

    static boolean estOrganisateur(ServerPlayer joueur) {
        return ORGANISATEURS.contains(joueur.getScoreboardName().toLowerCase(Locale.ROOT));
    }

    // ---------- Joueurs ----------

    /** Le joueur est-il parti en événement (affaires de survie mises de côté) ? */
    static boolean enEvenement(MinecraftServer serveur, ServerPlayer joueur) {
        return Files.exists(fichierJoueur(serveur, joueur));
    }

    static List<ServerPlayer> participants(MinecraftServer serveur) {
        List<ServerPlayer> liste = new ArrayList<>();
        for (ServerPlayer j : serveur.getPlayerList().getPlayers()) {
            if (Evenements.estMonde(j.level().dimension()) && enEvenement(serveur, j)) liste.add(j);
        }
        return liste;
    }

    private static String nomDimension(ServerPlayer joueur) {
        var d = joueur.level().dimension();
        if (d == Level.NETHER) return "minecraft:the_nether";
        if (d == Level.END) return "minecraft:the_end";
        return "minecraft:overworld";
    }

    /** Met de côté l'inventaire et la position de survie, puis vide l'inventaire. */
    static boolean mettreDeCote(MinecraftServer serveur, ServerPlayer joueur) {
        RegistryOps<Tag> ops = serveur.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        Inventory inv = joueur.getInventory();
        ListTag objets = new ListTag();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;
            var encode = ItemStack.OPTIONAL_CODEC.encodeStart(ops, stack).result();
            if (encode.isEmpty()) {
                // Un objet impossible à enregistrer : on ne vide rien, le joueur garde ses affaires
                joueur.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                        "§cImpossible de mettre ton inventaire de côté (objet « " + stack.getHoverName().getString() + " »). Range-le dans un coffre."));
                return false;
            }
            CompoundTag c = new CompoundTag();
            c.putInt("Slot", i);
            c.put("Item", encode.get());
            objets.add(c);
        }
        CompoundTag racine = new CompoundTag();
        racine.put("Inventaire", objets);
        racine.putString("Dimension", nomDimension(joueur));
        racine.putDouble("X", joueur.getX());
        racine.putDouble("Y", joueur.getY());
        racine.putDouble("Z", joueur.getZ());
        racine.putFloat("Yaw", joueur.getYRot());
        racine.putFloat("Pitch", joueur.getXRot());
        try {
            Path f = fichierJoueur(serveur, joueur);
            Files.createDirectories(f.getParent());
            NbtIo.writeCompressed(racine, f);
        } catch (IOException e) {
            Evenements.LOGGER.error("Sauvegarde de l'inventaire de {} impossible", joueur.getScoreboardName(), e);
            joueur.sendSystemMessage(net.minecraft.network.chat.Component.literal("§cSauvegarde de ton inventaire impossible : tu restes ici."));
            return false;
        }
        inv.clearContent();
        return true;
    }

    /** Rend l'inventaire et renvoie le joueur là où il était. */
    static void rendre(MinecraftServer serveur, ServerPlayer joueur) {
        Path f = fichierJoueur(serveur, joueur);
        if (!Files.exists(f)) return;
        CompoundTag racine;
        try {
            racine = NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap());
        } catch (IOException e) {
            Evenements.LOGGER.error("Lecture de l'inventaire de {} impossible", joueur.getScoreboardName(), e);
            joueur.sendSystemMessage(net.minecraft.network.chat.Component.literal("§cTon inventaire n'a pas pu être relu : préviens Maxence, rien n'est perdu."));
            return;
        }
        RegistryOps<Tag> ops = serveur.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        Inventory inv = joueur.getInventory();
        inv.clearContent();
        for (Tag t : racine.getList("Inventaire").orElse(new ListTag())) {
            if (!(t instanceof CompoundTag c)) continue;
            Tag item = c.get("Item");
            if (item == null) continue;
            ItemStack stack = ItemStack.OPTIONAL_CODEC.parse(ops, item).result().orElse(ItemStack.EMPTY);
            int slot = c.getIntOr("Slot", -1);
            if (slot >= 0 && slot < inv.getContainerSize()) inv.setItem(slot, stack);
        }
        String nom = joueur.getScoreboardName();
        Outils.commande(serveur, String.format(Locale.ROOT, "execute in %s run tp %s %.3f %.3f %.3f %.1f %.1f",
                racine.getStringOr("Dimension", "minecraft:overworld"), nom,
                racine.getDoubleOr("X", 0), racine.getDoubleOr("Y", 100), racine.getDoubleOr("Z", 0),
                racine.getFloatOr("Yaw", 0), racine.getFloatOr("Pitch", 0)));
        try {
            Files.delete(f);
        } catch (IOException e) {
            Evenements.LOGGER.warn("Fichier d'événement de {} non supprimé", nom, e);
        }
    }
}
