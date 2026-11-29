package fr.maxence.visage.client;

import fr.maxence.pixelpotes.ui.Bouton;
import fr.maxence.pixelpotes.ui.Kit;
import fr.maxence.pixelpotes.ui.Theme;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** « Ma caméra » (touche N, maquette VsCamera) : aperçu en direct à gauche, allumer et réglages à droite. */
final class ReglagesScreen extends net.minecraft.client.gui.screens.Screen {
    private static final int L = 410, H = 250, G = 11, AP = 150, XD = G + AP + 10, LD = L - G - XD;
    private static final float[] ZOOMS = { 1f, 1.5f, 2f };

    private Theme theme = Theme.DEFAUT;
    private int x0, y0;
    private Bouton allumer, camera, rotation, miroir, zoom, affichage;

    ReglagesScreen() {
        super(Component.literal("Ma caméra"));
    }

    private Bouton carte(String etiquette, int x, int y, int l, Runnable action) {
        return addRenderableWidget(new Bouton(x0 + x, y0 + y, l, 28, "", Bouton.Genre.CARTE, theme, () -> {
            action.run();
            majTextes();
        })).etiquette(etiquette);
    }

    @Override
    protected void init() {
        theme = Theme.charger("visage", "visage");
        x0 = (width - L) / 2;
        y0 = (height - H) / 2;
        addRenderableWidget(fr.maxence.pixelpotes.ui.Bouton.fermer(x0, y0, L, theme, this::onClose));
        Camera.lister();
        allumer = addRenderableWidget(new Bouton(x0 + XD, y0 + 43, LD, 23, "", Bouton.Genre.PRINCIPAL, theme, () -> {
            boolean avant = Camera.allumee();
            Camera.basculer();
            if (avant) VisageClient.eteindre();
            majTextes();
        }));
        int lc = (LD - 5) / 2;
        camera = carte("Caméra", XD, 84, lc, () -> {
            List<String> liste = new ArrayList<>();
            liste.add("");
            liste.addAll(Camera.noms());
            int i = liste.indexOf(Reglages.camera);
            Reglages.camera = liste.get((i + 1) % liste.size());
            Camera.changerDeCamera();
        });
        rotation = carte("Rotation", XD + lc + 5, 84, LD - lc - 5, () -> Reglages.rotation = (Reglages.rotation + 1) % 4);
        miroir = carte("Miroir", XD, 117, lc, () -> Reglages.miroir = !Reglages.miroir);
        zoom = carte("Zoom", XD + lc + 5, 117, LD - lc - 5, () -> {
            int i = 0;
            for (int k = 0; k < ZOOMS.length; k++) if (Math.abs(ZOOMS[k] - Reglages.zoom) < 0.01f) i = k;
            Reglages.zoom = ZOOMS[(i + 1) % ZOOMS.length];
        });
        affichage = carte("Caméras des autres", XD, 161, LD, () -> Reglages.auDessus = !Reglages.auDessus);
        int lt = Kit.largeur("Terminé", 12, true) + 30;
        addRenderableWidget(new Bouton(x0 + L - G - lt, y0 + 219, lt, 21, "Terminé", Bouton.Genre.SECONDAIRE, theme, this::onClose));
        majTextes();
    }

    private void majTextes() {
        allumer.texte(Camera.allumee() ? "Éteindre la caméra" : "Allumer la caméra");
        camera.texte(Reglages.camera.isEmpty() ? "Par défaut" : Reglages.camera);
        rotation.texte(Reglages.rotation * 90 + "°");
        miroir.texte(Reglages.miroir ? "Oui" : "Non");
        miroir.choisi(Reglages.miroir);
        zoom.texte("× " + (Reglages.zoom == 1.5f ? "1,5" : Integer.toString(Math.round(Reglages.zoom))));
        affichage.texte(Reglages.auDessus ? "Au-dessus de la tête" : "Sur la tête");
    }

    @Override
    public void tick() {
        // Le texte suit l'état réel (caméra introuvable, éteinte ailleurs…)
        majTextes();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) { }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        Kit.fond(g, width, height, theme);
        Kit.panneau(g, x0, y0, L, H, theme);
        Kit.separateur(g, x0, y0 + 33, L);
        // Aperçu
        int px = x0 + G, py = y0 + 43;
        boolean allumee = Camera.allumee();
        Identifier moi = minecraft.player == null ? null : Textures.active(minecraft.player.getId());
        Kit.plein(g, px, py, AP, AP, 0xFF000000);
        if (moi != null && allumee) {
            g.blit(RenderPipelines.GUI_TEXTURED, moi, px, py, 0f, 0f, AP, AP, Camera.TAILLE, Camera.TAILLE, Camera.TAILLE, Camera.TAILLE);
        }
        Kit.contour(g, px, py, AP, AP, allumee ? Theme.alpha(theme.accent(), 128) : 0x26FFFFFF);
        super.extractRenderState(g, mouseX, mouseY, delta);
        if (moi == null || !allumee) {
            Kit.ecrireCentre(g, allumee ? "Démarrage…" : "Éteinte", 13, true, px + AP / 2, py + AP / 2 - 3, theme.doux());
        } else {
            String t = "EN DIRECT";
            int l = Kit.largeur(t, 10, true) + 15;
            Kit.plein(g, px + 6, py + 6, l, 12, 0x8C000000);
            Kit.rond(g, px + 10, py + 10, 4, 0xFFFF4060);
            Kit.ecrire(g, t, 10, true, px + 17, py + 10, theme.texte());
        }
        Kit.ecrireCentre(g, "C'est ce que voient tes potes.", 11, false, px + AP / 2, py + AP + 6, theme.doux());
        // En-tête et sections
        Kit.icone(g, new ItemStack(Items.SPYGLASS), x0 + G, y0 + 8, theme);
        Kit.ecrire(g, "MA CAMÉRA", 17, true, x0 + 35, y0 + 9, theme.texte());
        Kit.ecrire(g, "Ta webcam sur la tête de ton perso · touche N", 11, false, x0 + 35, y0 + 20, theme.doux());
        Kit.section(g, "RÉGLAGES", x0 + XD, y0 + 75, theme);
        Kit.section(g, "LES AUTRES", x0 + XD, y0 + 152, theme);
    }

    @Override
    public void removed() {
        Reglages.sauver();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
