package fr.maxence.pixelpotes.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Couleurs (et image de fond) d'un mod, lues dans assets/&lt;mod&gt;/themes/&lt;nom&gt;.json.
 * Un pack de ressources peut remplacer ce fichier : on change les couleurs sans recoder.
 *
 * Exemple : {"accent":"#f5c542","sur_accent":"#1a1405","fond_image":"evenements:textures/gui/fond_cachecache.png"}
 * Toutes les clés sont facultatives : celles qui manquent gardent la valeur du kit (vert Pixel Potes).
 * Couleurs : "#RRGGBB" (opaque) ou "#AARRGGBB".
 */
public record Theme(int accent, int surAccent, int panneau, int carte, int bord, int texte, int doux, int voile,
                    Identifier fondImage) {

    public static final Theme DEFAUT = new Theme(0xFF5BD16B, 0xFF0B1A0E, 0xD8161922, 0x10FFFFFF, 0x22FFFFFF,
            0xFFFFFFFF, 0xFF8A8F9C, 0x90070A10, null);

    public static Theme charger(String mod, String nom) {
        var id = Identifier.fromNamespaceAndPath(mod, "themes/" + nom + ".json");
        var ressource = Minecraft.getInstance().getResourceManager().getResource(id);
        if (ressource.isEmpty()) return DEFAUT;
        try (var lecteur = ressource.get().openAsReader()) {
            JsonObject o = JsonParser.parseReader(lecteur).getAsJsonObject();
            Theme d = DEFAUT;
            Identifier fond = o.has("fond_image") ? Identifier.tryParse(o.get("fond_image").getAsString()) : null;
            return new Theme(couleur(o, "accent", d.accent), couleur(o, "sur_accent", d.surAccent),
                    couleur(o, "panneau", d.panneau), couleur(o, "carte", d.carte), couleur(o, "bord", d.bord),
                    couleur(o, "texte", d.texte), couleur(o, "doux", d.doux), couleur(o, "voile", d.voile), fond);
        } catch (Exception e) {
            return DEFAUT;
        }
    }

    private static int couleur(JsonObject o, String cle, int defaut) {
        if (!o.has(cle)) return defaut;
        try {
            String s = o.get(cle).getAsString().replace("#", "");
            long v = Long.parseLong(s, 16);
            return s.length() <= 6 ? (int) (0xFF000000L | v) : (int) v;
        } catch (RuntimeException e) {
            return defaut;
        }
    }

    /** Même couleur avec une autre opacité (0 à 255). */
    public static int alpha(int couleur, int a) {
        return (a << 24) | (couleur & 0xFFFFFF);
    }
}
