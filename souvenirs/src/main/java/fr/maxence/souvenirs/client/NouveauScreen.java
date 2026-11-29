package fr.maxence.souvenirs.client;

import fr.maxence.pixelpotes.ui.Bouton;
import fr.maxence.pixelpotes.ui.Kit;
import fr.maxence.pixelpotes.ui.Theme;
import fr.maxence.souvenirs.Paquets;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** Écrire un souvenir à la main (maquette SvNouveau) ; l'icône est l'objet tenu en main (sinon un livre). */
public class NouveauScreen extends Screen {
    private static final int W = 280, H = 161, P = 11, LG = 185, XD = P + LG + 8, LD = W - P - XD;

    private final Screen parent;
    private String titre = "", texte = "";
    private Theme theme = Theme.DEFAUT;
    private int x0, y0;
    private Bouton ajouter;

    public NouveauScreen(Screen parent) {
        super(Component.literal("Nouveau souvenir"));
        this.parent = parent;
    }

    private ItemStack icone() {
        ItemStack main = minecraft.player == null ? ItemStack.EMPTY : minecraft.player.getMainHandItem();
        return main.isEmpty() ? new ItemStack(Items.WRITABLE_BOOK) : main;
    }

    @Override
    protected void init() {
        theme = Theme.charger(fr.maxence.souvenirs.Souvenirs.MODID, "souvenirs");
        x0 = (width - W) / 2;
        y0 = (height - H) / 2;
        addRenderableWidget(fr.maxence.pixelpotes.ui.Bouton.fermer(x0, y0, W, theme, this::onClose));
        int yt = 43 + (17 - Kit.hauteur(12) + 1) / 2 - Kit.decalage(12);
        EditBox champ = addRenderableWidget(new EditBox(font, x0 + P + 6, y0 + yt, LG - 12, 9, Component.literal("Titre")));
        champ.setBordered(false);
        champ.setMaxLength(80);
        champ.setTextColor(theme.texte());
        champ.setTextShadow(false);
        champ.addFormatter((s, c) -> Kit.formater(s, 12));
        champ.setHint(Kit.texte("Ex. Inauguration de la base", 12, false).withColor(theme.doux()));
        champ.setValue(titre);
        champ.setResponder(v -> titre = v);
        MultiLineEditBox desc = MultiLineEditBox.builder()
                .setX(x0 + P + 3).setY(y0 + 75)
                .setShowBackground(false).setShowDecorations(false)
                .setTextColor(theme.texte()).setTextShadow(false).setCursorColor(theme.texte())
                .setPlaceholder(Kit.texte("Ce qui s'est passé…", 12, false).withColor(theme.doux()))
                .build(font, LG - 6, 34, Component.literal("Texte"));
        desc.setCharacterLimit(250);
        desc.setValue(texte);
        desc.setValueListener(v -> texte = v);
        addRenderableWidget(desc);
        int la = Kit.largeur("Ajouter au journal", 14, true) + 26, lc = Kit.largeur("Annuler", 12, true) + 20;
        ajouter = addRenderableWidget(new Bouton(x0 + W - P - la, y0 + 128, la, 22, "Ajouter au journal", Bouton.Genre.PRINCIPAL, theme, () -> {
            if (titre.isBlank()) return;
            String id = BuiltInRegistries.ITEM.getKey(icone().getItem()).toString();
            ClientPacketDistributor.sendToServer(new Paquets.Creer(titre, texte, id));
            onClose();
        }));
        addRenderableWidget(new Bouton(x0 + W - P - la - 5 - lc, y0 + 128, lc, 22, "Annuler", Bouton.Genre.SECONDAIRE, theme, this::onClose));
        setInitialFocus(champ);
    }

    @Override
    public void tick() {
        super.tick();
        if (ajouter != null) ajouter.actif(!titre.isBlank());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) { }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        Kit.fond(g, width, height, theme);
        Kit.panneau(g, x0, y0, W, H, theme);
        int x = x0, y = y0;
        Kit.plein(g, x + P, y + 43, LG, 17, 0x59000000);
        Kit.contour(g, x + P, y + 43, LG, 17, 0x1FFFFFFF);
        Kit.plein(g, x + P, y + 72, LG, 39, 0x59000000);
        Kit.contour(g, x + P, y + 72, LG, 39, 0x1FFFFFFF);
        Kit.carte(g, x + XD, y + 37, LD, 74, false, theme);
        super.extractRenderState(g, mouseX, mouseY, delta);
        Kit.icone(g, new ItemStack(Items.WRITABLE_BOOK), x + P, y + P, theme);
        Kit.ecrire(g, "NOUVEAU SOUVENIR", 17, true, x + 35, y + 12, theme.texte());
        Kit.ecrire(g, "Il apparaîtra dans le journal de tout le serveur", 11, false, x + 35, y + 23, theme.doux());
        Kit.ecrire(g, "TITRE", 11, true, x + P, y + 37, theme.doux());
        Kit.ecrire(g, "TEXTE (FACULTATIF)", 11, true, x + P, y + 66, theme.doux());
        // Icône : l'objet tenu en main
        int cx = x + XD + LD / 2;
        Kit.ecrireCentre(g, "ICÔNE", 11, true, cx, y + 43, theme.doux());
        Kit.plein(g, cx - 14, y + 52, 28, 28, Theme.alpha(theme.accent(), 36));
        Kit.contour(g, cx - 14, y + 52, 28, 28, Theme.alpha(theme.accent(), 102));
        Kit.objet(g, icone(), cx - 10, y + 56, 20);
        Kit.ecrireCentre(g, "L'objet que", 10, false, cx, y + 86, 0xFFC9CDD6);
        Kit.ecrireCentre(g, "tu tiens en main", 10, false, cx, y + 93, 0xFFC9CDD6);
        Kit.ecrire(g, "Tu pourras ajouter une capture ensuite, depuis le journal.", 11, false, x + P, y + 117, theme.doux());
    }

    @Override
    public void onClose() { minecraft.gui.setScreen(parent); }

    @Override
    public boolean isPauseScreen() { return false; }
}
