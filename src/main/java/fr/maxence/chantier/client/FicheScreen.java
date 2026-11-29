package fr.maxence.chantier.client;

import fr.maxence.pixelpotes.ui.Bouton;
import fr.maxence.pixelpotes.ui.Kit;
import fr.maxence.pixelpotes.ui.Theme;
import java.util.function.BiConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Fiche d'un schéma de la galerie (maquette ChFiche) : intitulé + description, avec l'aperçu de la carte. */
public class FicheScreen extends Screen {
    private static final int W = 280, H = 151, P = 11, LG = 175, XD = P + LG + 8, LD = W - P - XD;

    private final Screen parent;
    private final String titreEcran;
    private final String libelleValider;
    private final BiConsumer<String, String> valider;
    private String nom;
    private String description;
    private Scene scene;
    private String sous = "";
    private Theme theme = Theme.DEFAUT;
    private int x0, y0;
    private final ApercuGalerie apercu = new ApercuGalerie();
    private Bouton boutonValider;

    public FicheScreen(Screen parent, String titre, String nom, String description, String libelleValider,
                       BiConsumer<String, String> valider) {
        super(Component.literal(titre));
        this.parent = parent;
        this.titreEcran = titre;
        this.nom = nom == null ? "" : nom;
        this.description = description == null ? "" : description;
        this.libelleValider = libelleValider;
        this.valider = valider;
    }

    /** Aperçu 3D et ligne « par … · N blocs » de la carte telle qu'elle apparaîtra. */
    public FicheScreen apercu(Scene s, String ligne) {
        this.scene = s;
        this.sous = ligne == null ? "" : ligne;
        return this;
    }

    @Override
    protected void init() {
        theme = Theme.charger(fr.maxence.chantier.Chantier.MODID, "chantier");
        x0 = (width - W) / 2;
        y0 = (height - H) / 2;
        addRenderableWidget(fr.maxence.pixelpotes.ui.Bouton.fermer(x0, y0, W, theme, this::onClose));
        int yt = 43 + (17 - Kit.hauteur(12) + 1) / 2 - Kit.decalage(12);
        EditBox champNom = addRenderableWidget(new EditBox(font, x0 + P + 6, y0 + yt, LG - 12, 9, Component.literal("Intitulé")));
        champNom.setBordered(false);
        champNom.setMaxLength(60);
        champNom.setTextColor(theme.texte());
        champNom.setTextShadow(false);
        champNom.addFormatter((s, c) -> Kit.formater(s, 12));
        champNom.setHint(Kit.texte("Nom du schéma", 12, false).withColor(theme.doux()));
        champNom.setValue(nom);
        champNom.setResponder(v -> nom = v);
        MultiLineEditBox champDesc = MultiLineEditBox.builder()
                .setX(x0 + P + 3).setY(y0 + 75)
                .setShowBackground(false).setShowDecorations(false)
                .setTextColor(theme.texte()).setTextShadow(false).setCursorColor(theme.texte())
                .setPlaceholder(Kit.texte("Ce que c'est, astuces…", 12, false).withColor(theme.doux()))
                .build(font, LG - 6, 34, Component.literal("Description"));
        champDesc.setCharacterLimit(250);
        champDesc.setValue(description);
        champDesc.setValueListener(v -> description = v);
        addRenderableWidget(champDesc);
        int lv = Kit.largeur(libelleValider, 14, true) + 30, la = Kit.largeur("Annuler", 12, true) + 20;
        boutonValider = addRenderableWidget(new Bouton(x0 + W - P - lv, y0 + 118, lv, 22, libelleValider, Bouton.Genre.PRINCIPAL, theme, () -> {
            String n = nom.strip();
            if (n.isEmpty()) return;
            valider.accept(n, description.strip());
            onClose();
        })).actif(!nom.isBlank());
        addRenderableWidget(new Bouton(x0 + W - P - lv - 5 - la, y0 + 118, la, 22, "Annuler", Bouton.Genre.SECONDAIRE, theme, this::onClose));
        setInitialFocus(champNom);
    }

    @Override
    public void tick() {
        super.tick();
        // « Partager » ne s'allume qu'avec un intitulé
        if (boutonValider != null) boutonValider.actif(!nom.isBlank());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) { }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        ChantierScreen.fondPlan(g, width, height);
        Kit.panneau(g, x0, y0, W, H, theme);
        int x = x0, y = y0;
        // Champs
        Kit.plein(g, x + P, y + 43, LG, 17, 0x59000000);
        Kit.contour(g, x + P, y + 43, LG, 17, 0x1FFFFFFF);
        Kit.plein(g, x + P, y + 72, LG, 39, 0x59000000);
        Kit.contour(g, x + P, y + 72, LG, 39, 0x1FFFFFFF);
        super.extractRenderState(g, mouseX, mouseY, delta);
        // En-tête
        Kit.icone(g, new ItemStack(Items.STONE_BRICKS), x + P, y + P, theme);
        Kit.ecrire(g, titreEcran.toUpperCase(java.util.Locale.ROOT), 17, true, x + 35, y + 12, theme.texte());
        Kit.ecrire(g, "Tout le serveur le verra dans l'onglet Schémas", 11, false, x + 35, y + 23, theme.doux());
        Kit.ecrire(g, "INTITULÉ", 11, true, x + P, y + 37, theme.doux());
        Kit.ecrire(g, "DESCRIPTION", 11, true, x + P, y + 66, theme.doux());
        Kit.ecrireDroite(g, description.length() + " / 250", 11, false, x + P + LG, y + 66, theme.doux());
        // Aperçu de la carte
        Kit.ecrire(g, "APERÇU", 11, true, x + XD, y + 37, theme.doux());
        int cy = y + 43;
        Kit.carte(g, x + XD, cy, LD, 66, false, theme);
        Kit.plein(g, x + XD + 1, cy + 1, LD - 2, 47, 0xFF123A63);
        ChantierScreen.quadrillage(g, x + XD + 1, cy + 1, LD - 2, 47, 2);
        if (scene != null) apercu.dessiner(g, "fiche", scene, x + XD + 3, cy + 3, LD - 6, 43);
        Kit.ecrire(g, Kit.couper(nom.isBlank() ? "Sans nom" : nom, 12, true, LD - 10), 12, true, x + XD + 5, cy + 52, theme.texte());
        Kit.ecrire(g, Kit.couper(sous, 10, false, LD - 10), 10, false, x + XD + 5, cy + 60, theme.doux());
    }

    @Override
    public void removed() {
        super.removed();
        apercu.liberer();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
