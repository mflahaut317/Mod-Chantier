package fr.maxence.chantier.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

/**
 * Petites scènes isométriques avec les vraies textures de blocs, pour illustrer le tutoriel.
 * On ajoute des cubes puis dessiner() les trace de l'arrière vers l'avant.
 */
final class Scene {
    /** Un cube : textures (dessus, côtés) ou couleur unie, teinte, transparence, contour. */
    private record Cube(int x, int y, int z, Identifier dessus, Identifier cote, int couleur, int teinte,
                        int alpha, int contour) {}

    private final List<Cube> cubes = new ArrayList<>();
    private List<Cube> tries; // ordre de dessin, calculé une fois

    static Identifier tex(String nom) { return Identifier.withDefaultNamespace("textures/block/" + nom + ".png"); }

    static final Identifier HERBE_DESSUS = tex("grass_block_top");
    static final Identifier HERBE_COTE = tex("grass_block_side");
    static final Identifier TERRE = tex("dirt");
    static final Identifier PLANCHES = tex("oak_planks");
    static final Identifier BUCHE = tex("oak_log");
    static final Identifier BUCHE_DESSUS = tex("oak_log_top");
    static final Identifier PAVES = tex("cobblestone");
    static final Identifier BRIQUES = tex("stone_bricks");
    static final Identifier PIERRE = tex("stone");

    static final int VERT_HERBE = 0xFF7CBD6B;
    static final int BLEU_FANTOME = 0xFF8FB8F0;
    static final int ROUGE = 0xFFFF4040;

    /** Bloc plein et normal. */
    Scene bloc(int x, int y, int z, Identifier dessus, Identifier cote) {
        cubes.add(new Cube(x, y, z, dessus, cote, 0, 0xFFFFFFFF, 255, 0));
        return this;
    }

    Scene bloc(int x, int y, int z, Identifier texture) { return bloc(x, y, z, texture, texture); }

    /** Bloc d'herbe (dessus teinté en vert). */
    Scene herbe(int x, int y, int z) {
        cubes.add(new Cube(x, y, z, HERBE_DESSUS, HERBE_COTE, 0, VERT_HERBE, 255, 0));
        return this;
    }

    /** Fantôme bleuté transparent avec contour : bloc encore à poser. */
    Scene fantome(int x, int y, int z, Identifier texture) {
        cubes.add(new Cube(x, y, z, texture, texture, 0, BLEU_FANTOME, 120, 0xFF5A8FE0));
        return this;
    }

    /** Bloc mal posé : texture normale avec contour rouge. */
    Scene faux(int x, int y, int z, Identifier texture) {
        cubes.add(new Cube(x, y, z, texture, texture, 0, 0xFFFFB0B0, 255, ROUGE));
        return this;
    }

    /** Cube de couleur unie (coffre, etc.). */
    Scene uni(int x, int y, int z, int couleur, int contour) {
        cubes.add(new Cube(x, y, z, null, null, couleur, 0xFFFFFFFF, 255, contour));
        return this;
    }

    /** Fantôme coloré sans texture (couche à venir). */
    Scene vide(int x, int y, int z, int contour) {
        cubes.add(new Cube(x, y, z, null, null, 0xFFB8D4F8, 0xFFFFFFFF, 40, contour));
        return this;
    }

    /** Îlot d'herbe de l x p, avec une couche de terre dessous. */
    Scene ilot(int l, int p) {
        for (int x = 0; x < l; x++) for (int z = 0; z < p; z++) {
            bloc(x, -2, z, TERRE);
            herbe(x, -1, z);
        }
        return this;
    }

    // ---------- Scène depuis un vrai schéma ----------

    /** Cubes visibles d'une grille (les cases entourées de blocs sont sautées), vue tournée de quarts de tour. */
    static Scene depuis(Volume.Grille g, int rotation) {
        Scene s = new Scene();
        int n = 0;
        for (int y = 0; y < g.sy(); y++) for (int z = 0; z < g.sz(); z++) for (int x = 0; x < g.sx(); x++) {
            int v = g.bloc(x, y, z);
            if (v == 0 || g.palette()[v] == null) continue;
            int rx, rz;
            switch (rotation & 3) {
                case 1 -> { rx = g.sz() - 1 - z; rz = x; }
                case 2 -> { rx = g.sx() - 1 - x; rz = g.sz() - 1 - z; }
                case 3 -> { rx = z; rz = g.sx() - 1 - x; }
                default -> { rx = x; rz = z; }
            }
            // On ne voit que le dessus, la face sud et la face est : caché si ces trois voisins sont pleins
            if (plein(g, rotation, rx, y + 1, rz) && plein(g, rotation, rx + 1, y, rz) && plein(g, rotation, rx, y, rz + 1)) continue;
            s.blocReel(rx, y, rz, g.palette()[v]);
            if (++n >= 12_000) return s;
        }
        return s;
    }

    static final int CONTOUR_PLAN = 0xFFBEE1FF;
    static final int CONTOUR_COUCHE = 0xFFFFAA6E;

    /**
     * Maquette 3D du chantier : blocs posés avec leur vraie texture, blocs à poser en verre bleuté.
     * couche >= 0 : seulement jusqu'à cette couche (la couche elle-même en orange) ; construit : sans les blocs à poser.
     * Les gros plans sont réduits (un cube = plusieurs blocs) pour rester fluides.
     */
    static Scene depuisPlan(LecteurLitematic.Plan plan, java.util.BitSet faits, int rotation, int couche, boolean construit) {
        Scene s = new Scene();
        if (plan == null || plan.n == 0) return s;
        int grand = Math.max(plan.sx, Math.max(plan.sy, plan.sz));
        int pas = Math.max(1, (grand + 63) / 64);
        int sx = (plan.sx + pas - 1) / pas, sy = (plan.sy + pas - 1) / pas, sz = (plan.sz + pas - 1) / pas;
        // case -> 0 vide, 1 à poser, 2 posé, 3 à poser sur la couche choisie (+ index du bloc)
        byte[] etat = new byte[sx * sy * sz];
        int[] bloc = new int[sx * sy * sz];
        for (int i = 0; i < plan.n; i++) {
            int y = plan.pos[i * 3 + 1];
            if (couche >= 0 && y > couche) continue;
            boolean fait = faits.get(i);
            if (construit && !fait) continue;
            int c = plan.pos[i * 3] / pas + (plan.pos[i * 3 + 2] / pas) * sx + (y / pas) * sx * sz;
            byte e = fait ? (byte) 2 : (couche >= 0 && y == couche) ? (byte) 3 : (byte) 1;
            if (etat[c] == 0 || e == 2) { etat[c] = e; bloc[c] = i; }
        }
        int n = 0;
        for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) {
            int c = x + z * sx + y * sx * sz;
            if (etat[c] == 0) continue;
            int rx, rz;
            switch (rotation & 3) {
                case 1 -> { rx = sz - 1 - z; rz = x; }
                case 2 -> { rx = sx - 1 - x; rz = sz - 1 - z; }
                case 3 -> { rx = z; rz = sx - 1 - x; }
                default -> { rx = x; rz = z; }
            }
            if (etat[c] == 2 && pleinPlan(etat, sx, sy, sz, rotation, rx, y + 1, rz)
                    && pleinPlan(etat, sx, sy, sz, rotation, rx + 1, y, rz) && pleinPlan(etat, sx, sy, sz, rotation, rx, y, rz + 1)) continue;
            if (etat[c] == 2) s.blocReel(rx, y, rz, plan.blocs[bloc[c]]);
            else s.vide(rx, y, rz, etat[c] == 3 ? CONTOUR_COUCHE : CONTOUR_PLAN);
            if (++n >= 14_000) return s;
        }
        return s;
    }

    /** Case posée (opaque), en coordonnées tournées. */
    private static boolean pleinPlan(byte[] etat, int sx, int sy, int sz, int rotation, int rx, int y, int rz) {
        int x, z;
        switch (rotation & 3) {
            case 1 -> { x = rz; z = sz - 1 - rx; }
            case 2 -> { x = sx - 1 - rx; z = sz - 1 - rz; }
            case 3 -> { x = sx - 1 - rz; z = rx; }
            default -> { x = rx; z = rz; }
        }
        if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) return false;
        return etat[x + z * sx + y * sx * sz] == 2;
    }

    boolean vide() { return cubes.isEmpty(); }

    /** Case pleine, en coordonnées tournées (inverse de la rotation de depuis()). */
    private static boolean plein(Volume.Grille g, int rotation, int rx, int y, int rz) {
        int x, z;
        switch (rotation & 3) {
            case 1 -> { x = rz; z = g.sz() - 1 - rx; }
            case 2 -> { x = g.sx() - 1 - rx; z = g.sz() - 1 - rz; }
            case 3 -> { x = g.sx() - 1 - rz; z = rx; }
            default -> { x = rx; z = rz; }
        }
        return g.bloc(x, y, z) != 0;
    }

    /** Bloc du jeu avec sa texture si on la trouve, sinon sa couleur de carte. */
    Scene blocReel(int x, int y, int z, net.minecraft.world.level.block.Block b) {
        Identifier[] t = textures(b);
        String nom = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath();
        int teinte = nom.equals("grass_block") || nom.endsWith("leaves") || nom.equals("vine") ? VERT_HERBE : 0xFFFFFFFF;
        if (t != null) {
            cubes.add(new Cube(x, y, z, t[0], t[1], 0, teinte, 255, 0));
        } else {
            int c = b.defaultMapColor().col;
            cubes.add(new Cube(x, y, z, null, null, 0xFF000000 | (c == 0 ? 0xC8DCFF : c), 0xFFFFFFFF, 255, 0));
        }
        return this;
    }

    private static final java.util.Map<net.minecraft.world.level.block.Block, Identifier[]> TEXTURES = new java.util.HashMap<>();
    private static final java.util.Map<Identifier, Boolean> EXISTE = new java.util.HashMap<>();
    private static final String[] BOIS = {"oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry",
            "bamboo", "crimson", "warped", "pale_oak"};
    private static final String[] SUFFIXES = {"_stairs", "_slab", "_wall_hanging_sign", "_hanging_sign", "_wall_sign",
            "_sign", "_fence_gate", "_fence", "_pressure_plate", "_button", "_wall"};

    private static boolean existe(Identifier id) {
        return EXISTE.computeIfAbsent(id, k -> net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(k).isPresent());
    }

    /** {dessus, côté} ou null. Devine le nom de la texture à partir du nom du bloc. */
    private static Identifier[] textures(net.minecraft.world.level.block.Block b) {
        if (TEXTURES.containsKey(b)) return TEXTURES.get(b);
        Identifier cle = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b);
        String ns = cle.getNamespace(), nom = cle.getPath();
        String base = nom.replace("_wood", "_log");
        for (String suffixe : SUFFIXES) {
            if (base.endsWith(suffixe)) { base = base.substring(0, base.length() - suffixe.length()); break; }
        }
        if (base.endsWith("brick")) base += "s";
        for (String bois : BOIS) if (base.equals(bois)) base = bois + "_planks";
        if (base.equals("smooth_sandstone")) base = "sandstone_top";
        if (base.equals("smooth_quartz") || base.equals("quartz")) base = "quartz_block_side";
        if (base.equals("smooth_stone_slab")) base = "smooth_stone";
        if (nom.equals("grass_block")) {
            Identifier[] herbe = {HERBE_DESSUS, HERBE_COTE};
            TEXTURES.put(b, herbe);
            return herbe;
        }
        Identifier cote = premier(ns, base, base + "_side", base + "_front", nom);
        Identifier dessus = premier(ns, base + "_top", nom + "_top", base, nom);
        Identifier[] r = cote == null && dessus == null ? null
                : new Identifier[]{dessus != null ? dessus : cote, cote != null ? cote : dessus};
        TEXTURES.put(b, r);
        return r;
    }

    private static Identifier premier(String ns, String... noms) {
        for (String n : noms) {
            Identifier id = Identifier.fromNamespaceAndPath(ns, "textures/block/" + n + ".png");
            if (existe(id)) return id;
        }
        return null;
    }

    /** Position à l'écran du sommet du dessus du cube (x, y, z). a = demi-largeur d'un cube. */
    private static float ex(float ox, float a, Cube c) { return ox + (c.x() - c.z()) * a; }

    private static float ey(float oy, float a, Cube c) { return oy + (c.x() + c.z()) * a / 2f - c.y() * a; }

    /** Dessine la scène : (ox, oy) = sommet du bloc 0,0,0 ; a = demi-largeur d'un cube en pixels. */
    void dessiner(GuiGraphicsExtractor g, float ox, float oy, float a) {
        if (tries == null || tries.size() != cubes.size()) {
            tries = new ArrayList<>(cubes);
            tries.sort(Comparator.comparingInt((Cube c) -> c.x() + c.z()).thenComparingInt(Cube::y));
        }
        float k = a / 16f;
        for (Cube c : tries) {
            float sx = ex(ox, a, c), sy = ey(oy, a, c);
            // Côté gauche (face sud), côté droit (face est), puis dessus
            face(g, c, new Matrix3x2f(k, k / 2, 0, k, sx - a, sy + a / 2), c.cote(), 0.72f);
            face(g, c, new Matrix3x2f(k, -k / 2, 0, k, sx, sy + a), c.cote(), 0.55f);
            face(g, c, new Matrix3x2f(k, k / 2, -k, k / 2, sx, sy), c.dessus(), 1.0f);
        }
    }

    /** Dessine la scène centrée dans une boîte, à la plus grande taille possible (aMax au plus). */
    void dessinerCentre(GuiGraphicsExtractor g, int x, int y, int l, int h, float aMax) {
        if (cubes.isEmpty()) return;
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (Cube c : cubes) { // étendue pour a = 1, origine 0,0
            float sx = ex(0, 1, c), sy = ey(0, 1, c);
            minX = Math.min(minX, sx - 1); maxX = Math.max(maxX, sx + 1);
            minY = Math.min(minY, sy); maxY = Math.max(maxY, sy + 2);
        }
        float a = Math.min(aMax, Math.min((l - 8) / (maxX - minX), (h - 8) / (maxY - minY)));
        float ox = x + l / 2f - (minX + maxX) / 2f * a;
        float oy = y + h / 2f - (minY + maxY) / 2f * a;
        dessiner(g, ox, oy, a);
    }

    private static void face(GuiGraphicsExtractor g, Cube c, Matrix3x2f m, Identifier texture, float lumiere) {
        g.pose().pushMatrix();
        g.pose().mul(m);
        if (texture != null) {
            int teinte = (c.alpha() << 24) | ombre(c.teinte(), lumiere);
            // Les côtés de l'herbe ne sont pas teintés
            if (texture == HERBE_COTE) teinte = (c.alpha() << 24) | ombre(0xFFFFFFFF, lumiere);
            g.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 0f, 0f, 16, 16, 16, 16, teinte);
        } else {
            g.fill(0, 0, 16, 16, (c.alpha() << 24) | ombre(c.couleur(), lumiere));
        }
        if (c.contour() != 0) {
            int t = c.contour();
            g.fill(0, 0, 16, 1, t);
            g.fill(0, 15, 16, 16, t);
            g.fill(0, 0, 1, 16, t);
            g.fill(15, 0, 16, 16, t);
        }
        g.pose().popMatrix();
    }

    private static int ombre(int rgb, float f) {
        int r = (int) (((rgb >> 16) & 255) * f), v = (int) (((rgb >> 8) & 255) * f), b = (int) ((rgb & 255) * f);
        return (r << 16) | (v << 8) | b;
    }

    // ---------- Rendu en image (une seule fois), pour la galerie ----------

    /** Image ARGB de la scène. */
    record Image(int largeur, int hauteur, int[] pixels) {}

    private static final java.util.Map<Identifier, int[]> PIXELS = new java.util.HashMap<>();

    /** Les 16 x 16 pixels d'une texture de bloc (première image si elle est animée), ou null. */
    private static int[] pixels(Identifier id) {
        return PIXELS.computeIfAbsent(id, k -> {
            var res = net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(k);
            if (res.isEmpty()) return null;
            try (java.io.InputStream in = res.get().open();
                 com.mojang.blaze3d.platform.NativeImage img = com.mojang.blaze3d.platform.NativeImage.read(in)) {
                int cote = img.getWidth();
                int[] p = new int[256];
                for (int v = 0; v < 16; v++) for (int u = 0; u < 16; u++) p[u + v * 16] = img.getPixel(u * cote / 16, v * cote / 16);
                return p;
            } catch (java.io.IOException | RuntimeException e) {
                return null;
            }
        });
    }

    /**
     * Dessine toute la scène dans une image d'au plus « taille » pixels de côté (rendu logiciel) :
     * calculée une fois, puis affichée comme une simple image, quel que soit le nombre de blocs.
     */
    Image rendre(int taille) {
        if (cubes.isEmpty()) return null;
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (Cube c : cubes) {
            float sx = ex(0, 1, c), sy = ey(0, 1, c);
            minX = Math.min(minX, sx - 1); maxX = Math.max(maxX, sx + 1);
            minY = Math.min(minY, sy); maxY = Math.max(maxY, sy + 2);
        }
        float a = Math.min(8f, (taille - 2) / Math.max(maxX - minX, maxY - minY));
        int w = (int) Math.ceil((maxX - minX) * a) + 2, h = (int) Math.ceil((maxY - minY) * a) + 2;
        int[] img = new int[w * h];
        float ox = -minX * a + 1, oy = -minY * a + 1;
        if (tries == null || tries.size() != cubes.size()) {
            tries = new ArrayList<>(cubes);
            tries.sort(Comparator.comparingInt((Cube c) -> c.x() + c.z()).thenComparingInt(Cube::y));
        }
        float k = a / 16f;
        for (Cube c : tries) {
            float sx = ex(ox, a, c), sy = ey(oy, a, c);
            remplir(img, w, h, c, c.cote(), sx - a, sy + a / 2, k, k / 2, 0, k, 0.72f);
            remplir(img, w, h, c, c.cote(), sx, sy + a, k, -k / 2, 0, k, 0.55f);
            remplir(img, w, h, c, c.dessus(), sx, sy, k, k / 2, -k, k / 2, 1.0f);
        }
        return new Image(w, h, img);
    }

    /** Remplit une face : origine (x0, y0), axes U (ux, uy) et V (vx, vy) pour une unité de texture. */
    private static void remplir(int[] img, int w, int h, Cube c, Identifier texture, float x0, float y0,
                                float ux, float uy, float vx, float vy, float lumiere) {
        float det = ux * vy - vx * uy;
        if (Math.abs(det) < 1e-6f) return;
        float[] xs = {x0, x0 + 16 * ux, x0 + 16 * vx, x0 + 16 * (ux + vx)};
        float[] ys = {y0, y0 + 16 * uy, y0 + 16 * vy, y0 + 16 * (uy + vy)};
        int ax = (int) Math.floor(Math.min(Math.min(xs[0], xs[1]), Math.min(xs[2], xs[3])));
        int bx = (int) Math.ceil(Math.max(Math.max(xs[0], xs[1]), Math.max(xs[2], xs[3])));
        int ay = (int) Math.floor(Math.min(Math.min(ys[0], ys[1]), Math.min(ys[2], ys[3])));
        int by = (int) Math.ceil(Math.max(Math.max(ys[0], ys[1]), Math.max(ys[2], ys[3])));
        int[] tex = texture == null ? null : pixels(texture);
        int teinte = texture == HERBE_COTE ? 0xFFFFFFFF : c.teinte();
        for (int py = Math.max(0, ay); py < Math.min(h, by); py++) {
            for (int px = Math.max(0, ax); px < Math.min(w, bx); px++) {
                float dx = px + 0.5f - x0, dy = py + 0.5f - y0;
                float u = (dx * vy - vx * dy) / det, v = (ux * dy - dx * uy) / det;
                if (u < 0 || v < 0 || u >= 16 || v >= 16) continue;
                int couleur;
                if (tex != null) {
                    couleur = tex[(int) u + (int) v * 16];
                    if ((couleur >>> 24) < 128) continue; // pixel transparent (verre, feuilles)
                    couleur = multiplier(couleur, teinte);
                } else {
                    couleur = texture == null ? c.couleur() : 0xFFFF00FF;
                }
                boolean bord = c.contour() != 0 && (u < 1 || v < 1 || u >= 15 || v >= 15);
                if (bord) couleur = c.contour();
                couleur = 0xFF000000 | ombre(couleur, lumiere);
                int i = px + py * w;
                // le contour des blocs à poser reste net (presque opaque), leur verre est transparent
                int alpha = bord ? Math.max(c.alpha(), 220) : c.alpha();
                img[i] = alpha >= 255 ? couleur : melanger(img[i], couleur, alpha);
            }
        }
    }

    private static int multiplier(int a, int b) {
        int r = ((a >> 16) & 255) * ((b >> 16) & 255) / 255;
        int v = ((a >> 8) & 255) * ((b >> 8) & 255) / 255;
        int bl = (a & 255) * (b & 255) / 255;
        return 0xFF000000 | (r << 16) | (v << 8) | bl;
    }

    /** Pose une couleur transparente sur un pixel (qui peut lui-même être transparent). */
    private static int melanger(int fond, int c, int alpha) {
        int fa = fond >>> 24;
        if (fa == 0) return (alpha << 24) | (c & 0xFFFFFF);
        int sortie = alpha + fa * (255 - alpha) / 255;
        if (sortie == 0) return 0;
        int r = (((c >> 16) & 255) * alpha + ((fond >> 16) & 255) * fa * (255 - alpha) / 255) / sortie;
        int v = (((c >> 8) & 255) * alpha + ((fond >> 8) & 255) * fa * (255 - alpha) / 255) / sortie;
        int b = ((c & 255) * alpha + (fond & 255) * fa * (255 - alpha) / 255) / sortie;
        return (sortie << 24) | (Math.min(255, r) << 16) | (Math.min(255, v) << 8) | Math.min(255, b);
    }
}
