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
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.EventLoopGroupHolder;

/**
 * Écran titre Pixel Potes (maquette VaTitreB) : logo en haut à gauche, barre de verre en bas avec l'état du serveur,
 * « JOUER », « Monde solo », « Options » et « Quitter », dernière nouveauté du site en haut à droite. Remplace l'écran titre de Minecraft.
 */
public class EcranTitre extends Screen {
    private static final Identifier FOND = Identifier.fromNamespaceAndPath(PixelPotes.MODID, "textures/gui/titre/fond.png");
    private static final Identifier LOGO = Identifier.fromNamespaceAndPath(PixelPotes.MODID, "textures/gui/titre/logo.png");
    private static final String NOUVEAUTES = "https://mflahaut317.github.io/pixel-potes/nouveautes.json";
    /** Barre de verre en bas : bloc d'infos (largeur) puis JOUER, Monde solo, Options, Quitter. */
    private static final int INFO = 85, LARGEUR_BARRE = 9 + INFO + 9 + 100 + 9 + 60 + 9 + 50 + 9 + 50 + 9, HAUTEUR_BARRE = 42;

    /** Dernière nouveauté du site (chargée une fois par lancement du jeu). */
    private static volatile String[] nouveaute = null;
    private static boolean nouveauteDemandee = false;

    private final Theme theme = Theme.DEFAUT;
    private final ServerStatusPinger pinger = new ServerStatusPinger();
    private ServerData serveur;
    private boolean pingLance = false;
    private long debutPing;

    public EcranTitre() {
        super(Component.literal("Pixel Potes"));
    }

    @Override
    protected void init() {
        serveur = trouverServeur();
        int y = barreY() + 8;
        int x = barreX() + 9 + INFO + 9;
        addRenderableWidget(new Bouton(x, y, 100, 26, "JOUER", Bouton.Genre.PRINCIPAL, theme, this::jouer)).taille(15);
        x += 109;
        addRenderableWidget(new Bouton(x, y, 60, 26, "Monde solo", Bouton.Genre.SECONDAIRE, theme, this::solo)).taille(13);
        x += 69;
        addRenderableWidget(new Bouton(x, y, 50, 26, "Options", Bouton.Genre.SECONDAIRE, theme,
                () -> minecraft.gui.setScreen(new OptionsScreen(this, minecraft.options)))).taille(13);
        x += 59;
        addRenderableWidget(new Bouton(x, y, 50, 26, "Quitter", Bouton.Genre.SECONDAIRE, theme, minecraft::stop)).taille(13);
        int lg = Kit.largeur("Guide du serveur", 12, true) + 16;
        addRenderableWidget(new Bouton(20, 45, lg, 16, "Guide du serveur", Bouton.Genre.SECONDAIRE, theme,
                () -> minecraft.gui.setScreen(new GuideScreen(this)))).taille(12);
        int ld = Kit.largeur("Discord", 12, true) + 16;
        addRenderableWidget(new Bouton(20 + lg + 5, 45, ld, 16, "Discord", Bouton.Genre.SECONDAIRE, theme,
                () -> net.minecraft.client.gui.screens.ConfirmLinkScreen.confirmLinkNow(this, java.net.URI.create(Discord.INVITATION)))).taille(12);
        if (serveur != null && !pingLance) {
            pingLance = true;
            ServerData s = serveur;
            debutPing = System.currentTimeMillis();
            s.setState(ServerData.State.PINGING);
            Runnable reponse = () -> {
                if (s.players != null) s.setState(s.protocol == net.minecraft.SharedConstants.getProtocolVersion()
                        ? ServerData.State.SUCCESSFUL : ServerData.State.INCOMPATIBLE);
            };
            Thread t = new Thread(() -> {
                try {
                    pinger.pingServer(s, reponse, reponse, EventLoopGroupHolder.remote(minecraft.options.useNativeTransport()));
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

    private int barreX() {
        return (width - LARGEUR_BARRE) / 2;
    }

    private int barreY() {
        return height - 18 - HAUTEUR_BARRE;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) { }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // Fond : la photo couvre tout l'écran (recadrée), assombrie vers le bas pour la barre
        float ratio = Math.max(width / 1280f, height / 720f);
        int lu = Math.round(width / ratio), hv = Math.round(height / ratio);
        g.blit(RenderPipelines.GUI_TEXTURED, FOND, 0, 0, (1280 - lu) / 2f, (720 - hv) / 2f, width, height, lu, hv, 1280, 720);
        int debut = Math.round(height * 0.4f);
        for (int y = debut; y < height; y += 2) {
            int a = Math.round(217 * (y - debut) / (float) (height - debut));
            g.fill(0, y, width, Math.min(height, y + 2), a << 24 | 0x05070A);
        }
        // Logo et nom en haut à gauche
        g.blit(RenderPipelines.GUI_TEXTURED, LOGO, 20, 17, 0f, 0f, 22, 22, 128, 128, 128, 128);
        Kit.ecrireMilieu(g, "PIXEL POTES", 24, true, 48, 17, 22, 0xFFFFFFFF);
        // Barre de verre en bas
        int bx = barreX(), by = barreY();
        Kit.plein(g, bx, by, LARGEUR_BARRE, HAUTEUR_BARRE, 0xD10E1118);
        Kit.contour(g, bx, by, LARGEUR_BARRE, HAUTEUR_BARRE, 0x1AFFFFFF);
        Kit.ecrire(g, "Survie entre potes", 15, true, bx + 9, by + 12, 0xFFFFFFFF);
        String etat;
        int point;
        boolean attente = System.currentTimeMillis() - debutPing < 10_000;
        ServerData.State s = serveur == null ? ServerData.State.UNREACHABLE : serveur.state();
        if (s == ServerData.State.SUCCESSFUL) {
            int n = serveur.players == null ? 0 : serveur.players.online();
            etat = "En ligne · " + n + (n > 1 ? " joueurs" : " joueur");
            point = theme.accent();
        } else if (s == ServerData.State.INCOMPATIBLE) {
            etat = "Version différente";
            point = 0xFFF5C542;
        } else if (s == ServerData.State.PINGING && attente) {
            etat = "Connexion…";
            point = 0xFF8A8F9C;
        } else {
            etat = "Hors ligne";
            point = 0xFFE84D4D;
        }
        int ye = by + 25;
        Kit.halo(g, bx + 9, ye, 5, 5, Theme.alpha(point, 60));
        Kit.rond(g, bx + 9, ye, 5, point);
        Kit.ecrire(g, etat, 13, true, bx + 18, ye - 1, 0xFFC9D6E3);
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
        Kit.ecrireDroite(g, "Pixel Potes " + version(), 11, true, width - 8, height - 8, 0x66FFFFFF);
        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    private static String version() {
        return net.neoforged.fml.ModList.get().getModContainerById(PixelPotes.MODID)
                .map(c -> c.getModInfo().getVersion().toString()).orElse("");
    }
}
