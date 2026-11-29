package fr.maxence.pixelpotes;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.maxence.pixelpotes.ui.Bouton;
import fr.maxence.pixelpotes.ui.Kit;
import fr.maxence.pixelpotes.ui.Theme;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.EventLoopGroupHolder;

/**
 * Écran titre Pixel Potes (maquette VaTitreC) : barre d'icônes à gauche (Serveur, Solo, Options, Quitter),
 * grand titre avec l'état du serveur et les boutons « JOUER » / « Monde solo » en bas à gauche,
 * dernière nouveauté du site en haut à droite. Remplace l'écran titre de Minecraft.
 */
public class EcranTitre extends Screen {
    private static final Identifier FOND = Identifier.fromNamespaceAndPath(PixelPotes.MODID, "textures/gui/titre/fond.png");
    private static final Identifier LOGO = Identifier.fromNamespaceAndPath(PixelPotes.MODID, "textures/gui/titre/logo.png");
    private static final String NOUVEAUTES = "https://mflahaut317.github.io/pixel-potes/nouveautes.json";
    private static final int BARRE = 39, ICONE = 22;
    private static final String[][] ICONES = {{"serveur", "Serveur"}, {"solo", "Solo"}, {"options", "Options"}, {"fermer", "Quitter"}};

    /** Dernière nouveauté du site (chargée une fois par lancement du jeu). */
    private static volatile String[] nouveaute = null;
    private static boolean nouveauteDemandee = false;

    private final Theme theme = Theme.DEFAUT;
    private final ServerStatusPinger pinger = new ServerStatusPinger();
    private ServerData serveur;
    private boolean pingLance = false;

    public EcranTitre() {
        super(Component.literal("Pixel Potes"));
    }

    @Override
    protected void init() {
        serveur = trouverServeur();
        int bas = height - 25 - 28;
        addRenderableWidget(new Bouton(59, bas, 120, 28, "JOUER", Bouton.Genre.PRINCIPAL, theme, this::jouer)).taille(15);
        addRenderableWidget(new Bouton(59 + 125, bas, 75, 28, "Monde solo", Bouton.Genre.SECONDAIRE, theme, this::solo)).taille(13);
        if (serveur != null && !pingLance) {
            pingLance = true;
            ServerData s = serveur;
            Thread t = new Thread(() -> {
                try {
                    pinger.pingServer(s, () -> { }, () -> { }, EventLoopGroupHolder.remote(false));
                } catch (Exception e) {
                    s.setState(ServerData.State.UNREACHABLE);
                }
            }, "Pixel Potes - état du serveur");
            t.setDaemon(true);
            t.start();
        }
        if (!nouveauteDemandee) {
            nouveauteDemandee = true;
            chargerNouveaute();
        }
    }

    /** Le serveur « Pixel Potes » que le launcher met en tête de la liste des serveurs. */
    private ServerData trouverServeur() {
        ServerList liste = new ServerList(minecraft);
        liste.load();
        for (int i = 0; i < liste.size(); i++) if ("Pixel Potes".equals(liste.get(i).name)) return liste.get(i);
        return liste.size() > 0 ? liste.get(0) : null;
    }

    private void jouer() {
        if (serveur == null) {
            minecraft.gui.setScreen(new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(this));
            return;
        }
        ConnectScreen.startConnecting(this, minecraft, ServerAddress.parseString(serveur.ip), serveur, false, null);
    }

    private void solo() {
        minecraft.gui.setScreen(new SelectWorldScreen(this));
    }

    private static void chargerNouveaute() {
        HttpRequest requete = HttpRequest.newBuilder(URI.create(NOUVEAUTES)).timeout(Duration.ofSeconds(8)).build();
        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()
                .sendAsync(requete, HttpResponse.BodyHandlers.ofString())
                .thenAccept(r -> {
                    try {
                        JsonArray liste = JsonParser.parseString(r.body()).getAsJsonArray();
                        JsonObject n = liste.get(0).getAsJsonObject();
                        String titre = n.get("titre").getAsString();
                        String texte = n.has("details") && !n.getAsJsonArray("details").isEmpty()
                                ? n.getAsJsonArray("details").get(0).getAsString() : "";
                        nouveaute = new String[]{titre, texte};
                    } catch (RuntimeException ignored) {
                        // pas de nouveauté lisible : la carte reste cachée
                    }
                });
    }

    @Override
    public void tick() {
        pinger.tick();
    }

    @Override
    public void removed() {
        pinger.removeAll();
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    private int iconeY(int i) {
        return i == ICONES.length - 1 ? height - 43 : 42 + 36 * i;
    }

    private int iconeSous(double mx, double my) {
        for (int i = 0; i < ICONES.length; i++) {
            int y = iconeY(i);
            if (mx >= (BARRE - ICONE) / 2.0 && mx < (BARRE + ICONE) / 2.0 && my >= y && my < y + ICONE + 9) return i;
        }
        return -1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent clic, boolean double_) {
        int i = iconeSous(clic.x(), clic.y());
        if (i >= 0) {
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                    net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
            switch (i) {
                case 1 -> solo();
                case 2 -> minecraft.gui.setScreen(new OptionsScreen(this, minecraft.options));
                case 3 -> minecraft.stop();
                default -> { }
            }
            return true;
        }
        return super.mouseClicked(clic, double_);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) { }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // Fond : la photo couvre tout l'écran (recadrée), assombrie à gauche pour le texte
        float ratio = Math.max(width / 1280f, height / 720f);
        int lu = Math.round(width / ratio), hv = Math.round(height / ratio);
        g.blit(RenderPipelines.GUI_TEXTURED, FOND, 0, 0, (1280 - lu) / 2f, (720 - hv) / 2f, width, height, lu, hv, 1280, 720);
        for (int x = 0; x < width; x += 4) {
            float t = Math.min(1f, x / (width * 0.6f));
            int a = Math.round(179 - (179 - 77) * t);
            if (x > width * 0.6f) a = Math.round(77 - (77 - 38) * Math.min(1f, (x - width * 0.6f) / (width * 0.4f)));
            g.fill(x, 0, Math.min(width, x + 4), height, a << 24 | 0x05070A);
        }
        // Barre d'icônes
        g.fill(0, 0, BARRE, height, 0xEB0A0C11);
        g.fill(BARRE - 1, 0, BARRE, height, 0x14FFFFFF);
        g.blit(RenderPipelines.GUI_TEXTURED, LOGO, (BARRE - ICONE) / 2, 9, 0f, 0f, ICONE, ICONE, 128, 128, 128, 128);
        int survol = iconeSous(mouseX, mouseY);
        for (int i = 0; i < ICONES.length; i++) {
            int x = (BARRE - ICONE) / 2, y = iconeY(i);
            boolean actif = i == 0, sur = i == survol;
            int couleur = actif ? theme.accent() : sur ? 0xFFE6E8EC : 0xFF8A8F9C;
            Kit.plein(g, x, y, ICONE, ICONE, actif ? Theme.alpha(theme.accent(), 41) : sur ? 0x1AFFFFFF : 0x0DFFFFFF);
            if (actif) Kit.contour(g, x, y, ICONE, ICONE, theme.accent());
            Kit.symbole(g, ICONES[i][0], x + 5, y + 5, 12, couleur);
            Kit.ecrireCentre(g, ICONES[i][1], 10, true, BARRE / 2, y + ICONE + 3, couleur);
        }
        // Titre et état du serveur
        int bas = height - 25 - 28;
        g.pose().pushMatrix();
        g.pose().translate(59, bas - 15 - 9 - 6 - 26);
        g.pose().scale(46f / 30f, 46f / 30f);
        Kit.ecrire(g, "Pixel Potes", 30, true, 0, 0, 0xFFFFFFFF);
        g.pose().popMatrix();
        String etat;
        int point;
        ServerData.State s = serveur == null ? ServerData.State.UNREACHABLE : serveur.state();
        if (s == ServerData.State.SUCCESSFUL) {
            int n = serveur.players == null ? 0 : serveur.players.online();
            etat = "En ligne · " + n + (n > 1 ? " joueurs" : " joueur");
            point = theme.accent();
        } else if (s == ServerData.State.UNREACHABLE || s == ServerData.State.INCOMPATIBLE) {
            etat = s == ServerData.State.INCOMPATIBLE ? "Version différente du serveur" : "Serveur hors ligne";
            point = 0xFFE84D4D;
        } else {
            etat = "Connexion au serveur…";
            point = 0xFF8A8F9C;
        }
        int ye = bas - 15 - 9;
        Kit.halo(g, 59, ye + 2, 5, 5, Theme.alpha(point, 60));
        Kit.rond(g, 59, ye + 2, 5, point);
        Kit.ecrire(g, etat, 13, true, 59 + 9, ye + 1, 0xFFC9D6E3);
        // Dernière nouveauté
        String[] n = nouveaute;
        if (n != null) {
            int l = 125, x = width - 15 - l, y = 15, li = l - 14;
            var lignesTitre = Kit.police().split(Kit.texte(n[0], 14, true), li);
            var lignesTexte = Kit.police().split(Kit.texte(n[1], 12, false), li);
            int nt = Math.min(2, lignesTitre.size()), nx = Math.min(3, lignesTexte.size());
            int h = 7 + 6 + 4 + nt * 8 + (nx > 0 ? 3 + nx * 7 : 0) + 7;
            Kit.plein(g, x, y, l, h, 0xD10E1118);
            Kit.contour(g, x, y, l, h, 0x1AFFFFFF);
            Kit.ecrire(g, "NOUVEAUTÉ", 11, true, x + 7, y + 7, theme.accent());
            int yy = y + 7 + 6 + 4;
            for (int i = 0; i < nt; i++, yy += 8) g.text(Kit.police(), lignesTitre.get(i), x + 7, yy - Kit.decalage(14), 0xFFFFFFFF, false);
            yy += 3;
            for (int i = 0; i < nx; i++, yy += 7) g.text(Kit.police(), lignesTexte.get(i), x + 7, yy - Kit.decalage(12), 0xFF8A8F9C, false);
        }
        Kit.ecrireDroite(g, "Pixel Potes " + version(), 11, true, width - 10, height - 10, 0x8CFFFFFF);
        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    private static String version() {
        return net.neoforged.fml.ModList.get().getModContainerById(PixelPotes.MODID)
                .map(c -> c.getModInfo().getVersion().toString()).orElse("");
    }
}
