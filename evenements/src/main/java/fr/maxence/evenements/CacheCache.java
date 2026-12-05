package fr.maxence.evenements;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Cache-cache : un chercheur (aveuglé et immobile pendant que les autres se cachent),
 * chaque caché touché rejoint les chercheurs. Les cachés gagnent s'il en reste à la fin du temps.
 */
final class CacheCache {
    private CacheCache() {}

    private enum Phase { AUCUNE, CACHE, CHERCHE }

    private static final String BARRE = "evenements:jeu";
    private static final String EQUIPE = "cachecache";

    private static Phase phase = Phase.AUCUNE;

    // ---------- Soirée en plusieurs manches ----------
    private static int manche = 1, manches = 1, attente = 0;
    private static boolean carteHasard = false;
    private static int secondesSoiree = 30, minutesSoiree = 5;
    private static boolean blocsSoiree = false;
    private static UUID premierTrouve;
    private static String carteSuivante = "";
    /** Points de la soirée et de la manche en cours (par pseudo). */
    private static final java.util.Map<String, Integer> SCORES = new java.util.LinkedHashMap<>();
    private static final java.util.Map<String, Integer> POINTS = new java.util.LinkedHashMap<>();
    private static final int ENTRE_MANCHES = 10; // secondes d'écran de victoire avant la manche suivante
    private static final Set<UUID> CHERCHEURS = new LinkedHashSet<>();
    private static final Set<UUID> CACHES = new LinkedHashSet<>();
    private static int ticksRestants;
    private static int dureeCherche;
    private static boolean brillent;
    /** Cachés qui brillent en ce moment (chercheur proche ou fin de partie). */
    private static final Set<UUID> BRILLANTS = new LinkedHashSet<>();
    private static final int DISTANCE_BRILLE = 5, FIN_BRILLANTE = 10, MINUTE_PROXIMITE = 60;
    private static boolean blocs; // mode « blocs » : les cachés se déguisent en blocs (Prop Hunt)

    static boolean enCours() {
        return phase != Phase.AUCUNE;
    }

    /** Clic droit sur sa propre boîte de bloc : on prend l'apparence du bloc visé derrière. */
    static boolean choisirBlocDepuisBoite(MinecraftServer serveur, ServerPlayer j, net.minecraft.world.entity.Entity boite) {
        return blocs && enCours() && CACHES.contains(j.getUUID()) && Deguisement.choisirDepuisBoite(serveur, j, boite);
    }

    /** Clic droit sur un bloc pendant une partie « blocs » : le caché prend son apparence. */
    static boolean choisirBloc(MinecraftServer serveur, ServerPlayer j, net.minecraft.core.BlockPos pos) {
        return blocs && enCours() && CACHES.contains(j.getUUID()) && Deguisement.choisir(serveur, j, pos);
    }

    /** Soirée en plusieurs manches (carte tirée au hasard à chaque manche si demandé). */
    static String soiree(MinecraftServer serveur, String nomChercheur, int secondesCache, int minutes, int nbManches,
                         boolean hasard, boolean modeBlocs) {
        if (enCours()) return "Une partie est déjà en cours (/cachecache stop pour l'arrêter).";
        attente = 0;
        SCORES.clear();
        manche = 1;
        manches = Math.max(1, Math.min(10, nbManches));
        carteHasard = hasard;
        secondesSoiree = secondesCache;
        minutesSoiree = minutes;
        blocsSoiree = modeBlocs;
        if (hasard) {
            String c = carteAuHasard(serveur);
            if (c != null) Evenements.choisirCarte(serveur, c);
        }
        String erreur = lancer(serveur, nomChercheur, secondesCache, minutes, modeBlocs);
        if (erreur != null) manches = 1;
        return erreur;
    }

    /** Une carte de cache-cache au hasard, si possible différente de celle du moment. */
    private static String carteAuHasard(MinecraftServer serveur) {
        List<String> liste = new java.util.ArrayList<>();
        for (String c : Etat.CARTES.keySet()) if (Etat.jeuDe(c).equals("cachecache")) liste.add(c);
        if (liste.size() > 1) liste.remove(Etat.carteActive);
        if (liste.isEmpty()) return null;
        return liste.get(serveur.overworld().getRandom().nextInt(liste.size()));
    }

    /** Stop de l'organisateur : fin de la manche et de la soirée (podium). */
    static void stop(MinecraftServer serveur) {
        manches = manche;
        if (enCours()) terminer(serveur, false);
        else if (attente > 0) {
            attente = 0;
            podium(serveur);
        }
    }

    /** Lance une partie avec tous les joueurs présents dans le monde d'événement. Renvoie un message d'erreur, ou null. */
    static String lancer(MinecraftServer serveur, String nomChercheur, int secondesCache, int minutes, boolean modeBlocs) {
        if (enCours()) return "Une partie est déjà en cours (/cachecache stop pour l'arrêter).";
        List<ServerPlayer> joueurs = Etat.participants(serveur);
        if (joueurs.size() < 2) return "Il faut au moins 2 joueurs dans le monde d'événement.";
        ServerPlayer chercheur = null;
        if (nomChercheur != null) {
            for (ServerPlayer j : joueurs) if (j.getScoreboardName().equalsIgnoreCase(nomChercheur)) chercheur = j;
            if (chercheur == null) return nomChercheur + " n'est pas dans le monde d'événement.";
        } else {
            chercheur = joueurs.get(serveur.overworld().getRandom().nextInt(joueurs.size()));
        }
        CHERCHEURS.clear();
        CACHES.clear();
        POINTS.clear();
        premierTrouve = null;
        for (ServerPlayer j : joueurs) POINTS.put(j.getScoreboardName(), 0);
        CHERCHEURS.add(chercheur.getUUID());
        for (ServerPlayer j : joueurs) if (j != chercheur) CACHES.add(j.getUUID());

        dureeCherche = minutes * 60 * 20;
        ticksRestants = secondesCache * 20;
        brillent = false;
        BRILLANTS.clear();
        blocs = modeBlocs;
        phase = Phase.CACHE;
        Deguisement.toutRetirer(serveur);

        // Tout le monde au point de départ, pseudos cachés (sinon on les voit à travers les murs)
        Outils.commande(serveur, "team remove " + EQUIPE);
        Outils.commande(serveur, "team add " + EQUIPE);
        Outils.commande(serveur, "team modify " + EQUIPE + " nametagVisibility never");
        Outils.commande(serveur, "team modify " + EQUIPE + " collisionRule never");
        // Même équipe : sans ça, on voit les invisibles en transparence (et donc les cachés « blocs »)
        Outils.commande(serveur, "team modify " + EQUIPE + " seeFriendlyInvisibles false");
        for (ServerPlayer j : joueurs) {
            Evenements.versApparition(serveur, j);
            Outils.commande(serveur, "team join " + EQUIPE + " " + j.getScoreboardName());
            Outils.commande(serveur, "effect clear " + j.getScoreboardName() + " minecraft:glowing");
        }
        // Chaque caché reçoit une cloche : clic droit = faire du bruit (toutes les 5 s au plus)
        for (UUID id : CACHES) {
            ServerPlayer c = serveur.getPlayerList().getPlayer(id);
            if (c == null) continue;
            Outils.commande(serveur, "clear " + c.getScoreboardName() + " minecraft:bell");
            Outils.commande(serveur, "give " + c.getScoreboardName() + " minecraft:bell 1");
            c.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    "§6[Cache-cache] §7Touche §eR §7(ou clic droit avec ta cloche) pour faire du bruit, même transformé en bloc. Tu fais aussi un petit bruit toutes les "
                            + BRUIT_AUTO + " s."));
        }
        String nom = chercheur.getScoreboardName();
        Outils.commande(serveur, "effect give " + nom + " minecraft:blindness " + (secondesCache + 2) + " 0 true");
        figer(serveur, nom, true); // ni marcher ni sauter (la lenteur laissait avancer en sautant)

        Outils.commande(serveur, "bossbar remove " + BARRE);
        Outils.commande(serveur, "bossbar add " + BARRE + " " + Outils.texte("Cache-cache"));
        Outils.commande(serveur, "bossbar set " + BARRE + " players @a[tag=" + Evenements.TAG + "]");
        Outils.commande(serveur, "bossbar set " + BARRE + " color yellow");
        Outils.commande(serveur, "bossbar set " + BARRE + " max " + Math.max(1, ticksRestants / 20));

        for (ServerPlayer j : joueurs) {
            if (j == chercheur) Outils.titre(j, "§cTu cherches !", "§7Compte jusqu'à " + secondesCache + "…");
            else if (blocs) Outils.titre(j, "§aDeviens un bloc !", "§7Clic droit sur un bloc pour le copier");
            else Outils.titre(j, "§aCache-toi !", "§7" + nom + " arrive dans " + secondesCache + " s");
            Outils.son(serveur, j, "minecraft:block.note_block.pling");
        }
        if (blocs) {
            for (UUID id : CACHES) {
                ServerPlayer j = serveur.getPlayerList().getPlayer(id);
                if (j != null) Deguisement.ajouter(serveur, j);
            }
            Outils.message(joueurs, "§6§l[Cache-cache blocs] §r§e" + nom + " §7cherche. §7" + CACHES.size()
                    + " cachés déguisés en blocs, " + minutes + " min de recherche.");
            Outils.message(joueurs, "§7Cachés : §eclic droit §7sur un bloc pour en prendre l'apparence, §eaccroupis-toi §7pour te figer sur la grille (encore une fois pour bouger)."
                    + " Chercheurs : §etapez §7les blocs suspects !");
        } else {
            Outils.message(joueurs, "§6§l[Cache-cache] §r§e" + nom + " §7cherche. §7" + CACHES.size()
                    + " cachés, " + minutes + " min de recherche. Un coup de poing sur un caché = trouvé !");
        }
        return null;
    }

    static void tick(MinecraftServer serveur) {
        if (attente > 0 && !enCours()) {
            if (--attente == 0) mancheSuivante(serveur);
            return;
        }
        if (!enCours()) return;
        if (blocs) Deguisement.tick(serveur);
        ticksRestants--;
        if (ticksRestants % 20 == 0) majBarre(serveur);
        // Fin des étourdissements
        if (!ETOURDIS.isEmpty()) {
            int t = serveur.getTickCount();
            ETOURDIS.entrySet().removeIf(e -> {
                if (t < e.getValue()) return false;
                ServerPlayer c = serveur.getPlayerList().getPlayer(e.getKey());
                if (c != null) figer(serveur, c.getScoreboardName(), false);
                return true;
            });
        }
        // Toutes les 30 s pendant la recherche, chaque caché fait un petit bruit tout seul
        // … et pendant les 30 dernières secondes : plus fort et toutes les 5 s
        boolean finale = ticksRestants <= FIN_BRUYANTE * 20;
        if (phase == Phase.CHERCHE && ticksRestants > 0 && ticksRestants % ((finale ? 5 : BRUIT_AUTO) * 20) == 0) {
            for (UUID id : CACHES) {
                ServerPlayer c = serveur.getPlayerList().getPlayer(id);
                if (c != null) bruit(serveur, c, false, finale ? 3.0 : 1.6);
            }
        }

        if (ticksRestants > 0) return;
        if (phase == Phase.CACHE) {
            phase = Phase.CHERCHE;
            for (UUID id : CHERCHEURS) {
                ServerPlayer c = serveur.getPlayerList().getPlayer(id);
                if (c != null) figer(serveur, c.getScoreboardName(), false);
            }
            ticksRestants = dureeCherche;
            Outils.commande(serveur, "bossbar set " + BARRE + " max " + Math.max(1, dureeCherche / 20));
            Outils.commande(serveur, "bossbar set " + BARRE + " color red");
            List<ServerPlayer> joueurs = Etat.participants(serveur);
            Outils.titre(joueurs, "§cC'est parti !", "§7Les chercheurs sont lâchés");
            for (ServerPlayer j : joueurs) Outils.son(serveur, j, "minecraft:entity.ender_dragon.growl");
        } else {
            terminer(serveur, false);
        }
    }

    private static void majBarre(MinecraftServer serveur) {
        int s = Math.max(0, ticksRestants / 20);
        String temps = String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
        String titre = phase == Phase.CACHE
                ? "Cachez-vous ! " + temps
                : "" + noms(serveur, CHERCHEURS) + "  •  Cachés restants : " + CACHES.size() + "  •  " + temps;
        Outils.commande(serveur, "bossbar set " + BARRE + " name " + Outils.texte(titre));
        Outils.commande(serveur, "bossbar set " + BARRE + " value " + s);
        Outils.commande(serveur, "bossbar set " + BARRE + " players @a[tag=" + Evenements.TAG + "]");
        if (phase == Phase.CHERCHE && !brillent && s <= FIN_BRUYANTE && dureeCherche > FIN_BRUYANTE * 20) {
            brillent = true;
            Outils.titre(Etat.participants(serveur), "§e" + FIN_BRUYANTE + " dernières secondes !", "§7Les cachés font plus de bruit");
        }
    }

    /**
     * Brillance des cachés (vue par tout le monde) : pendant la dernière minute, un caché brille quand un chercheur
     * passe à moins de DISTANCE_BRILLE blocs ; tous brillent en continu pendant les FIN_BRILLANTE dernières secondes.
     */
    private static void brillance(MinecraftServer serveur) {
        boolean fin = ticksRestants <= FIN_BRILLANTE * 20;
        for (UUID id : CACHES) {
            ServerPlayer c = serveur.getPlayerList().getPlayer(id);
            if (c == null) continue;
            boolean proche = fin;
            if (!proche && ticksRestants <= MINUTE_PROXIMITE * 20) { // brillance de proximité : seulement la dernière minute
                for (UUID ch : CHERCHEURS) {
                    ServerPlayer p = serveur.getPlayerList().getPlayer(ch);
                    if (p != null && p.level() == c.level() && p.distanceToSqr(c) <= DISTANCE_BRILLE * DISTANCE_BRILLE) { proche = true; break; }
                }
            }
            boolean avant = BRILLANTS.contains(id);
            if (proche == avant) continue;
            if (proche) BRILLANTS.add(id); else BRILLANTS.remove(id);
            if (blocs && Deguisement.deguise(c)) {
                Deguisement.briller(serveur, c, proche); // seul le bloc brille (pas la silhouette du joueur invisible)
            } else {
                Outils.commande(serveur, proche ? "effect give " + c.getScoreboardName() + " minecraft:glowing infinite 0 true"
                        : "effect clear " + c.getScoreboardName() + " minecraft:glowing");
            }
        }
    }

    private static String noms(MinecraftServer serveur, Set<UUID> ids) {
        List<String> noms = new ArrayList<>();
        for (UUID id : ids) {
            ServerPlayer j = serveur.getPlayerList().getPlayer(id);
            if (j != null) noms.add(j.getScoreboardName());
        }
        return String.join(", ", noms);
    }

    /** Un joueur en frappe un autre. Renvoie vrai si c'était un coup de cache-cache (le coup est alors annulé). */
    static boolean touche(MinecraftServer serveur, ServerPlayer attaquant, ServerPlayer cible) {
        if (phase != Phase.CHERCHE) return enCours();
        if (!CHERCHEURS.contains(attaquant.getUUID()) || !CACHES.remove(cible.getUUID())) return true;
        CHERCHEURS.add(cible.getUUID());
        Outils.commande(serveur, "clear " + cible.getScoreboardName() + " minecraft:bell");
        attaquant.setHealth(Math.min(attaquant.getMaxHealth(), attaquant.getHealth() + 6f)); // trouvé : +3 cœurs
        if (premierTrouve == null) premierTrouve = cible.getUUID(); // chercheur de la manche suivante
        POINTS.merge(attaquant.getScoreboardName(), 1, Integer::sum);
        Deguisement.retirer(serveur, cible);
        Outils.commande(serveur, "effect clear " + cible.getScoreboardName() + " minecraft:glowing");
        List<ServerPlayer> joueurs = Etat.participants(serveur);
        Outils.message(joueurs, "§6§l[Cache-cache] §r§e" + cible.getScoreboardName() + " §7a été trouvé par §e"
                + attaquant.getScoreboardName() + " §7! (" + CACHES.size() + " restant" + (CACHES.size() > 1 ? "s" : "") + ")");
        Outils.titre(cible, "§cTrouvé !", "§7Tu cherches avec eux maintenant");
        for (ServerPlayer j : joueurs) Outils.son(serveur, j, "minecraft:entity.experience_orb.pickup");
        majBarre(serveur);
        if (CACHES.isEmpty()) terminer(serveur, true);
        return true;
    }

    /** Un joueur part (déconnexion ou /event quitter) : on le retire de la partie. */
    static void retirer(MinecraftServer serveur, ServerPlayer joueur) {
        if (!enCours()) return;
        CACHES.remove(joueur.getUUID());
        CHERCHEURS.remove(joueur.getUUID());
        figer(serveur, joueur.getScoreboardName(), false);
        Deguisement.retirer(serveur, joueur);
        Outils.commande(serveur, "team leave " + joueur.getScoreboardName());
        Outils.commande(serveur, "bossbar set " + BARRE + " players @a[tag=" + Evenements.TAG + "]");
        if (CHERCHEURS.isEmpty() || CACHES.isEmpty()) terminer(serveur, CACHES.isEmpty());
    }

    static void terminer(MinecraftServer serveur, boolean chercheursGagnent) {
        if (!enCours()) return;
        List<ServerPlayer> joueurs = Etat.participants(serveur);
        if (chercheursGagnent) {
            Outils.titre(joueurs, "§cLes chercheurs gagnent !", "§7Tout le monde a été trouvé");
            Outils.message(joueurs, "§6§l[Cache-cache] §r§7Fin de partie : §ctous trouvés §7!");
        } else {
            String gagnants = noms(serveur, CACHES);
            Outils.titre(joueurs, "§aLes cachés gagnent !", "§7" + gagnants);
            Outils.message(joueurs, "§6§l[Cache-cache] §r§7Fin de partie : §a" + gagnants + " §7n'ont jamais été trouvés !");
        }
        for (ServerPlayer j : joueurs) {
            Outils.son(serveur, j, "minecraft:ui.toast.challenge_complete");
            Outils.commande(serveur, "effect clear " + j.getScoreboardName() + " minecraft:glowing");
            Outils.commande(serveur, "effect clear " + j.getScoreboardName() + " minecraft:blindness");
            Outils.commande(serveur, "effect clear " + j.getScoreboardName() + " minecraft:slowness");
        }
        // Points de la manche : +3 par caché jamais trouvé, +1 par caché trouvé (déjà comptés)
        java.util.Map<String, String> detail = new java.util.LinkedHashMap<>();
        for (UUID id : CACHES) {
            ServerPlayer c = serveur.getPlayerList().getPlayer(id);
            if (c == null) continue;
            POINTS.merge(c.getScoreboardName(), 3, Integer::sum);
            detail.put(c.getScoreboardName(), "jamais trouvé");
        }
        POINTS.forEach((nom, p) -> SCORES.merge(nom, p, Integer::sum));
        String carte = Etat.carteActive;
        arreter(serveur);
        feuxDArtifice(serveur, joueurs);
        if (manche >= manches || Etat.participants(serveur).size() < 2) {
            podium(serveur);
            return;
        }
        // Résultat de la manche, puis la suivante dans 10 s
        List<String> gagnants = new java.util.ArrayList<>();
        if (chercheursGagnent) {
            POINTS.entrySet().stream().filter(e -> e.getValue() > 0).sorted((a, b) -> b.getValue() - a.getValue())
                    .forEach(e -> gagnants.add(e.getKey() + "|+" + e.getValue() + " pt" + (e.getValue() > 1 ? "s" : "")
                            + "|" + e.getValue() + " trouvé" + (e.getValue() > 1 ? "s" : "")));
        } else {
            detail.forEach((nom, d) -> gagnants.add(nom + "|+" + POINTS.getOrDefault(nom, 3) + " pts|" + d));
        }
        carteSuivante = carteHasard ? carteAuHasard(serveur) : carte;
        if (carteSuivante == null) carteSuivante = carte;
        int restants = detail.size();
        String sous = chercheursGagnent ? "Tout le monde a été trouvé"
                : restants + " caché" + (restants > 1 ? "s" : "") + " jamais trouvé" + (restants > 1 ? "s" : "") + " en " + minutesSoiree + " min";
        String suivant = "Manche " + (manche + 1) + " dans " + ENTRE_MANCHES + " s · "
                + (carteHasard ? "carte tirée au hasard : " : "carte : ") + carteSuivante;
        attente = ENTRE_MANCHES * 20;
        envoyerVictoire(serveur, new Paquets.Victoire("MANCHE " + manche + " / " + manches + " · " + carte.toUpperCase(java.util.Locale.ROOT),
                chercheursGagnent ? "LES CHERCHEURS GAGNENT !" : "LES CACHÉS GAGNENT !", sous,
                chercheursGagnent ? 0xFFE84D4D : 0xFF5BD16B, gagnants, classement(), suivant, false, ENTRE_MANCHES));
    }

    private static void mancheSuivante(MinecraftServer serveur) {
        manche++;
        if (!carteSuivante.isEmpty() && Etat.CARTES.containsKey(carteSuivante)) Evenements.choisirCarte(serveur, carteSuivante);
        ServerPlayer suivant = premierTrouve == null ? null : serveur.getPlayerList().getPlayer(premierTrouve);
        String nom = suivant != null && Etat.participants(serveur).contains(suivant) ? suivant.getScoreboardName() : null;
        String erreur = lancer(serveur, nom, secondesSoiree, minutesSoiree, blocsSoiree);
        if (erreur != null) {
            Outils.message(Etat.participants(serveur), "§6§l[Cache-cache] §r§c" + erreur);
            podium(serveur);
        }
    }

    /** Classement de la soirée, du meilleur au moins bon : « nom|total ». */
    private static List<String> classement() {
        List<String> l = new java.util.ArrayList<>();
        SCORES.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).forEach(e -> l.add(e.getKey() + "|" + e.getValue()));
        return l;
    }

    /** Fin de soirée : podium pour tout le monde. */
    private static void podium(MinecraftServer serveur) {
        List<String> c = classement();
        String gagnant = c.isEmpty() ? "Personne" : c.get(0).split("\\|")[0];
        envoyerVictoire(serveur, new Paquets.Victoire(manches > 1 ? "FIN DES " + manches + " MANCHES" : "FIN DE LA PARTIE",
                gagnant.toUpperCase(java.util.Locale.ROOT) + " GAGNE !", "", 0xFFF5C542, List.of(), c, "", true, 15));
        manches = 1;
        manche = 1;
    }

    private static void envoyerVictoire(MinecraftServer serveur, Paquets.Victoire v) {
        // Un joueur resté sur une vieille version du mod ne connaît pas ce message : on ne lui envoie pas
        // (sinon erreur, et la manche suivante n'était jamais programmée).
        for (ServerPlayer j : Etat.participants(serveur)) {
            try {
                if (j.connection.hasChannel(Paquets.Victoire.TYPE)) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(j, v);
            } catch (RuntimeException e) {
                Evenements.LOGGER.warn("Écran de victoire non envoyé à {}", j.getScoreboardName(), e);
            }
        }
    }

    /** De vraies fusées en l'air (haut, pour ne blesser personne) autour de chaque joueur. */
    private static void feuxDArtifice(MinecraftServer serveur, List<ServerPlayer> joueurs) {
        int[] couleurs = {16106818, 6017387, 16735370, 8176895, 16777215};
        var hasard = serveur.overworld().getRandom();
        for (ServerPlayer j : joueurs) {
            for (int i = 0; i < 3; i++) {
                int c = couleurs[hasard.nextInt(couleurs.length)];
                Outils.commande(serveur, String.format(java.util.Locale.ROOT,
                        "execute at %s run summon minecraft:firework_rocket ~%d ~%d ~%d {LifeTime:%d,FireworksItem:{id:\"minecraft:firework_rocket\",count:1,"
                                + "components:{\"minecraft:fireworks\":{flight_duration:1,explosions:[{shape:\"large_ball\",colors:[I;%d],has_twinkle:true,has_trail:true}]}}}}",
                        j.getScoreboardName(), hasard.nextInt(13) - 6, 12 + hasard.nextInt(4), hasard.nextInt(13) - 6, 2 + hasard.nextInt(10), c));
            }
        }
    }

    private static final int BRUIT_AUTO = 30, FIN_BRUYANTE = 30;
    private static final String[] BRUITS = {"minecraft:entity.chicken.ambient", "minecraft:entity.cat.ambient",
            "minecraft:entity.villager.ambient", "minecraft:entity.parrot.ambient", "minecraft:entity.pig.ambient",
            "minecraft:entity.fox.ambient", "minecraft:block.note_block.bell"};

    private static final java.util.Map<UUID, Integer> DERNIER_BRUIT = new java.util.HashMap<>();
    private static final java.util.Map<UUID, Integer> DERNIER_RATE = new java.util.HashMap<>();

    static boolean chercheurEnPartie(ServerPlayer j) {
        return phase == Phase.CHERCHE && CHERCHEURS.contains(j.getUUID());
    }

    /**
     * Chercheur qui frappe dans le vide ou un bloc (pas un caché) : -1 cœur. À son dernier cœur,
     * chaque coup raté l'étourdit 3 s (aveugle et bloqué). Trouver un caché rend 3 cœurs.
     */
    static void coupRate(MinecraftServer serveur, ServerPlayer j) {
        if (!chercheurEnPartie(j)) return;
        int t = serveur.getTickCount();
        Integer avant = DERNIER_RATE.get(j.getUUID());
        if (avant != null && t - avant < 8) return; // pas plus de 2-3 pénalités par seconde
        DERNIER_RATE.put(j.getUUID(), t);
        if (j.getHealth() > 2.5f) {
            j.setHealth(j.getHealth() - 2f);
            Outils.commande(serveur, "execute at " + j.getScoreboardName() + " run playsound minecraft:entity.player.hurt master " + j.getScoreboardName() + " ~ ~ ~ 0.8 1");
            j.sendSystemMessage(net.minecraft.network.chat.Component.literal("§cRaté ! §7-1 cœur"), true);
        } else {
            String nom = j.getScoreboardName();
            Outils.commande(serveur, "effect give " + nom + " minecraft:blindness 3 0 true");
            figer(serveur, nom, true);
            DERNIER_RATE.put(j.getUUID(), t + 52); // pas de nouveau coup compté pendant l'étourdissement
            ETOURDIS.put(j.getUUID(), t + 60);
            j.sendSystemMessage(net.minecraft.network.chat.Component.literal("§cÉtourdi 3 s ! §7Trouve quelqu'un pour te soigner"), true);
        }
    }

    private static final java.util.Map<UUID, Integer> ETOURDIS = new java.util.HashMap<>();

    /** Touche R (cache-cache) : le caché fait du bruit, 5 s entre deux. */
    static void toucheBruit(MinecraftServer serveur, ServerPlayer j) {
        if (!enCours() || !CACHES.contains(j.getUUID())) return;
        int t = serveur.getTickCount();
        Integer avant = DERNIER_BRUIT.get(j.getUUID());
        if (avant != null && t - avant < 100) {
            j.sendSystemMessage(net.minecraft.network.chat.Component.literal("§7Attends encore " + (5 - (t - avant) / 20) + " s"), true);
            return;
        }
        DERNIER_BRUIT.put(j.getUUID(), t);
        bruit(serveur, j, true);
    }

    /** Clic droit avec la cloche : le caché fait du bruit. Renvoie vrai si la cloche a servi. */
    static boolean cloche(MinecraftServer serveur, ServerPlayer j) {
        if (!enCours() || !CACHES.contains(j.getUUID())) return false;
        bruit(serveur, j, true);
        return true;
    }

    /** Un bruit à la position du caché, entendu par tout le monde autour (≈ 25 blocs). */
    private static void bruit(MinecraftServer serveur, ServerPlayer c, boolean cloche) {
        bruit(serveur, c, cloche, 1.6);
    }

    /** volume 1,6 ≈ 25 blocs ; 3 ≈ 48 blocs. */
    private static void bruit(MinecraftServer serveur, ServerPlayer c, boolean cloche, double volume) {
        String son = cloche ? "minecraft:block.bell.use" : BRUITS[serveur.overworld().getRandom().nextInt(BRUITS.length)];
        Outils.commande(serveur, String.format(java.util.Locale.ROOT, "execute at %s run playsound %s master @a ~ ~ ~ %.1f 1",
                c.getScoreboardName(), son, volume));
        c.sendSystemMessage(net.minecraft.network.chat.Component.literal(cloche ? "§eDing ! Tu as fait du bruit" : "§7Tu as fait un petit bruit…"), true);
    }

    /** Chercheur bloqué sur place pendant que les autres se cachent : vitesse et saut à zéro (ou remis par défaut). */
    static void figer(MinecraftServer serveur, String nom, boolean fige) {
        for (String a : new String[]{"minecraft:movement_speed", "minecraft:jump_strength"}) {
            Outils.commande(serveur, "attribute " + nom + " " + a + (fige ? " base set 0" : " base reset"));
        }
    }

    /** Arrête net (sans annonce de gagnant). */
    static void arreter(MinecraftServer serveur) {
        for (ServerPlayer p : Etat.participants(serveur)) p.setHealth(p.getMaxHealth()); // vie rendue
        ETOURDIS.clear();
        DERNIER_RATE.clear();
        Outils.commande(serveur, "clear @a[tag=" + Evenements.TAG + "] minecraft:bell");
        for (UUID id : CHERCHEURS) {
            ServerPlayer c = serveur.getPlayerList().getPlayer(id);
            if (c != null) figer(serveur, c.getScoreboardName(), false);
        }
        phase = Phase.AUCUNE;
        blocs = false;
        Deguisement.toutRetirer(serveur);
        CHERCHEURS.clear();
        CACHES.clear();
        Outils.commande(serveur, "bossbar remove " + BARRE);
        Outils.commande(serveur, "team remove " + EQUIPE);
    }
}
