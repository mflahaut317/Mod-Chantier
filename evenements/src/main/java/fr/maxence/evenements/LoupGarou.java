package fr.maxence.evenements;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Loup-Garou : le serveur est le maître du jeu. Il distribue les rôles, enchaîne les nuits (loups, voyante, sorcière)
 * et les jours (débat en vocal, vote), révèle les rôles des morts et annonce la victoire. Les joueurs agissent
 * depuis l'écran Loup-Garou (commandes /lg …). Les morts passent spectateurs.
 */
final class LoupGarou {
    private LoupGarou() {}

    enum Role {
        LOUP("Loup-Garou", true), VILLAGEOIS("Villageois", false), VOYANTE("Voyante", false),
        SORCIERE("Sorcière", false), CHASSEUR("Chasseur", false);

        final String nom;
        final boolean loup;

        Role(String nom, boolean loup) {
            this.nom = nom;
            this.loup = loup;
        }
    }

    enum Phase { AUCUNE, ROLES, LOUPS, VOYANTE, SORCIERE, AUBE, CHASSEUR, DEBAT, VOTE, ELIMINATION, FIN }

    private static Phase phase = Phase.AUCUNE;
    private static Phase apresChasseur = Phase.DEBAT;
    private static int ticks;
    private static int nuit;
    private static int dureeDebat = 90;
    private static final Map<UUID, Role> ROLES = new LinkedHashMap<>();
    private static final Map<UUID, String> NOMS = new HashMap<>();
    private static final Set<UUID> VIVANTS = new LinkedHashSet<>();
    private static final Map<UUID, UUID> VOTES = new HashMap<>();
    private static UUID victime;          // choisie par les loups
    private static UUID tueeParSorciere;
    private static boolean potionVie, potionMort;
    private static boolean sauvee;
    private static final Map<UUID, String> SONDAGES = new HashMap<>(); // voyante : joueur sondé -> rôle
    private static String titre = "", sousTitre = "";
    private static final List<UUID> MORTS_A_ANNONCER = new ArrayList<>();
    private static UUID chasseurMort;
    private static String gagnants = "";

    static boolean enCours() {
        return phase != Phase.AUCUNE;
    }

    // ---------- Lancement ----------

    /** Mode test (/lg test) : dès 2 joueurs, personne ne meurt vraiment et la partie ne s'arrête qu'avec /lg stop. */
    private static boolean test = false;

    static String lancer(MinecraftServer serveur, int debat) {
        return lancer(serveur, debat, false);
    }

    static String lancer(MinecraftServer serveur, int debat, boolean essai) {
        if (enCours()) return "Une partie de Loup-Garou est déjà en cours (/lg stop).";
        if (CacheCache.enCours()) return "Une partie de cache-cache est en cours.";
        List<ServerPlayer> joueurs = new ArrayList<>(Etat.participants(serveur));
        if (joueurs.size() < (essai ? 2 : 4)) return "Il faut au moins " + (essai ? 2 : 4) + " joueurs dans le monde d'événement.";
        test = essai;
        dureeDebat = Math.max(30, Math.min(600, debat));
        ROLES.clear(); NOMS.clear(); VIVANTS.clear(); VOTES.clear(); SONDAGES.clear(); MORTS_A_ANNONCER.clear();
        Collections.shuffle(joueurs, new java.util.Random());
        int n = joueurs.size();
        List<Role> paquet = new ArrayList<>();
        int loups = Math.max(1, n / 4);
        for (int i = 0; i < loups; i++) paquet.add(Role.LOUP);
        paquet.add(Role.VOYANTE);
        if (n >= (test ? 3 : 5)) paquet.add(Role.SORCIERE);
        if (n >= (test ? 4 : 6)) paquet.add(Role.CHASSEUR);
        while (paquet.size() < n) paquet.add(Role.VILLAGEOIS);
        Collections.shuffle(paquet, new java.util.Random());
        for (int i = 0; i < n; i++) {
            ServerPlayer j = joueurs.get(i);
            ROLES.put(j.getUUID(), paquet.get(i));
            NOMS.put(j.getUUID(), j.getScoreboardName());
            VIVANTS.add(j.getUUID());
            Outils.commande(serveur, "gamemode adventure " + j.getScoreboardName());
            Outils.commande(serveur, "effect clear " + j.getScoreboardName());
        }
        assoir(serveur);
        potionVie = potionMort = true;
        nuit = 0;
        gagnants = "";
        Outils.commande(serveur, "team remove loupgarou");
        Outils.commande(serveur, "team add loupgarou");
        Outils.commande(serveur, "team modify loupgarou nametagVisibility never");
        for (ServerPlayer j : joueurs) Outils.commande(serveur, "team join loupgarou " + j.getScoreboardName());
        passer(serveur, Phase.ROLES);
        if (test) for (ServerPlayer j : joueurs) j.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                "§c[Loup-Garou] §7Mode test : personne ne meurt vraiment, la partie tourne jusqu'à §e/lg stop§7."));
        for (ServerPlayer p : serveur.getPlayerList().getPlayers()) Evenements.envoyerEtat(p, false);
        return null;
    }

    /**
     * Sièges en cercle : chaque joueur (dans l'ordre du tirage) est placé autour du point de départ
     * de la carte, tourné vers le centre. Rayon : 3 blocs minimum, ~1,5 bloc entre deux voisins.
     */
    private static void assoir(MinecraftServer serveur) {
        List<UUID> places = new ArrayList<>(ROLES.keySet());
        int n = places.size();
        double rayon = Math.max(3.0, n * 1.5 / (2 * Math.PI));
        for (int i = 0; i < n; i++) {
            ServerPlayer j = serveur.getPlayerList().getPlayer(places.get(i));
            if (j == null) continue;
            double a = 2 * Math.PI * i / n;
            double x = Etat.spawnX + rayon * Math.cos(a);
            double z = Etat.spawnZ + rayon * Math.sin(a);
            // regard vers le centre : direction (-cos a, -sin a) ; en Minecraft, regard = (-sin yaw, cos yaw)
            float yaw = (float) Math.toDegrees(Math.atan2(Math.cos(a), -Math.sin(a)));
            Outils.commande(serveur, String.format(java.util.Locale.ROOT, "execute in %s run tp %s %.3f %.3f %.3f %.1f 0",
                    Etat.spawnMonde, j.getScoreboardName(), x, Etat.spawnY, z, yaw));
            Evenements.cartesEquitables(j, true);
        }
    }

    static void arreter(MinecraftServer serveur) {
        if (!enCours()) return;
        phase = Phase.AUCUNE;
        heure(serveur, 6000);
        for (UUID id : ROLES.keySet()) {
            ServerPlayer j = serveur.getPlayerList().getPlayer(id);
            if (j == null) continue;
            Outils.commande(serveur, "effect clear " + j.getScoreboardName());
            Outils.commande(serveur, "effect give " + j.getScoreboardName() + " minecraft:saturation infinite 0 true");
            Outils.commande(serveur, "gamemode adventure " + j.getScoreboardName());
        }
        assoir(serveur);
        Outils.commande(serveur, "team remove loupgarou");
        envoyerATous(serveur, false);
        for (ServerPlayer p : serveur.getPlayerList().getPlayers()) Evenements.envoyerEtat(p, false);
    }

    // ---------- Déroulé ----------

    static void tick(MinecraftServer serveur) {
        if (!enCours()) return;
        // un joueur parti en pleine partie compte comme mort (sans révéler de suspense inutile)
        for (UUID id : new ArrayList<>(VIVANTS)) {
            if (serveur.getPlayerList().getPlayer(id) == null) {
                VIVANTS.remove(id);
                if (verifierVictoire(serveur)) return;
            }
        }
        if (--ticks % 20 == 0) envoyerATous(serveur, false);
        if (ticks > 0) return;
        switch (phase) {
            case ROLES -> commencerNuit(serveur);
            case LOUPS -> {
                victime = majorite(true);
                passer(serveur, suivanteNuit(Phase.LOUPS));
            }
            case VOYANTE -> passer(serveur, suivanteNuit(Phase.VOYANTE));
            case SORCIERE -> passer(serveur, Phase.AUBE);
            case AUBE -> {
                if (chasseurMort != null) { apresChasseur = Phase.DEBAT; passer(serveur, Phase.CHASSEUR); }
                else if (!verifierVictoire(serveur)) passer(serveur, Phase.DEBAT);
            }
            case CHASSEUR -> {
                chasseurMort = null;
                if (!verifierVictoire(serveur)) {
                    if (apresChasseur == Phase.DEBAT) passer(serveur, Phase.DEBAT);
                    else commencerNuit(serveur);
                }
            }
            case DEBAT -> passer(serveur, Phase.VOTE);
            case VOTE -> passer(serveur, Phase.ELIMINATION);
            case ELIMINATION -> {
                if (chasseurMort != null) { apresChasseur = Phase.LOUPS; passer(serveur, Phase.CHASSEUR); }
                else if (!verifierVictoire(serveur)) commencerNuit(serveur);
            }
            case FIN -> arreter(serveur);
            default -> { }
        }
    }

    private static void commencerNuit(MinecraftServer serveur) {
        nuit++;
        victime = null;
        tueeParSorciere = null;
        sauvee = false;
        passer(serveur, suivanteNuit(null));
    }

    /** Prochaine étape de la nuit (les rôles morts ou sans pouvoir sont sautés). */
    private static Phase suivanteNuit(Phase actuelle) {
        Phase[] ordre = {Phase.LOUPS, Phase.VOYANTE, Phase.SORCIERE};
        int i = actuelle == null ? 0 : java.util.Arrays.asList(ordre).indexOf(actuelle) + 1;
        for (; i < ordre.length; i++) {
            Phase p = ordre[i];
            if (p == Phase.LOUPS && vivant(Role.LOUP)) return p;
            if (p == Phase.VOYANTE && vivant(Role.VOYANTE)) return p;
            if (p == Phase.SORCIERE && vivant(Role.SORCIERE) && (potionVie || potionMort)) return p;
        }
        return Phase.AUBE;
    }

    private static void passer(MinecraftServer serveur, Phase p) {
        UUID elu = p == Phase.ELIMINATION ? majorite(false) : null; // avant d'effacer les votes
        phase = p;
        VOTES.clear();
        String son = "minecraft:block.note_block.bell";
        switch (p) {
            case ROLES -> { ticks = 15 * 20; titre = "La nuit tombe sur le village…"; sousTitre = "Découvre ton rôle secret"; heure(serveur, 18000); }
            case LOUPS -> { ticks = 40 * 20; titre = "Les loups-garous se réveillent…"; sousTitre = "Nuit " + nuit; heure(serveur, 18000); son = "minecraft:entity.wolf.howl"; }
            case VOYANTE -> { ticks = 25 * 20; titre = "La voyante ouvre les yeux…"; sousTitre = "Nuit " + nuit; }
            case SORCIERE -> { ticks = 25 * 20; titre = "La sorcière se réveille…"; sousTitre = "Nuit " + nuit; }
            case AUBE -> {
                ticks = 10 * 20;
                heure(serveur, 1000);
                son = "minecraft:entity.chicken.ambient";
                MORTS_A_ANNONCER.clear();
                if (victime != null && !sauvee) MORTS_A_ANNONCER.add(victime);
                if (tueeParSorciere != null && !MORTS_A_ANNONCER.contains(tueeParSorciere)) MORTS_A_ANNONCER.add(tueeParSorciere);
                titre = MORTS_A_ANNONCER.isEmpty() ? "Le village se réveille… personne n'est mort !" : "Le village se réveille…";
                List<String> noms = new ArrayList<>();
                for (UUID id : MORTS_A_ANNONCER) {
                    noms.add(NOMS.get(id) + " (" + ROLES.get(id).nom + ")");
                    tuer(serveur, id);
                }
                sousTitre = noms.isEmpty() ? "Jour " + nuit : String.join(" et ", noms) + (noms.size() > 1 ? " sont morts cette nuit" : " est mort cette nuit");
            }
            case CHASSEUR -> { ticks = 20 * 20; titre = "Le chasseur tire sa dernière balle…"; sousTitre = NOMS.get(chasseurMort) + " emporte quelqu'un avec lui"; son = "minecraft:entity.generic.explode"; }
            case DEBAT -> { ticks = dureeDebat * 20; titre = "Le village débat"; sousTitre = "Discutez en vocal : qui est le loup ?"; heure(serveur, 6000); }
            case VOTE -> { ticks = 45 * 20; titre = "Le village vote"; sousTitre = "Qui doit être éliminé ?"; }
            case ELIMINATION -> {
                ticks = 10 * 20;
                if (elu == null) { titre = "Égalité : personne n'est éliminé"; sousTitre = "La nuit va tomber…"; }
                else {
                    titre = NOMS.get(elu) + " est éliminé par le village";
                    sousTitre = "Il était " + ROLES.get(elu).nom;
                    tuer(serveur, elu);
                }
            }
            case FIN -> { ticks = 25 * 20; heure(serveur, 6000); son = "minecraft:ui.toast.challenge_complete"; }
            default -> { }
        }
        appliquerAveuglement(serveur);
        for (UUID id : ROLES.keySet()) {
            ServerPlayer j = serveur.getPlayerList().getPlayer(id);
            if (j == null) continue;
            Outils.son(serveur, j, son);
            Outils.titre(j, "§c" + titre, "§7" + sousTitre);
        }
        envoyerATous(serveur, ouvreEcran(p));
    }

    private static boolean ouvreEcran(Phase p) {
        return p == Phase.ROLES || p == Phase.LOUPS || p == Phase.VOYANTE || p == Phase.SORCIERE || p == Phase.CHASSEUR
                || p == Phase.VOTE || p == Phase.FIN;
    }

    /** La nuit, ceux qui ne jouent pas sont aveuglés (ils ne voient pas qui se réveille). */
    private static void appliquerAveuglement(MinecraftServer serveur) {
        boolean nuitEnCours = phase == Phase.LOUPS || phase == Phase.VOYANTE || phase == Phase.SORCIERE;
        for (UUID id : VIVANTS) {
            ServerPlayer j = serveur.getPlayerList().getPlayer(id);
            if (j == null) continue;
            String nom = j.getScoreboardName();
            if (nuitEnCours && !agit(id)) Outils.commande(serveur, "effect give " + nom + " minecraft:blindness infinite 0 true");
            else Outils.commande(serveur, "effect clear " + nom + " minecraft:blindness");
        }
    }

    /** Ce joueur a-t-il quelque chose à faire dans la phase actuelle ? */
    static boolean agit(UUID id) {
        if (!VIVANTS.contains(id) && !(phase == Phase.CHASSEUR && id.equals(chasseurMort))) return false;
        Role r = ROLES.get(id);
        return switch (phase) {
            case LOUPS -> r == Role.LOUP;
            case VOYANTE -> r == Role.VOYANTE;
            case SORCIERE -> r == Role.SORCIERE;
            case CHASSEUR -> id.equals(chasseurMort);
            case VOTE -> true;
            default -> false;
        };
    }

    private static void tuer(MinecraftServer serveur, UUID id) {
        if (test) { // mode test : la mort est annoncée (écrans, chasseur) mais le joueur reste en jeu
            if (VIVANTS.contains(id) && ROLES.get(id) == Role.CHASSEUR) chasseurMort = id;
            return;
        }
        if (!VIVANTS.remove(id)) return;
        if (ROLES.get(id) == Role.CHASSEUR) chasseurMort = id;
        ServerPlayer j = serveur.getPlayerList().getPlayer(id);
        if (j != null) {
            Outils.commande(serveur, "effect clear " + j.getScoreboardName());
            Outils.commande(serveur, "gamemode spectator " + j.getScoreboardName());
        }
    }

    private static boolean vivant(Role r) {
        for (UUID id : VIVANTS) if (ROLES.get(id) == r) return true;
        return false;
    }

    /** Joueur le plus voté (loups : entre loups ; égalité tirée au sort. Village : égalité = personne). */
    private static UUID majorite(boolean loups) {
        Map<UUID, Integer> compte = new HashMap<>();
        for (var e : VOTES.entrySet()) if (e.getValue() != null && VIVANTS.contains(e.getValue())) compte.merge(e.getValue(), 1, Integer::sum);
        int max = 0;
        List<UUID> meilleurs = new ArrayList<>();
        for (var e : compte.entrySet()) {
            if (e.getValue() > max) { max = e.getValue(); meilleurs.clear(); meilleurs.add(e.getKey()); }
            else if (e.getValue() == max) meilleurs.add(e.getKey());
        }
        if (meilleurs.isEmpty()) return null;
        if (meilleurs.size() > 1) return loups ? meilleurs.get(new java.util.Random().nextInt(meilleurs.size())) : null;
        return meilleurs.get(0);
    }

    private static boolean verifierVictoire(MinecraftServer serveur) {
        if (test && !VIVANTS.isEmpty()) return false; // mode test : seulement /lg stop
        int loups = 0, autres = 0;
        for (UUID id : VIVANTS) if (ROLES.get(id).loup) loups++; else autres++;
        if (loups > 0 && loups < autres) return false;
        gagnants = loups == 0 ? "village" : "loups";
        titre = loups == 0 ? "🏆 Les villageois gagnent !" : "🐺 Les loups-garous gagnent !";
        sousTitre = "Nuit " + nuit + " · tous les rôles sont révélés";
        passer(serveur, Phase.FIN);
        return true;
    }

    private static void heure(MinecraftServer serveur, long t) {
        serveur.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_CLOCK)
                .get(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.WORLD_CLOCK,
                        net.minecraft.resources.Identifier.fromNamespaceAndPath(Evenements.MODID, "jour")))
                .ifPresent(h -> serveur.clockManager().setTotalTicks(h, t));
    }

    // ---------- Actions des joueurs (/lg …) ----------

    private static UUID parNom(String nom) {
        for (var e : NOMS.entrySet()) if (e.getValue().equalsIgnoreCase(nom)) return e.getKey();
        return null;
    }

    /** Renvoie un message d'erreur, ou null. */
    static String agir(MinecraftServer serveur, ServerPlayer j, String action, String cible) {
        if (!enCours()) return "Pas de partie de Loup-Garou en cours.";
        UUID moi = j.getUUID();
        if (!agit(moi)) return "Ce n'est pas à toi de jouer.";
        UUID c = cible == null ? null : parNom(cible);
        switch (action) {
            case "vote" -> {
                if (phase != Phase.LOUPS && phase != Phase.VOTE) return "Pas de vote en ce moment.";
                if (c == null || !VIVANTS.contains(c)) return "Joueur inconnu ou mort.";
                if (phase == Phase.LOUPS && ROLES.get(c).loup) return "Les loups ne se dévorent pas entre eux.";
                VOTES.put(moi, c);
            }
            case "sonder" -> {
                if (phase != Phase.VOYANTE) return "Pas maintenant.";
                if (c == null || c.equals(moi) || !VIVANTS.contains(c)) return "Choisis un autre joueur vivant.";
                if (SONDAGES.containsKey(c) || nuitDejaSondee()) return "Tu as déjà utilisé ton pouvoir cette nuit.";
                SONDAGES.put(c, ROLES.get(c).nom);
                derniereNuitSondee = nuit;
                ticks = Math.min(ticks, 6 * 20);
            }
            case "sauver" -> {
                if (phase != Phase.SORCIERE || !potionVie || victime == null) return "Impossible.";
                potionVie = false;
                sauvee = true;
            }
            case "tuer" -> {
                if (phase != Phase.SORCIERE || !potionMort) return "Impossible.";
                if (c == null || !VIVANTS.contains(c) || c.equals(moi)) return "Choisis un autre joueur vivant.";
                potionMort = false;
                tueeParSorciere = c;
            }
            case "tirer" -> {
                if (phase != Phase.CHASSEUR) return "Pas maintenant.";
                if (c == null || !VIVANTS.contains(c)) return "Choisis un joueur vivant.";
                titre = NOMS.get(c) + " est abattu par le chasseur";
                sousTitre = "Il était " + ROLES.get(c).nom;
                tuer(serveur, c);
                ticks = Math.min(ticks, 5 * 20);
            }
            case "fini" -> ticks = Math.min(ticks, 2 * 20);
            default -> { return "Action inconnue."; }
        }
        // tous les loups d'accord : on n'attend pas la fin du temps
        if (phase == Phase.LOUPS) {
            long loups = VIVANTS.stream().filter(id -> ROLES.get(id).loup).count();
            if (VOTES.size() >= loups && new java.util.HashSet<>(VOTES.values()).size() == 1) ticks = Math.min(ticks, 3 * 20);
        }
        if (phase == Phase.VOTE && VOTES.size() >= VIVANTS.size()) ticks = Math.min(ticks, 3 * 20);
        envoyerATous(serveur, false);
        return null;
    }

    private static int derniereNuitSondee = -1;

    private static boolean nuitDejaSondee() {
        return derniereNuitSondee == nuit;
    }

    // ---------- Envoi de l'état à chaque joueur ----------

    static void envoyerATous(MinecraftServer serveur, boolean ouvrir) {
        for (UUID id : ROLES.keySet()) {
            ServerPlayer j = serveur.getPlayerList().getPlayer(id);
            if (j != null) envoyer(j, ouvrir);
        }
    }

    static void envoyer(ServerPlayer j, boolean ouvrir) {
        UUID moi = j.getUUID();
        Role mon = ROLES.get(moi);
        boolean fin = phase == Phase.FIN || phase == Phase.AUCUNE;
        List<String> lignes = new ArrayList<>();
        Map<UUID, Integer> compte = new HashMap<>();
        for (UUID v : VOTES.values()) compte.merge(v, 1, Integer::sum);
        boolean voitVotes = phase == Phase.VOTE || (phase == Phase.LOUPS && mon != null && mon.loup);
        for (UUID id : ROLES.keySet()) {
            boolean vivant = VIVANTS.contains(id);
            // rôle visible : le sien, les morts, la meute pour les loups, les sondages de la voyante, et tout à la fin
            String role = "";
            if (id.equals(moi) || !vivant || fin || (mon != null && mon.loup && ROLES.get(id).loup)) role = ROLES.get(id).name();
            else if (mon == Role.VOYANTE && SONDAGES.containsKey(id)) role = ROLES.get(id).name();
            int votes = voitVotes ? compte.getOrDefault(id, 0) : 0;
            lignes.add(NOMS.get(id) + "|" + (vivant ? 1 : 0) + "|" + role + "|" + votes);
        }
        String monVote = VOTES.containsKey(moi) ? NOMS.get(VOTES.get(moi)) : "";
        String info = "";
        if (phase == Phase.SORCIERE && mon == Role.SORCIERE) {
            info = (victime == null ? "" : NOMS.get(victime)) + "|" + (potionVie ? 1 : 0) + "|" + (potionMort ? 1 : 0) + "|" + (sauvee ? 1 : 0);
        }
        if (phase == Phase.FIN) info = gagnants;
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(j, new Paquets.Lg(phase.name(), Math.max(0, ticks / 20),
                titre, sousTitre, mon == null ? "" : mon.name(), lignes, info, monVote, agit(moi), ouvrir));
    }
}
