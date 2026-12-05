package fr.maxence.evenements;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.util.Locale;

/**
 * Soirées événements : un monde à part (evenements:arene) où l'on part jouer sans risquer ses affaires de survie.
 * Côté serveur uniquement : les joueurs n'ont rien à installer.
 *
 * Joueurs : /event rejoindre, /event quitter
 * Organisateurs : /event preparer, /event ouvrir [message], /event fermer, /event spawn, /event construire,
 *                 /event planifier <jour> <heure> <titre | description>, /event annuler <n>, /event programme,
 *                 /cachecache lancer [chercheur] [secondes] [minutes] [blocs], /cachecache stop
 *                 Cartes : /event carte, /event carte ajouter <nom>, /event carte choisir <nom>, /event carte supprimer <nom>,
 *                          /event carte jeu <nom> <cachecache|loupgarou>, /event carte ajouter <nom> [jeu]
 * Console : /event organisateur <pseudo>
 */
@Mod(Evenements.MODID)
public class Evenements {
    public static final String MODID = "evenements";
    public static final Logger LOGGER = LogUtils.getLogger();
    public static final ResourceKey<Level> ARENE =
            ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath(MODID, "arene"));
    /** Les mondes d'événement : l'arène et les mondes des cartes (evenements:*), jamais la survie. */
    public static boolean estMonde(ResourceKey<Level> dimension) {
        return dimension.identifier().getNamespace().equals(MODID);
    }

    /** Monde de la carte choisie (l'arène par défaut). */
    static ResourceKey<Level> mondeActif() {
        Identifier id = Identifier.tryParse(Etat.spawnMonde);
        return id == null ? ARENE : ResourceKey.create(Registries.DIMENSION, id);
    }

    /** Étiquette posée sur les joueurs en événement (pour viser « tous les joueurs de l'événement » dans les commandes). */
    static final String TAG = "evenement";

    private static boolean ouvert;
    /** Joueurs invités à aider à préparer (peuvent entrer avant l'ouverture et construire). Vidé à la fermeture. */
    private static final java.util.Set<String> AIDES = new java.util.HashSet<>();

    static boolean estAide(ServerPlayer j) {
        return AIDES.contains(j.getScoreboardName().toLowerCase(Locale.ROOT));
    }

    static boolean peutPreparer(ServerPlayer j) {
        return Etat.estOrganisateur(j) || estAide(j);
    }
    private static String annonce = "";

    public Evenements(net.neoforged.bus.api.IEventBus modBus) {
        modBus.addListener(Evenements::reseau);
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> commandes(e.getDispatcher()));
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            Etat.charger(e.getServer());
            Etat.cartesIntegrees(e.getServer());
            Deguisement.nettoyerVrais(e.getServer());
            // Mondes d'événement : toujours en plein jour (leur propre horloge, arrêtée à midi)
            e.getServer().registryAccess().lookupOrThrow(Registries.WORLD_CLOCK)
                    .get(ResourceKey.create(Registries.WORLD_CLOCK, Identifier.fromNamespaceAndPath(MODID, "jour")))
                    .ifPresent(h -> {
                        e.getServer().clockManager().setTotalTicks(h, 6000);
                        e.getServer().clockManager().setPaused(h, true);
                    });
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> CacheCache.arreter(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> LoupGarou.arreter(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer j) Teleporteurs.tick(j);
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            CacheCache.tick(e.getServer());
            LoupGarou.tick(e.getServer());
            if (e.getServer().getTickCount() % 400 == 0) Programme.verifierHoraires(e.getServer());
            // Effets de Xaero (minimap, points de passage, carte) : remis toutes les 2 s aux joueurs de l'événement,
            // car « effect clear » (début de partie, rôles…) les enlève. Retirés au retour en survie (effect clear).
            if (e.getServer().getTickCount() % 40 == 0) {
                for (String effet : XAERO_EFFETS) {
                    Outils.commande(e.getServer(), "effect give @a[tag=" + TAG + "] " + effet + " infinite 0 true");
                }
            }
        });

        // Cache-cache : les chercheurs ne regagnent pas de vie tout seuls (seulement en trouvant quelqu'un)
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingHealEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer j && CacheCache.chercheurEnPartie(j)) e.setCanceled(true);
        });
        // Dans le monde d'événement personne ne prend de dégâts (pas de mort, pas d'objets perdus)
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (Evenements.estMonde(e.getEntity().level().dimension()) && e.getEntity() instanceof ServerPlayer) e.setCanceled(true);
        });
        // Un coup entre joueurs dans le monde d'événement = action de jeu (trouvé au cache-cache…)
        NeoForge.EVENT_BUS.addListener((AttackEntityEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer attaquant && e.getTarget() instanceof ServerPlayer cible
                    && Evenements.estMonde(attaquant.level().dimension())) {
                CacheCache.touche(attaquant.level().getServer(), attaquant, cible);
                e.setCanceled(true);
            } else if (e.getEntity() instanceof ServerPlayer attaquant && (e.getTarget() instanceof net.minecraft.world.entity.Interaction
                    || e.getTarget().entityTags().contains(Deguisement.TAG_MUR))
                    && Evenements.estMonde(attaquant.level().dimension())) {
                // Coup sur un bloc déguisé (sa boîte fait la taille du bloc)
                ServerPlayer cache = Deguisement.proprietaire(attaquant.level().getServer(), e.getTarget());
                if (cache != null && cache != attaquant) CacheCache.touche(attaquant.level().getServer(), attaquant, cache);
                e.setCanceled(true);
            }
        });
        // Cache-cache « blocs » : clic droit sur un bloc = se déguiser en ce bloc (sans poser ni ouvrir quoi que ce soit)
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) -> {
            if (e.getEntity() instanceof ServerPlayer j && Evenements.estMonde(j.level().dimension())
                    && CacheCache.choisirBloc(j.level().getServer(), j, e.getPos())) {
                e.setCanceled(true);
            }
        });
        // … y compris quand le clic tombe sur sa propre boîte de touche (elle entoure le joueur)
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) -> {
            if (e.getEntity() instanceof ServerPlayer j && Evenements.estMonde(j.level().dimension())
                    && e.getTarget() instanceof net.minecraft.world.entity.Interaction
                    && (CacheCache.choisirBlocDepuisBoite(j.level().getServer(), j, e.getTarget())
                        || (e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND
                            && Deguisement.utiliser(j.level().getServer(), j, e.getTarget())))) {
                e.setCanceled(true);
            }
        });
        // Cache-cache : clic droit avec la cloche = faire du bruit (5 s entre deux coups)
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem e) -> {
            if (e.getEntity() instanceof ServerPlayer j && Evenements.estMonde(j.level().dimension())
                    && e.getItemStack().is(net.minecraft.world.item.Items.BELL)) {
                if (!j.getCooldowns().isOnCooldown(e.getItemStack()) && CacheCache.cloche(j.level().getServer(), j)) {
                    j.getCooldowns().addCooldown(e.getItemStack(), 100);
                }
                e.setCanceled(true);
            }
        });
        // Pas de monstres dans le monde d'événement
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            // Côté serveur seulement : chez le joueur, les tags ne sont pas connus et le mur (shulker) était refusé,
            // d'où le chercheur qui « traversait » chez lui puis se faisait renvoyer en arrière par le serveur.
            if (!e.getLevel().isClientSide() && Evenements.estMonde(e.getLevel().dimension()) && e.getEntity() instanceof Enemy
                    && !e.getEntity().entityTags().contains(Deguisement.TAG_MUR)) e.setCanceled(true);
        });
        // Ni animaux ni monstres qui apparaissent tout seuls (chevaux de la plaine…) : seuls ceux posés à la main restent
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent e) -> {
            if (!Evenements.estMonde(e.getLevel().getLevel().dimension())) return;
            var raison = e.getSpawnType();
            if (raison == net.minecraft.world.entity.EntitySpawnReason.NATURAL
                    || raison == net.minecraft.world.entity.EntitySpawnReason.CHUNK_GENERATION) {
                e.setSpawnCancelled(true);
            }
        });
        // Mort quand même (/kill…) : on revient dans le monde d'événement, pas chez soi
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer j && Etat.enEvenement(j.level().getServer(), j)) {
                versApparition(j.level().getServer(), j);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer j) CacheCache.retirer(j.level().getServer(), j);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer j)) return;
            boolean dedans = Evenements.estMonde(j.level().dimension());
            if (dedans) cartesEquitables(j, true);
            // Parti en plein « vrai bloc » (spectateur) : il revient en aventure
            if (dedans && j.isSpectator() && !Deguisement.deguise(j)) Outils.commande(j.level().getServer(), "gamemode adventure " + j.getScoreboardName());
            if (!CacheCache.enCours()) CacheCache.figer(j.level().getServer(), j.getScoreboardName(), false);
            if (ouvert && !Etat.enEvenement(j.level().getServer(), j)) j.sendSystemMessage(invitation());
        });
    }

    // ---------- Écran « Événement » (réseau) ----------

    /** « optional » : un joueur sans le mod peut quand même se connecter. */
    private static void reseau(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent event) {
        var r = event.registrar("1").optional();
        r.playToClient(Paquets.Etat.TYPE, Paquets.Etat.CODEC, (p, c) -> Recu.etat(p));
        r.playToClient(Paquets.Cartes.TYPE, Paquets.Cartes.CODEC, (p, c) -> Recu.cartes(p));
        r.playToClient(Paquets.Lg.TYPE, Paquets.Lg.CODEC, (p, c) -> Recu.lg(p));
        r.playToClient(Paquets.Victoire.TYPE, Paquets.Victoire.CODEC, (p, c) -> Recu.victoire(p));
        r.playToServer(Paquets.Action.TYPE, Paquets.Action.CODEC, (p, c) -> {
            if (c.player() instanceof ServerPlayer j) {
                if (p.commande().equals("bruit")) CacheCache.toucheBruit(j.level().getServer(), j); // touche R du cache-cache
                else if (p.commande().equals("rate")) CacheCache.coupRate(j.level().getServer(), j); // coup dans le vide
                else action(j, p.commande());
            }
        });
    }

    static void envoyerEtat(ServerPlayer j, boolean ouvrirEcran) {
        MinecraftServer s = j.level().getServer();
        java.util.List<String> noms = new java.util.ArrayList<>();
        for (ServerPlayer p : Etat.participants(s)) noms.add(p.getScoreboardName());
        boolean dedans = Evenements.estMonde(j.level().dimension()) && Etat.enEvenement(s, j);
        String programme = new com.google.gson.Gson().toJson(Programme.aVenir(s));
        java.util.List<String> enLigne = new java.util.ArrayList<>();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) if (p != j) enLigne.add(p.getScoreboardName());
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(j,
                new Paquets.Cartes(new java.util.ArrayList<>(Etat.CARTES.keySet()),
                        Etat.CARTES.keySet().stream().map(Etat::jeuDe).toList(), Etat.carteActive, preset));
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(j, new Paquets.Etat(ouvert, Etat.estOrganisateur(j), estAide(j),
                dedans, dedans && j.isCreative(), CacheCache.enCours(), LoupGarou.enCours(), noms, enLigne, programme, ouvrirEcran));
    }

    /** Un bouton de l'écran : on exécute la commande correspondante au nom du joueur (mêmes vérifications). */
    private static void action(ServerPlayer j, String commande) {
        MinecraftServer s = j.level().getServer();
        if (commande.startsWith("event ") || commande.startsWith("cachecache ") || commande.startsWith("lg ")) {
            s.getCommands().performPrefixedCommand(j.createCommandSourceStack(), commande);
        }
        envoyerEtat(j, false);
    }

    // ---------- Actions ----------

    /** La carte choisie devient le point d'apparition de l'événement (et des parties). */
    static void choisirCarte(MinecraftServer serveur, String nom) {
        double[] c = Etat.CARTES.get(nom);
        if (c == null) return;
        Etat.carteActive = nom;
        Etat.spawnX = c[0];
        Etat.spawnY = c[1];
        Etat.spawnZ = c[2];
        Etat.spawnYaw = (float) c[3];
        Etat.spawnMonde = Etat.CARTES_MONDE.getOrDefault(nom, MODID + ":arene");
        Etat.sauver(serveur);
        for (ServerPlayer p : serveur.getPlayerList().getPlayers()) if (estAide(p) || Etat.estOrganisateur(p)) envoyerEtat(p, false);
    }

    static void versApparition(MinecraftServer serveur, ServerPlayer joueur) {
        Outils.commande(serveur, String.format(Locale.ROOT, "execute in %s run tp %s %.3f %.3f %.3f %.1f 0",
                Etat.spawnMonde, joueur.getScoreboardName(), Etat.spawnX, Etat.spawnY, Etat.spawnZ, Etat.spawnYaw));
        // Changement de monde (carte dans un autre monde) : Xaero repart de zéro, on lui redit de couper la minimap
        cartesEquitables(joueur, true);
    }

    private static void rejoindre(MinecraftServer serveur, ServerPlayer joueur) {
        String nom = joueur.getScoreboardName();
        if (!Etat.enEvenement(serveur, joueur)) {
            if (!Etat.mettreDeCote(serveur, joueur)) return;
        }
        versApparition(serveur, joueur);
        Outils.commande(serveur, "gamemode adventure " + nom);
        Outils.commande(serveur, "tag " + nom + " add " + TAG);
        Outils.commande(serveur, "effect clear " + nom);
        Outils.commande(serveur, "effect give " + nom + " minecraft:saturation infinite 0 true");
        cartesEquitables(joueur, true);
        Outils.titre(joueur, "§6Événement", annonce.isEmpty() ? "§7Bienvenue !" : "§7" + annonce);
        joueur.sendSystemMessage(Component.literal("§6[Événement] §7Tes affaires de survie sont à l'abri. ")
                .append(Component.literal("§e[Revenir en survie]").withStyle(s -> s.withClickEvent(new ClickEvent.RunCommand("/event quitter")))));
        for (ServerPlayer j : serveur.getPlayerList().getPlayers()) {
            if (j != joueur && Evenements.estMonde(j.level().dimension())) j.sendSystemMessage(Component.literal("§6[Événement] §e" + nom + " §7est arrivé."));
        }
    }

    private static void quitter(MinecraftServer serveur, ServerPlayer joueur) {
        String nom = joueur.getScoreboardName();
        CacheCache.retirer(serveur, joueur);
        Outils.commande(serveur, "effect clear " + nom);
        Outils.commande(serveur, "tag " + nom + " remove " + TAG);
        Outils.commande(serveur, "gamemode survival " + nom);
        Etat.rendre(serveur, joueur);
        joueur.sendSystemMessage(Component.literal("§6[Événement] §7De retour en survie, avec toutes tes affaires."));
        cartesEquitables(joueur, false);
        CacheCache.figer(serveur, nom, false);
        for (String effet : XAERO_EFFETS) Outils.commande(serveur, "effect clear " + nom + " " + effet);
    }

    // Codes lus par Xaero's Minimap / World Map dans le chat (invisibles) : pas de radar ni de mode grotte
    // pendant l'événement (sinon on voit les cachés sur la minimap), puis retour à la normale.
    // + « nominimap » : la minimap disparaît complètement pendant l'événement
    // Chaque code dans son propre message (Xaero ne lit qu'un code par message).
    static final String XAERO_EQUITABLE = "§f§a§i§r§x§a§e§r§o";
    static final String XAERO_SANS_MINIMAP = "§n§o§m§i§n§i§m§a§p";
    static final String XAERO_NORMAL = "§r§e§s§e§t§x§a§e§r§o";
    /** Effets fournis par Xaero (installé aussi sur le serveur) : plus de minimap ni de joueurs suivis. */
    static final String[] XAERO_EFFETS = {"xaerominimap:no_minimap", "xaerominimap:no_waypoints", "xaeroworldmap:no_world_map"};

    /**
     * En événement : minimap Xaero coupée (plus de radar ni de joueurs suivis) et le joueur disparaît
     * de la barre de repérage du jeu (le point coloré sur la barre d'XP), pour que les cachés restent cachés.
     */
    static void cartesEquitables(ServerPlayer j, boolean evenement) {
        String nom = j.getScoreboardName();
        Clans.masquer(j, evenement); // plus de position partagée avec le clan pendant l'événement
        if (evenement) {
            j.sendSystemMessage(Component.literal(XAERO_EQUITABLE));
            j.sendSystemMessage(Component.literal(XAERO_SANS_MINIMAP));
            Outils.commande(j.level().getServer(), "attribute " + nom + " minecraft:waypoint_transmit_range base set 0");
        } else {
            j.sendSystemMessage(Component.literal(XAERO_NORMAL));
            Outils.commande(j.level().getServer(), "attribute " + nom + " minecraft:waypoint_transmit_range base reset");
        }
    }

    private static Component invitation() {
        return Component.literal("§6§l[Événement] §r§e" + (annonce.isEmpty() ? "Un événement commence !" : annonce) + " ")
                .append(Component.literal("§a§l[Rejoindre]").withStyle(s -> s.withClickEvent(new ClickEvent.RunCommand("/event rejoindre"))));
    }

    // ---------- Commandes ----------

    private static ServerPlayer joueur(CommandContext<CommandSourceStack> ctx) {
        return ctx.getSource().getPlayer();
    }

    /** /event carte ajouter <nom> [jeu] : la carte part d'ici (jeu : cachecache ou loupgarou). */
    private static int ajouterCarte(CommandContext<CommandSourceStack> ctx, String jeu) {
        ServerPlayer j = joueur(ctx);
        if (j != null && !peutPreparer(j)) {
            dire(ctx, "§cRéservé aux organisateurs et à leurs invités.");
            return 0;
        }
        if (j == null || !Evenements.estMonde(j.level().dimension())) {
            dire(ctx, "§cVa d'abord dans le monde d'événement, à l'endroit où les joueurs doivent apparaître.");
            return 0;
        }
        if (jeu != null && !jeu.equals("cachecache") && !jeu.equals("loupgarou")) {
            dire(ctx, "§cJeu inconnu : cachecache ou loupgarou.");
            return 0;
        }
        String nom = StringArgumentType.getString(ctx, "nom").toLowerCase(Locale.ROOT);
        Etat.CARTES.put(nom, new double[]{j.getX(), j.getY(), j.getZ(), j.getYRot()});
        Etat.CARTES_MONDE.put(nom, j.level().dimension().identifier().toString());
        if (jeu != null) Etat.CARTES_JEU.put(nom, jeu);
        choisirCarte(ctx.getSource().getServer(), nom);
        dire(ctx, "§aCarte §e" + nom + " §aenregistrée : les joueurs apparaîtront ici.");
        return 1;
    }

    /** /lg test : partie d'essai dès 2 joueurs (personne ne meurt, arrêt avec /lg stop). */
    private static int testLg(CommandContext<CommandSourceStack> ctx, int debat) {
        if (!organisateur(ctx)) return 0;
        String erreur = LoupGarou.lancer(ctx.getSource().getServer(), debat, true);
        if (erreur != null) { dire(ctx, "§c" + erreur); return 0; }
        return 1;
    }

    private static int lancerLg(CommandContext<CommandSourceStack> ctx, int debat) {
        if (!organisateur(ctx)) return 0;
        String erreur = LoupGarou.lancer(ctx.getSource().getServer(), debat);
        if (erreur != null) { dire(ctx, "§c" + erreur); return 0; }
        return 1;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> actionLg(String action, boolean cible) {
        var b = Commands.literal(action);
        com.mojang.brigadier.Command<CommandSourceStack> faire = ctx -> {
            ServerPlayer j = joueur(ctx);
            if (j == null) return 0;
            String nom = cible ? StringArgumentType.getString(ctx, "joueur") : null;
            String erreur = LoupGarou.agir(ctx.getSource().getServer(), j, action, nom);
            if (erreur != null) { dire(ctx, "§c" + erreur); return 0; }
            return 1;
        };
        return cible ? b.then(Commands.argument("joueur", StringArgumentType.word()).executes(faire)) : b.executes(faire);
    }

    /** Organisateur (liste gérée depuis la console) ou la console elle-même. */
    private static boolean organisateur(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer j = joueur(ctx);
        if (j == null) return true;
        if (Etat.estOrganisateur(j)) return true;
        j.sendSystemMessage(Component.literal("§cRéservé aux organisateurs."));
        return false;
    }

    private static void dire(CommandContext<CommandSourceStack> ctx, String texte) {
        ctx.getSource().sendSystemMessage(Component.literal(texte));
    }

    private static void commandes(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("event")
                .executes(ctx -> {
                    ServerPlayer j = joueur(ctx);
                    if (j != null) envoyerEtat(j, true);
                    return 1;
                })
                .then(Commands.literal("menu").executes(ctx -> {
                    ServerPlayer j = joueur(ctx);
                    if (j != null) envoyerEtat(j, true);
                    return 1;
                }))
                .then(Commands.literal("rejoindre").executes(ctx -> {
                    ServerPlayer j = joueur(ctx);
                    if (j == null) return 0;
                    MinecraftServer s = ctx.getSource().getServer();
                    if (!ouvert && !peutPreparer(j) && !Etat.enEvenement(s, j)) {
                        dire(ctx, "§7Aucun événement en cours pour le moment.");
                        return 0;
                    }
                    if (CacheCache.enCours() && !Etat.enEvenement(s, j)) dire(ctx, "§7Une partie est en cours : tu joueras à la prochaine.");
                    rejoindre(s, j);
                    return 1;
                }))
                .then(Commands.literal("quitter").executes(ctx -> {
                    ServerPlayer j = joueur(ctx);
                    if (j == null) return 0;
                    MinecraftServer s = ctx.getSource().getServer();
                    if (!Etat.enEvenement(s, j)) {
                        dire(ctx, "§7Tu n'es pas en événement.");
                        return 0;
                    }
                    if (!Evenements.estMonde(j.level().dimension())) {
                        // Ses affaires sont encore de côté : on le ramène d'abord, pour ne rien écraser
                        versApparition(s, j);
                        dire(ctx, "§7Retour au monde d'événement… refais /event quitter dans un instant.");
                        return 0;
                    }
                    quitter(s, j);
                    return 1;
                }))
                .then(Commands.literal("ouvrir")
                        .executes(ctx -> ouvrir(ctx, ""))
                        .then(Commands.argument("message", StringArgumentType.greedyString())
                                .executes(ctx -> ouvrir(ctx, StringArgumentType.getString(ctx, "message")))))
                .then(Commands.literal("fermer").executes(ctx -> {
                    if (!organisateur(ctx)) return 0;
                    MinecraftServer s = ctx.getSource().getServer();
                    CacheCache.arreter(s);
                    ouvert = false;
                    preset = "";
                    AIDES.clear();
                    for (ServerPlayer j : Etat.participants(s)) quitter(s, j);
                    s.getPlayerList().broadcastSystemMessage(Component.literal("§6§l[Événement] §r§7L'événement est terminé, merci d'être venus !"), false);
                    return 1;
                }))
                // Préparer : l'organisateur entre seul et construit, l'événement reste fermé aux autres
                .then(Commands.literal("preparer").executes(ctx -> {
                    if (!organisateur(ctx)) return 0;
                    ServerPlayer j = joueur(ctx);
                    if (j == null) return 0;
                    MinecraftServer s = ctx.getSource().getServer();
                    rejoindre(s, j);
                    Outils.commande(s, "gamemode creative " + j.getScoreboardName());
                    dire(ctx, "§aMode préparation : tu es seul (l'événement est " + (ouvert ? "§cOUVERT§a" : "fermé") + "), en créatif."
                            + " §7/event ouvrir quand tout est prêt.");
                    return 1;
                }))
                // Programme affiché dans le launcher et sur le site
                .then(Commands.literal("planifier")
                        .then(Commands.argument("texte", StringArgumentType.greedyString())
                                .executes(Evenements::planifier)))
                .then(Commands.literal("annuler")
                        .then(Commands.argument("numero", IntegerArgumentType.integer(1)).executes(ctx -> {
                            if (!organisateur(ctx)) return 0;
                            MinecraftServer s = ctx.getSource().getServer();
                            try {
                                Programme.Soiree retiree = Programme.retirer(s, IntegerArgumentType.getInteger(ctx, "numero"));
                                if (retiree == null) {
                                    dire(ctx, "§cPas d'événement à ce numéro (voir /event programme).");
                                    return 0;
                                }
                                dire(ctx, "§7« " + retiree.titre() + " » retiré du programme.");
                            } catch (Exception e) {
                                dire(ctx, "§cImpossible d'enregistrer le programme.");
                                return 0;
                            }
                            ServerPlayer j = joueur(ctx);
                            Programme.publier(s, t -> Programme.dire(j, s, t));
                            return 1;
                        })))
                .then(Commands.literal("programme").executes(ctx -> {
                    var liste = Programme.aVenir(ctx.getSource().getServer());
                    if (liste.isEmpty()) dire(ctx, "§7Aucun événement prévu.");
                    for (int i = 0; i < liste.size(); i++) {
                        var e = liste.get(i);
                        dire(ctx, "§6" + (i + 1) + ". §e" + e.titre() + " §7— " + Programme.lisible(e.date())
                                + (e.description().isBlank() ? "" : " — " + e.description()));
                    }
                    return 1;
                }))
                .then(Commands.literal("carte")
                        .executes(ctx -> {
                            if (Etat.CARTES.isEmpty()) dire(ctx, "§7Aucune carte. Va sur ta carte et fais /event carte ajouter <nom>.");
                            for (String nom : Etat.CARTES.keySet()) {
                                dire(ctx, (nom.equals(Etat.carteActive) ? "§a▶ " : "§7• ") + "§e" + nom
                                        + (Etat.jeuDe(nom).equals("loupgarou") ? " §8(Loup-Garou)" : " §8(cache-cache)"));
                            }
                            return 1;
                        })
                        .then(Commands.literal("ajouter").then(Commands.argument("nom", StringArgumentType.word())
                                .executes(ctx -> ajouterCarte(ctx, null))
                                .then(Commands.argument("jeu", StringArgumentType.word())
                                        .suggests((ctx, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(java.util.List.of("cachecache", "loupgarou"), b))
                                        .executes(ctx -> ajouterCarte(ctx, StringArgumentType.getString(ctx, "jeu").toLowerCase(Locale.ROOT))))))
                        .then(Commands.literal("jeu").then(Commands.argument("nom", StringArgumentType.word())
                                .suggests((ctx, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Etat.CARTES.keySet(), b))
                                .then(Commands.argument("jeu", StringArgumentType.word())
                                        .suggests((ctx, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(java.util.List.of("cachecache", "loupgarou"), b))
                                        .executes(ctx -> {
                                            if (!organisateur(ctx)) return 0;
                                            String nom = StringArgumentType.getString(ctx, "nom").toLowerCase(Locale.ROOT);
                                            String jeu = StringArgumentType.getString(ctx, "jeu").toLowerCase(Locale.ROOT);
                                            if (!Etat.CARTES.containsKey(nom)) {
                                                dire(ctx, "§cCarte inconnue : " + nom + " (/event carte pour la liste).");
                                                return 0;
                                            }
                                            if (!jeu.equals("cachecache") && !jeu.equals("loupgarou")) {
                                                dire(ctx, "§cJeu inconnu : cachecache ou loupgarou.");
                                                return 0;
                                            }
                                            Etat.CARTES_JEU.put(nom, jeu);
                                            Etat.sauver(ctx.getSource().getServer());
                                            for (ServerPlayer p : ctx.getSource().getServer().getPlayerList().getPlayers()) envoyerEtat(p, false);
                                            dire(ctx, "§aCarte §e" + nom + " §arattachée au §e" + (jeu.equals("loupgarou") ? "Loup-Garou" : "cache-cache") + "§a.");
                                            return 1;
                                        }))))
                        .then(Commands.literal("choisir").then(Commands.argument("nom", StringArgumentType.word())
                                .suggests((ctx, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Etat.CARTES.keySet(), b))
                                .executes(ctx -> {
                                    if (!organisateur(ctx)) return 0;
                                    String nom = StringArgumentType.getString(ctx, "nom").toLowerCase(Locale.ROOT);
                                    if (!Etat.CARTES.containsKey(nom)) {
                                        dire(ctx, "§cCarte inconnue : " + nom + " (/event carte pour la liste).");
                                        return 0;
                                    }
                                    if (CacheCache.enCours() || LoupGarou.enCours()) {
                                        dire(ctx, "§cUne partie est en cours : arrête-la avant de changer de carte.");
                                        return 0;
                                    }
                                    MinecraftServer s = ctx.getSource().getServer();
                                    choisirCarte(s, nom);
                                    for (ServerPlayer p : Etat.participants(s)) {
                                        versApparition(s, p);
                                        Outils.titre(p, "§6" + nom, "§7Nouvelle carte");
                                    }
                                    dire(ctx, "§aCarte §e" + nom + " §achoisie : tout le monde y a été envoyé.");
                                    return 1;
                                })))
                        .then(Commands.literal("supprimer").then(Commands.argument("nom", StringArgumentType.word())
                                .suggests((ctx, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Etat.CARTES.keySet(), b))
                                .executes(ctx -> {
                                    if (!organisateur(ctx)) return 0;
                                    String nom = StringArgumentType.getString(ctx, "nom").toLowerCase(Locale.ROOT);
                                    Etat.CARTES_MONDE.remove(nom);
                                    Etat.CARTES_JEU.remove(nom);
                                    if (Etat.CARTES.remove(nom) == null) {
                                        dire(ctx, "§cCarte inconnue : " + nom);
                                        return 0;
                                    }
                                    if (nom.equals(Etat.carteActive)) Etat.carteActive = "";
                                    Etat.sauver(ctx.getSource().getServer());
                                    dire(ctx, "§7Carte §e" + nom + " §7supprimée.");
                                    return 1;
                                }))))
                .then(Commands.literal("nettoyer").executes(ctx -> {
                    // Retire tout sauf les joueurs, UNIQUEMENT dans le monde d'événement (jamais la survie)
                    if (!organisateur(ctx)) return 0;
                    // Le monde d'événement où se trouve l'organisateur, sinon celui de la carte choisie
                    ServerPlayer o = joueur(ctx);
                    var niveau = ctx.getSource().getServer().getLevel(o != null && estMonde(o.level().dimension())
                            ? o.level().dimension() : mondeActif());
                    if (niveau == null) return 0;
                    int n = 0;
                    for (var en : niveau.getAllEntities()) {
                        if (en instanceof net.minecraft.world.entity.player.Player || en instanceof net.minecraft.world.entity.Display.BlockDisplay) continue;
                        en.discard();
                        n++;
                    }
                    dire(ctx, "§aMonde d'événement nettoyé : " + n + " entité" + (n > 1 ? "s" : "") + " retirée" + (n > 1 ? "s" : "") + ".");
                    return 1;
                }))
                .then(Commands.literal("spawn").executes(ctx -> {
                    if (!organisateur(ctx)) return 0;
                    ServerPlayer j = joueur(ctx);
                    if (j == null || !Evenements.estMonde(j.level().dimension())) {
                        dire(ctx, "§cVa d'abord dans le monde d'événement (/event rejoindre).");
                        return 0;
                    }
                    Etat.spawnX = j.getX();
                    Etat.spawnY = j.getY();
                    Etat.spawnZ = j.getZ();
                    Etat.spawnYaw = j.getYRot();
                    Etat.sauver(ctx.getSource().getServer());
                    dire(ctx, "§aPoint d'apparition de l'événement placé ici.");
                    return 1;
                }))
                .then(Commands.literal("construire").executes(ctx -> {
                    ServerPlayer j = joueur(ctx);
                    if (j != null && !peutPreparer(j)) {
                        dire(ctx, "§cRéservé aux organisateurs et à leurs invités.");
                        return 0;
                    }
                    if (j == null || !Evenements.estMonde(j.level().dimension())) {
                        dire(ctx, "§cVa d'abord dans le monde d'événement (/event rejoindre).");
                        return 0;
                    }
                    boolean creatif = j.isCreative();
                    Outils.commande(ctx.getSource().getServer(), "gamemode " + (creatif ? "adventure " : "creative ") + j.getScoreboardName());
                    dire(ctx, creatif ? "§7Mode construction désactivé." : "§aMode construction : tu peux bâtir la carte. Refais /event construire pour arrêter.");
                    return 1;
                }))
                // Inviter quelqu'un à aider à préparer (entre avant l'ouverture, peut construire)
                .then(Commands.literal("inviter")
                        .then(Commands.argument("pseudo", StringArgumentType.word()).executes(ctx -> {
                            if (!organisateur(ctx)) return 0;
                            String nom = StringArgumentType.getString(ctx, "pseudo");
                            ServerPlayer invite = ctx.getSource().getServer().getPlayerList().getPlayerByName(nom);
                            if (invite == null) {
                                dire(ctx, "§c" + nom + " n'est pas connecté.");
                                return 0;
                            }
                            AIDES.add(invite.getScoreboardName().toLowerCase(Locale.ROOT));
                            invite.sendSystemMessage(Component.literal("§6§l[Événement] §r§e" + (joueur(ctx) == null ? "L'organisateur"
                                    : joueur(ctx).getScoreboardName()) + " §7t'invite à préparer l'événement avec lui. ")
                                    .append(Component.literal("§a§l[Rejoindre la préparation]").withStyle(st -> st.withClickEvent(
                                            new ClickEvent.RunCommand("/event rejoindre")))));
                            dire(ctx, "§a" + invite.getScoreboardName() + " est invité à préparer (il peut entrer et construire).");
                            return 1;
                        })))
                // Nommer ou retirer un organisateur (console, ou un organisateur en jeu)
                .then(Commands.literal("organisateur")
                        .then(Commands.argument("pseudo", StringArgumentType.word()).executes(ctx -> {
                            if (!organisateur(ctx)) return 0;
                            String p = StringArgumentType.getString(ctx, "pseudo").toLowerCase(Locale.ROOT);
                            boolean ajoute = Etat.ORGANISATEURS.add(p);
                            if (!ajoute) Etat.ORGANISATEURS.remove(p);
                            Etat.sauver(ctx.getSource().getServer());
                            dire(ctx, p + (ajoute ? " est maintenant organisateur." : " n'est plus organisateur.")
                                    + " Organisateurs : " + String.join(", ", Etat.ORGANISATEURS));
                            return 1;
                        }))));

        // Loup-Garou : /lg lancer [secondes de débat], /lg stop ; actions des joueurs depuis l'écran
        d.register(Commands.literal("lg")
                .then(Commands.literal("lancer")
                        .executes(ctx -> lancerLg(ctx, 90))
                        .then(Commands.argument("debat", IntegerArgumentType.integer(30, 600))
                                .executes(ctx -> lancerLg(ctx, IntegerArgumentType.getInteger(ctx, "debat")))))
                .then(Commands.literal("test")
                        .executes(ctx -> testLg(ctx, 60))
                        .then(Commands.argument("debat", IntegerArgumentType.integer(30, 600))
                                .executes(ctx -> testLg(ctx, IntegerArgumentType.getInteger(ctx, "debat")))))
                .then(Commands.literal("stop").executes(ctx -> {
                    if (!organisateur(ctx)) return 0;
                    LoupGarou.arreter(ctx.getSource().getServer());
                    return 1;
                }))
                .then(actionLg("vote", true)).then(actionLg("sonder", true)).then(actionLg("tuer", true))
                .then(actionLg("tirer", true)).then(actionLg("sauver", false)).then(actionLg("fini", false)));

        d.register(Commands.literal("cachecache")
                .then(Commands.literal("lancer")
                        .executes(ctx -> lancer(ctx, null, 30, 5, false))
                        .then(Commands.argument("chercheur", StringArgumentType.word())
                                .executes(ctx -> lancer(ctx, StringArgumentType.getString(ctx, "chercheur"), 30, 5, false))
                                .then(Commands.argument("secondes", IntegerArgumentType.integer(5, 300))
                                        .then(Commands.argument("minutes", IntegerArgumentType.integer(1, 60))
                                                .executes(ctx -> lancer(ctx, StringArgumentType.getString(ctx, "chercheur"),
                                                        IntegerArgumentType.getInteger(ctx, "secondes"),
                                                        IntegerArgumentType.getInteger(ctx, "minutes"), false))
                                                // « blocs » : les cachés se déguisent en blocs (Prop Hunt)
                                                .then(Commands.literal("blocs")
                                                        .executes(ctx -> lancer(ctx, StringArgumentType.getString(ctx, "chercheur"),
                                                                IntegerArgumentType.getInteger(ctx, "secondes"),
                                                                IntegerArgumentType.getInteger(ctx, "minutes"), true)))))))
                // Plusieurs manches : /cachecache soiree <chercheur|hasard> <s> <min> <manches> <hasard|actuelle> [blocs]
                .then(Commands.literal("soiree")
                        .then(Commands.argument("chercheur", StringArgumentType.word())
                                .then(Commands.argument("secondes", IntegerArgumentType.integer(5, 300))
                                        .then(Commands.argument("minutes", IntegerArgumentType.integer(1, 60))
                                                .then(Commands.argument("manches", IntegerArgumentType.integer(1, 10))
                                                        .then(Commands.argument("carte", StringArgumentType.word())
                                                                .executes(ctx -> soiree(ctx, false))
                                                                .then(Commands.literal("blocs").executes(ctx -> soiree(ctx, true)))))))))
                .then(Commands.literal("stop").executes(ctx -> {
                    if (!organisateur(ctx)) return 0;
                    CacheCache.stop(ctx.getSource().getServer());
                    return 1;
                })));
    }

    private static int planifier(CommandContext<CommandSourceStack> ctx) {
        if (!organisateur(ctx)) return 0;
        MinecraftServer s = ctx.getSource().getServer();
        // « 28/11 21:00 Titre | description » : jour et heure sont les deux premiers mots
        String[] morceaux = StringArgumentType.getString(ctx, "texte").trim().split("\\s+", 3);
        var date = morceaux.length < 3 ? null : Programme.lireDate(morceaux[0], morceaux[1]);
        if (date == null) {
            dire(ctx, "§cDate illisible. Exemples : /event planifier 05/12 21:00 Soirée cache-cache | Venez nombreux !"
                    + " — ou samedi 21h, demain 20h30.");
            return 0;
        }
        // « Titre | description »
        // « Titre | description | jeu=cachecache;mode=blocs;carte=manoir;s=30;m=5;auto=1 » (les deux derniers facultatifs)
        String[] parties = morceaux[2].split("\\|", 3);
        String titre = parties[0].trim();
        String description = parties.length > 1 ? parties[1].trim() : "";
        var options = Programme.lireReglages(parties.length > 2 ? parties[2] : "");
        String jeu = options.getOrDefault("jeu", "");
        boolean auto = "1".equals(options.get("auto"));
        options.remove("jeu");
        options.remove("auto");
        StringBuilder reglages = new StringBuilder();
        options.forEach((k, v) -> reglages.append(reglages.isEmpty() ? "" : ";").append(k).append('=').append(v));
        try {
            Programme.ajouter(s, date, titre, description, jeu, reglages.toString(), auto);
        } catch (Exception e) {
            dire(ctx, "§cImpossible d'enregistrer le programme.");
            return 0;
        }
        dire(ctx, "§a« " + titre + " » prévu " + Programme.lisible(date.toOffsetDateTime().toString())
                + (jeu.isEmpty() ? "" : " §7(" + Programme.nomDuJeu(jeu) + ")")
                + (auto ? ". §7Ouverture automatique à l'heure." : ".") + " §7Publication…");
        ServerPlayer j = joueur(ctx);
        Programme.publier(s, t -> Programme.dire(j, s, t));
        return 1;
    }

    // ---------- Soirée préparée à l'avance ----------

    /** Réglages du jeu préparé pour la soirée en cours (« jeu=cachecache;mode=blocs;s=30;m=5 »), lus par l'écran. */
    static String preset = "";

    /** Ouverture automatique à l'heure prévue (programme). */
    static void ouvrirSoiree(MinecraftServer serveur, Programme.Soiree soiree) {
        if (ouvert) return;
        ouvert = true;
        annonce = soiree.titre();
        appliquerReglages(serveur, soiree);
        serveur.getPlayerList().broadcastSystemMessage(invitation(), false);
        for (ServerPlayer p : serveur.getPlayerList().getPlayers()) {
            Outils.titre(p, "§6" + soiree.titre(), "§7L'événement commence ! Clique sur [Rejoindre] dans le chat");
            envoyerEtat(p, false);
        }
    }

    /** La carte et le jeu préparés deviennent ceux de l'événement (l'organisateur n'a plus qu'à lancer). */
    static void appliquerReglages(MinecraftServer serveur, Programme.Soiree soiree) {
        var r = Programme.lireReglages(soiree.reglages());
        String carte = r.getOrDefault("carte", "");
        if (!carte.isEmpty() && Etat.CARTES.containsKey(carte)) choisirCarte(serveur, carte);
        preset = soiree.jeu().isEmpty() ? "" : "jeu=" + soiree.jeu() + (soiree.reglages().isEmpty() ? "" : ";" + soiree.reglages());
    }

    private static int ouvrir(CommandContext<CommandSourceStack> ctx, String message) {
        if (!organisateur(ctx)) return 0;
        // Sans message : le titre de l'événement prévu maintenant (s'il y en a un)
        if (message.isBlank()) {
            var prochains = Programme.aVenir(ctx.getSource().getServer());
            if (!prochains.isEmpty() && java.time.ZonedDateTime.parse(prochains.get(0).date())
                    .isBefore(java.time.ZonedDateTime.now(Programme.FUSEAU).plusHours(1))) {
                message = prochains.get(0).titre();
                appliquerReglages(ctx.getSource().getServer(), prochains.get(0));
            }
        }
        ouvert = true;
        annonce = message;
        ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(invitation(), false);
        return 1;
    }

    private static int soiree(CommandContext<CommandSourceStack> ctx, boolean blocs) {
        if (!organisateur(ctx)) return 0;
        String chercheur = StringArgumentType.getString(ctx, "chercheur");
        if ("hasard".equalsIgnoreCase(chercheur)) chercheur = null;
        String erreur = CacheCache.soiree(ctx.getSource().getServer(), chercheur,
                IntegerArgumentType.getInteger(ctx, "secondes"), IntegerArgumentType.getInteger(ctx, "minutes"),
                IntegerArgumentType.getInteger(ctx, "manches"), "hasard".equalsIgnoreCase(StringArgumentType.getString(ctx, "carte")), blocs);
        if (erreur != null) { dire(ctx, "§c" + erreur); return 0; }
        return 1;
    }

    private static int lancer(CommandContext<CommandSourceStack> ctx, String chercheur, int secondes, int minutes, boolean blocs) {
        if (!organisateur(ctx)) return 0;
        if ("hasard".equalsIgnoreCase(chercheur)) chercheur = null; // depuis l'écran : chercheur au hasard
        String erreur = CacheCache.soiree(ctx.getSource().getServer(), chercheur, secondes, minutes, 1, false, blocs);
        if (erreur != null) {
            dire(ctx, "§c" + erreur);
            return 0;
        }
        return 1;
    }
}
