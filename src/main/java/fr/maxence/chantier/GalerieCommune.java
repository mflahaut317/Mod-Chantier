package fr.maxence.chantier;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Galerie commune : projets partagés par les joueurs (nom, auteur, liste de matériaux, vue du dessus).
 * Les fichiers de schéma restent chez les joueurs. Sauvegardé dans config/chantier-galerie.json.
 */
public final class GalerieCommune {
    private GalerieCommune() {}

    private static final int MAX_ENTREES = 300;
    private static final Gson GSON = new GsonBuilder().create();

    private static final class Projet {
        String id;
        String nom;
        String auteur;
        String description;
        int largeur;
        int hauteur;
        String apercu; // base64 du RGB compressé (Images.compresser)
        String volume; // base64 des blocs compressés (aperçu 3D de la fiche), peut manquer
        Map<String, Integer> lignes = new LinkedHashMap<>();
    }

    private static final class Fichier {
        List<Projet> projets = new ArrayList<>();
    }

    private static final List<Projet> PROJETS = new ArrayList<>();

    /** Ajoute (ou remplace, même nom + même auteur) un projet partagé. @return message pour le joueur */
    // ---------- Plans complets (pour l'hologramme), dans config/chantier-galerie/<id>.bin ----------

    private static final java.util.Map<java.util.UUID, java.io.ByteArrayOutputStream> RECEPTION = new java.util.HashMap<>();
    private static final java.util.Map<java.util.UUID, byte[]> PLANS_RECUS = new java.util.HashMap<>();

    private static Path fichierPlan(String id) {
        return FMLPaths.CONFIGDIR.get().resolve("chantier-galerie").resolve(id + ".bin");
    }

    static void recevoirPlan(GaleriePlanPayload paquet, net.neoforged.neoforge.network.handling.IPayloadContext contexte) {
        if (!(contexte.player() instanceof ServerPlayer joueur)) return;
        java.util.UUID id = joueur.getUUID();
        java.io.ByteArrayOutputStream tampon = paquet.morceau() == 0 ? new java.io.ByteArrayOutputStream() : RECEPTION.get(id);
        if (tampon == null) return;
        RECEPTION.put(id, tampon);
        tampon.writeBytes(paquet.donnees());
        if (tampon.size() > 6_000_000) { RECEPTION.remove(id); return; }
        if (paquet.morceau() < paquet.total() - 1) return;
        RECEPTION.remove(id);
        PLANS_RECUS.put(id, tampon.toByteArray());
    }

    /** Le plan complet que ce joueur vient d'envoyer (une seule fois), ou null. */
    static byte[] planRecu(ServerPlayer joueur) {
        return PLANS_RECUS.remove(joueur.getUUID());
    }

    /**
     * Blocs compressés pour l'hologramme : le plan complet s'il a été envoyé au partage,
     * sinon l'aperçu 3D s'il est assez petit pour être bloc pour bloc (16 de côté), sinon null.
     */
    static byte[] planPourHologramme(String id) {
        try {
            if (java.nio.file.Files.exists(fichierPlan(id))) return java.nio.file.Files.readAllBytes(fichierPlan(id));
        } catch (java.io.IOException ignored) { }
        byte[] v = volume(id);
        int[] dims = {0};
        if (v.length > 0 && HoloServeur.Grille.parcourir(v, (x, y, z, sx, sz, b) -> dims[0] = Math.max(dims[0], Math.max(Math.max(x, y), z) + 1))
                && dims[0] > 0 && dims[0] <= 16) return v;
        return null;
    }

    static String partager(ServerPlayer joueur, GaleriePayload.Entree e, byte[] volume, byte[] plan) {
        if (e.largeur() > 0 && Images.decompresser(e.apercu(), e.largeur() * e.hauteur() * 3) == null) {
            return "Aperçu invalide.";
        }
        Projet p = new Projet();
        p.id = UUID.randomUUID().toString();
        p.nom = e.nom().isBlank() ? "Sans nom" : e.nom().strip();
        if (p.nom.length() > 60) p.nom = p.nom.substring(0, 60);
        p.auteur = joueur.getGameProfile().name();
        p.description = nettoyer(e.description(), 250);
        p.largeur = e.largeur();
        p.hauteur = e.hauteur();
        p.apercu = Base64.getEncoder().encodeToString(e.apercu());
        if (volume != null && volume.length > 0 && volume.length <= 40_000) p.volume = Base64.getEncoder().encodeToString(volume);
        for (EtatPayload.Ligne l : e.lignes()) {
            Identifier id = Identifier.tryParse(l.item());
            if (id != null && l.requis() > 0 && BuiltInRegistries.ITEM.containsKey(id)) p.lignes.merge(id.toString(), l.requis(), Integer::sum);
        }
        if (p.lignes.isEmpty()) return "Ce schéma ne contient aucun objet reconnu.";
        PROJETS.removeIf(x -> {
            boolean meme = x.nom.equalsIgnoreCase(p.nom) && x.auteur.equals(p.auteur);
            if (meme) try { java.nio.file.Files.deleteIfExists(fichierPlan(x.id)); } catch (java.io.IOException ignored) { }
            return meme;
        });
        if (PROJETS.size() >= MAX_ENTREES) return "La galerie est pleine (" + MAX_ENTREES + " projets).";
        PROJETS.add(0, p);
        sauver();
        if (plan != null && plan.length > 0) {
            try {
                java.nio.file.Files.createDirectories(fichierPlan(p.id).getParent());
                java.nio.file.Files.write(fichierPlan(p.id), plan);
            } catch (java.io.IOException ignored) { }
        }
        return "« " + p.nom + " » partagé dans la galerie commune.";
    }

    /** Remplace l'aperçu d'un projet par une image envoyée par un joueur. */
    static String definirImage(ImagePayload image) {
        if (Images.decompresser(image.image(), image.largeur() * image.hauteur() * 3) == null) return "Image invalide.";
        for (Projet p : PROJETS) {
            if (!p.id.equals(image.id())) continue;
            p.largeur = image.largeur();
            p.hauteur = image.hauteur();
            p.apercu = Base64.getEncoder().encodeToString(image.image());
            sauver();
            return "Image de « " + p.nom + " » mise à jour.";
        }
        return "Ce projet n'est plus dans la galerie.";
    }

    /** Change le nom et la description d'un projet. */
    static String modifier(String id, String nom, String description) {
        for (Projet p : PROJETS) {
            if (!p.id.equals(id)) continue;
            String n = nettoyer(nom, 60);
            if (!n.isEmpty()) p.nom = n;
            p.description = nettoyer(description, 250);
            sauver();
            return "« " + p.nom + " » mis à jour.";
        }
        return "Ce projet n'est plus dans la galerie.";
    }

    private static String nettoyer(String texte, int max) {
        String t = texte == null ? "" : texte.replaceAll("[\\r\\n\\t]+", " ").strip();
        return t.length() > max ? t.substring(0, max) : t;
    }

    /** Blocs compressés d'un projet (tableau vide s'il n'en a pas). */
    static byte[] volume(String id) {
        for (Projet p : PROJETS) {
            if (!p.id.equals(id)) continue;
            if (p.volume == null) return new byte[0];
            try { return Base64.getDecoder().decode(p.volume); } catch (IllegalArgumentException e) { return new byte[0]; }
        }
        return new byte[0];
    }

    static boolean supprimer(String id) {
        boolean retire = PROJETS.removeIf(p -> p.id.equals(id));
        try { java.nio.file.Files.deleteIfExists(fichierPlan(id)); } catch (java.io.IOException ignored) { }
        if (retire) sauver();
        return retire;
    }

    /** Nom et liste d'un projet, pour l'utiliser comme liste de chantier (null si introuvable). */
    static Map.Entry<String, Map<Item, Integer>> liste(String id) {
        for (Projet p : PROJETS) {
            if (!p.id.equals(id)) continue;
            Map<Item, Integer> m = new LinkedHashMap<>();
            for (Map.Entry<String, Integer> e : p.lignes.entrySet()) {
                Identifier i = Identifier.tryParse(e.getKey());
                if (i != null && BuiltInRegistries.ITEM.containsKey(i)) m.put(BuiltInRegistries.ITEM.getValue(i), e.getValue());
            }
            return Map.entry(p.nom, m);
        }
        return null;
    }

    static void envoyerA(ServerPlayer joueur) {
        if (!joueur.connection.hasChannel(GaleriePayload.TYPE)) return;
        List<GaleriePayload.Entree> entrees = new ArrayList<>();
        for (Projet p : PROJETS) {
            List<EtatPayload.Ligne> lignes = new ArrayList<>();
            for (Map.Entry<String, Integer> e : p.lignes.entrySet()) lignes.add(new EtatPayload.Ligne(e.getKey(), e.getValue(), 0));
            byte[] apercu;
            try { apercu = Base64.getDecoder().decode(p.apercu == null ? "" : p.apercu); } catch (IllegalArgumentException ex) { apercu = new byte[0]; }
            boolean ok = p.largeur > 0 && Images.decompresser(apercu, p.largeur * p.hauteur * 3) != null;
            entrees.add(new GaleriePayload.Entree(p.id, p.nom, p.auteur, p.description == null ? "" : p.description, ok ? p.largeur : 0, ok ? p.hauteur : 0,
                    ok ? apercu : new byte[0], lignes));
        }
        PacketDistributor.sendToPlayer(joueur, new GaleriePayload(entrees));
    }

    static void charger() {
        PROJETS.clear();
        Path f = fichier();
        if (!Files.exists(f)) return;
        try {
            Fichier lu = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), Fichier.class);
            if (lu != null && lu.projets != null) {
                for (Projet p : lu.projets) if (p != null && p.id != null && p.lignes != null) PROJETS.add(p);
            }
        } catch (IOException | RuntimeException e) {
            Chantier.LOGGER.error("[Chantier] Lecture de chantier-galerie.json impossible", e);
        }
    }

    private static void sauver() {
        Fichier f = new Fichier();
        f.projets.addAll(PROJETS);
        try {
            Files.writeString(fichier(), GSON.toJson(f), StandardCharsets.UTF_8);
        } catch (IOException e) {
            Chantier.LOGGER.error("[Chantier] Écriture de chantier-galerie.json impossible", e);
        }
    }

    private static Path fichier() { return FMLPaths.CONFIGDIR.get().resolve("chantier-galerie.json"); }
}
