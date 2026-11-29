package fr.maxence.souvenirs.client;

import com.mojang.blaze3d.platform.NativeImage;
import fr.maxence.pixelpotes.ui.Bouton;
import fr.maxence.pixelpotes.ui.Kit;
import fr.maxence.pixelpotes.ui.Theme;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Choix d'une capture d'écran (maquette SvCaptures) : aperçus en grille, la plus récente en premier. */
public class CapturesScreen extends Screen {
    private static final int L = 410, H = 250, G = 11, COL = 3, LIGNES = 2, CW = 124, CH = 70;
    private static final SimpleDateFormat DATE = new SimpleDateFormat("d MMM 'à' HH:mm", Locale.FRENCH);

    private final Screen parent;
    private final String idSouvenir;
    private List<Path> captures = List.of();
    private int page;
    private Path choisie;
    private Theme theme = Theme.DEFAUT;
    private int x0, y0;

    /** Miniatures (lues en arrière-plan, puis transformées en textures). */
    private final Map<Path, CompletableFuture<BufferedImage>> lectures = new HashMap<>();
    private final Map<Path, Identifier> miniatures = new HashMap<>();
    private final List<Identifier> creees = new ArrayList<>();
    private int numero;

    public CapturesScreen(Screen parent, String idSouvenir) {
        super(Component.literal("Choisir une capture"));
        this.parent = parent;
        this.idSouvenir = idSouvenir;
    }

    private int pages() { return Math.max(1, (captures.size() + COL * LIGNES - 1) / (COL * LIGNES)); }

    @Override
    protected void init() {
        theme = Theme.charger(fr.maxence.souvenirs.Souvenirs.MODID, "souvenirs");
        x0 = (width - L) / 2;
        y0 = (height - H) / 2;
        addRenderableWidget(fr.maxence.pixelpotes.ui.Bouton.fermer(x0, y0, L, theme, this::onClose));
        captures = Photos.captures();
        page = Math.max(0, Math.min(page, pages() - 1));
        if (choisie == null && !captures.isEmpty()) choisie = captures.get(0);
        for (int k = 0; k < COL * LIGNES; k++) {
            int i = page * COL * LIGNES + k;
            if (i >= captures.size()) break;
            Path p = captures.get(i);
            int cx = G + (k % COL) * (CW + 8), cy = 43 + (k / COL) * (CH + 16);
            addRenderableWidget(new Bouton(x0 + cx, y0 + cy, CW, CH, "", Bouton.Genre.CARTE, theme, () -> {
                choisie = p;
                rebuildWidgets();
            })).choisi(p.equals(choisie));
        }
        int lu = Kit.largeur("Utiliser cette capture", 14, true) + 26, lr = Kit.largeur("Retour", 12, true) + 20;
        addRenderableWidget(new Bouton(x0 + L - G - lu, y0 + 219, lu, 22, "Utiliser cette capture", Bouton.Genre.PRINCIPAL, theme, () -> {
            if (choisie == null) return;
            Photos.envoyer(choisie, idSouvenir);
            onClose();
        })).actif(choisie != null);
        addRenderableWidget(new Bouton(x0 + L - G - lu - 5 - lr, y0 + 219, lr, 22, "Retour", Bouton.Genre.SECONDAIRE, theme, this::onClose));
        if (pages() > 1) {
            addRenderableWidget(new Bouton(x0 + G, y0 + 222, 16, 16, "‹", Bouton.Genre.PETIT, theme, () -> { page--; rebuildWidgets(); })).actif(page > 0);
            addRenderableWidget(new Bouton(x0 + G + 60, y0 + 222, 16, 16, "›", Bouton.Genre.PETIT, theme, () -> { page++; rebuildWidgets(); }))
                    .actif(page < pages() - 1);
        }
    }

    /** Texture de la miniature (null tant qu'elle n'est pas prête). */
    private Identifier miniature(Path p) {
        Identifier id = miniatures.get(p);
        if (id != null) return id;
        CompletableFuture<BufferedImage> f = lectures.computeIfAbsent(p, k -> CompletableFuture.supplyAsync(() -> {
            try {
                BufferedImage src = ImageIO.read(k.toFile());
                if (src == null) return null;
                int w = 256, h = 144; // format 16:9 des aperçus
                BufferedImage r = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = r.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(src, 0, 0, w, h, null);
                g.dispose();
                return r;
            } catch (Exception e) {
                return null;
            }
        }));
        if (!f.isDone()) return null;
        BufferedImage img = f.getNow(null);
        if (img == null) return null;
        NativeImage ni = new NativeImage(img.getWidth(), img.getHeight(), true);
        for (int y = 0; y < img.getHeight(); y++) for (int x = 0; x < img.getWidth(); x++) ni.setPixel(x, y, 0xFF000000 | img.getRGB(x, y));
        id = Identifier.fromNamespaceAndPath(fr.maxence.souvenirs.Souvenirs.MODID, "miniature/" + (numero++));
        minecraft.getTextureManager().register(id, new DynamicTexture(() -> "miniature", ni));
        creees.add(id);
        miniatures.put(p, id);
        return id;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        int avant = page;
        page = Math.max(0, Math.min(pages() - 1, page - (int) Math.signum(v)));
        if (avant != page) rebuildWidgets();
        return true;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) { }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        Kit.fond(g, width, height, theme);
        Kit.panneau(g, x0, y0, L, H, theme);
        Kit.separateur(g, x0, y0 + 33, L);
        super.extractRenderState(g, mouseX, mouseY, delta);
        Kit.icone(g, new ItemStack(Items.PAINTING), x0 + G, y0 + 8, theme);
        Kit.ecrire(g, "CHOISIR UNE CAPTURE", 17, true, x0 + 35, y0 + 9, theme.texte());
        int n = captures.size();
        Kit.ecrire(g, n + " capture" + (n > 1 ? "s" : "") + " · la plus récente en premier (F2 pour en prendre une)", 11, false,
                x0 + 35, y0 + 20, theme.doux());
        if (captures.isEmpty()) {
            Kit.ecrireCentre(g, "Aucune capture dans le dossier screenshots : appuie sur F2 en jeu.", 12, false, x0 + L / 2, y0 + 120, theme.doux());
        }
        for (int k = 0; k < COL * LIGNES; k++) {
            int i = page * COL * LIGNES + k;
            if (i >= captures.size()) break;
            Path p = captures.get(i);
            int cx = x0 + G + (k % COL) * (CW + 8), cy = y0 + 43 + (k / COL) * (CH + 16);
            Identifier t = miniature(p);
            if (t != null) {
                g.blit(RenderPipelines.GUI_TEXTURED, t, cx + 2, cy + 2, 0f, 0f, CW - 4, CH - 4, 256, 144, 256, 144);
            } else {
                Kit.ecrireCentre(g, "…", 12, true, cx + CW / 2, cy + CH / 2 - 2, theme.doux());
            }
            Kit.ecrire(g, DATE.format(new Date(Photos.date(p))), 10, false, cx, cy + CH + 4, theme.doux());
        }
        if (pages() > 1) Kit.ecrireCentre(g, (page + 1) + " / " + pages(), 11, true, x0 + G + 38, y0 + 227, theme.doux());
    }

    @Override
    public void removed() {
        super.removed();
        for (Identifier id : creees) minecraft.getTextureManager().release(id);
        creees.clear();
    }

    @Override
    public void onClose() { minecraft.gui.setScreen(parent); }

    @Override
    public boolean isPauseScreen() { return false; }
}
