package fr.maxence.chantier.client;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.neoforged.fml.loading.FMLPaths;

/** Petits réglages du joueur (config/chantier-client.properties). */
final class ReglagesClient {
    private ReglagesClient() {}

    private static Properties valeurs;

    private static Path fichier() { return FMLPaths.CONFIGDIR.get().resolve("chantier-client.properties"); }

    private static Properties valeurs() {
        if (valeurs != null) return valeurs;
        valeurs = new Properties();
        if (Files.exists(fichier())) {
            try (Reader r = Files.newBufferedReader(fichier(), StandardCharsets.UTF_8)) {
                valeurs.load(r);
            } catch (IOException | RuntimeException ignored) { }
        }
        return valeurs;
    }

    static boolean tutoVu() { return Boolean.parseBoolean(valeurs().getProperty("tutoVu", "false")); }

    /** Taille de la liste à gauche de l'écran, en % (50 à 200). */
    static int tailleListe() { return entier("tailleListe", 100, 50, 200); }

    /** Nombre de lignes de la liste à gauche de l'écran (2 à 15). */
    static int lignesListe() { return entier("lignesListe", 6, 2, 15); }

    static void tailleListe(int v) { ecrire("tailleListe", Math.max(50, Math.min(200, v))); }

    static void lignesListe(int v) { ecrire("lignesListe", Math.max(2, Math.min(15, v))); }

    private static int entier(String cle, int defaut, int min, int max) {
        try { return Math.max(min, Math.min(max, Integer.parseInt(valeurs().getProperty(cle, "" + defaut)))); }
        catch (NumberFormatException e) { return defaut; }
    }

    private static void ecrire(String cle, int v) {
        valeurs().setProperty(cle, String.valueOf(v));
        sauver();
    }

    private static void sauver() {
        try (Writer w = Files.newBufferedWriter(fichier(), StandardCharsets.UTF_8)) {
            valeurs.store(w, "Réglages du mod Chantier");
        } catch (IOException ignored) { }
    }

    static void marquerTutoVu() {
        valeurs().setProperty("tutoVu", "true");
        try (Writer w = Files.newBufferedWriter(fichier(), StandardCharsets.UTF_8)) {
            valeurs.store(w, "Réglages du mod Chantier");
        } catch (IOException ignored) { }
    }
}
