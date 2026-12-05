package fr.maxence.evenements;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Cache-cache « blocs » (Prop Hunt) : le caché devient invisible et un vrai bloc (block_display) le suit.
 * Clic droit sur un bloc = se transformer en ce bloc. S'accroupir = se figer / se libérer (interrupteur).
 * Tout se fait côté serveur : rien à installer en plus chez les joueurs.
 */
final class Deguisement {
    private Deguisement() {}

    static final String TAG = "cc_bloc";

    /** Boîte de touche d'un bloc pile (1 × 1) : un coup dessus = caché trouvé. */
    static final String TAG_BOITE = "cc_boite";
    /** Shulker invisible sous un bloc calé : on ne peut plus passer à travers (un vrai bloc est solide). */
    static final String TAG_MUR = "cc_mur";
    /** Taille du caché déguisé : il tient dans son bloc (hauteur 1, vue à hauteur du bloc). */
    private static final double TAILLE = 0.55;

    private static final class Bloc {
        Display.BlockDisplay entite;
        net.minecraft.world.entity.Interaction boite;
        net.minecraft.world.entity.Entity mur; // shulker invisible, présent seulement quand le bloc est calé sur la grille
        BlockPos murPos;
        BlockState etat;
        BlockPos fige; // case où le bloc est figé, ou null s'il suit le joueur
        boolean accroupiAvant; // pour repérer le moment où il s'accroupit (interrupteur)
        double avantX, avantY, avantZ; // position au tick précédent
        int immobile; // ticks sans bouger : au bout d'1 s le bloc se cale tout seul sur la grille
        BlockPos vraiPos; // vrai bloc posé à la place du caché (rendu identique au décor), ou null
        ServerLevel vraiNiveau;
        boolean brille; // brillance demandée (dernière minute) : seul le bloc d'affichage peut briller
    }

    private static final Map<UUID, Bloc> BLOCS = new HashMap<>();

    static boolean deguise(ServerPlayer j) {
        return BLOCS.containsKey(j.getUUID());
    }

    /** Transforme le joueur : invisible + bloc qui le suit (par défaut le bloc sous ses pieds). */
    static void ajouter(MinecraftServer serveur, ServerPlayer j) {
        retirer(serveur, j);
        BlockState sol = j.level().getBlockState(j.blockPosition().below());
        Bloc b = new Bloc();
        b.etat = sol.isAir() ? Blocks.OAK_PLANKS.defaultBlockState() : sol;
        BLOCS.put(j.getUUID(), b);
        Outils.commande(serveur, "effect give " + j.getScoreboardName() + " minecraft:invisibility infinite 0 true");
        Outils.commande(serveur, "attribute " + j.getScoreboardName() + " minecraft:scale base set " + TAILLE);
        creer(serveur, j, b);
    }

    private static void creer(MinecraftServer serveur, ServerPlayer j, Bloc b) {
        // UUID choisi d'avance : on retrouve l'entité tout de suite après l'avoir fait apparaître
        UUID id = UUID.randomUUID();
        int[] t = net.minecraft.core.UUIDUtil.uuidToIntArray(id);
        Outils.commande(serveur, String.format(java.util.Locale.ROOT,
                "execute in %s run summon minecraft:block_display %.3f %.3f %.3f {UUID:[I;%d,%d,%d,%d],Tags:[\"%s\"],teleport_duration:1,block_state:%s}",
                j.level().dimension().identifier(), j.getX() - 0.5, j.getY(), j.getZ() - 0.5,
                t[0], t[1], t[2], t[3], TAG, NbtUtils.writeBlockState(b.etat)));
        b.entite = j.level() instanceof ServerLevel niveau && niveau.getEntity(id) instanceof Display.BlockDisplay d ? d : null;
        // Boîte de touche de la taille du bloc
        UUID idBoite = UUID.randomUUID();
        int[] u = net.minecraft.core.UUIDUtil.uuidToIntArray(idBoite);
        Outils.commande(serveur, String.format(java.util.Locale.ROOT,
                "execute in %s run summon minecraft:interaction %.3f %.3f %.3f {UUID:[I;%d,%d,%d,%d],Tags:[\"%s\"],width:1.02f,height:1.02f,response:1b}",
                j.level().dimension().identifier(), j.getX(), j.getY() - 0.01, j.getZ(), u[0], u[1], u[2], u[3], TAG_BOITE));
        b.boite = j.level() instanceof ServerLevel niveau && niveau.getEntity(idBoite) instanceof net.minecraft.world.entity.Interaction i ? i : null;
    }

    /** Le caché à qui appartient cette boîte de touche, ou null. */
    static ServerPlayer proprietaire(MinecraftServer serveur, net.minecraft.world.entity.Entity cible) {
        for (var e : BLOCS.entrySet()) {
            if (e.getValue().boite == cible || (e.getValue().mur != null && e.getValue().mur == cible))
                return serveur.getPlayerList().getPlayer(e.getKey());
        }
        return null;
    }

    /**
     * Clic droit sur sa propre boîte de touche (elle entoure le joueur et cache souvent le bloc visé) :
     * on cherche le bloc réellement visé, en ignorant les entités, et on prend son apparence.
     */
    static boolean choisirDepuisBoite(MinecraftServer serveur, ServerPlayer j, net.minecraft.world.entity.Entity cible) {
        Bloc b = BLOCS.get(j.getUUID());
        if (b == null || b.boite != cible) return false;
        var vise = j.pick(Math.max(4.5, j.blockInteractionRange()), 1f, false);
        if (vise instanceof net.minecraft.world.phys.BlockHitResult bloc && vise.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            if (ouvrable(j.level().getBlockState(bloc.getBlockPos()))) {
                // la boîte cachait une porte : on l'ouvre comme un clic normal
                j.gameMode.useItemOn(j, j.level(), j.getMainHandItem(), net.minecraft.world.InteractionHand.MAIN_HAND, bloc);
            } else {
                choisir(serveur, j, bloc.getBlockPos());
            }
        }
        return true;
    }

    /**
     * Un autre joueur fait clic droit sur un bloc déguisé : il s'utilise comme le vrai (coffre vide, établi…),
     * pour qu'un chercheur ne repère pas le faux bloc parce qu'il ne s'ouvre pas.
     */
    static boolean utiliser(MinecraftServer serveur, ServerPlayer j, net.minecraft.world.entity.Entity boite) {
        Bloc b = null;
        for (var e : BLOCS.entrySet()) if (e.getValue().boite == boite && !e.getKey().equals(j.getUUID())) b = e.getValue();
        if (b == null) return false;
        var bloc = b.etat.getBlock();
        var titre = bloc.getName();
        net.minecraft.world.inventory.MenuConstructor menu = null;
        String son = null;
        if (bloc instanceof net.minecraft.world.level.block.ChestBlock || bloc instanceof net.minecraft.world.level.block.BarrelBlock
                || bloc instanceof net.minecraft.world.level.block.EnderChestBlock || bloc instanceof net.minecraft.world.level.block.ShulkerBoxBlock) {
            menu = (id, inv, p) -> net.minecraft.world.inventory.ChestMenu.threeRows(id, inv);
            son = bloc instanceof net.minecraft.world.level.block.BarrelBlock ? "minecraft:block.barrel.open"
                    : bloc instanceof net.minecraft.world.level.block.ShulkerBoxBlock ? "minecraft:block.shulker_box.open"
                    : bloc instanceof net.minecraft.world.level.block.EnderChestBlock ? "minecraft:block.ender_chest.open" : "minecraft:block.chest.open";
        } else if (bloc instanceof net.minecraft.world.level.block.CraftingTableBlock && bloc == net.minecraft.world.level.block.Blocks.CRAFTING_TABLE) {
            menu = (id, inv, p) -> new net.minecraft.world.inventory.CraftingMenu(id, inv);
        } else if (bloc == net.minecraft.world.level.block.Blocks.FURNACE) {
            menu = (id, inv, p) -> new net.minecraft.world.inventory.FurnaceMenu(id, inv);
        } else if (bloc == net.minecraft.world.level.block.Blocks.SMOKER) {
            menu = (id, inv, p) -> new net.minecraft.world.inventory.SmokerMenu(id, inv);
        } else if (bloc == net.minecraft.world.level.block.Blocks.BLAST_FURNACE) {
            menu = (id, inv, p) -> new net.minecraft.world.inventory.BlastFurnaceMenu(id, inv);
        } else if (bloc instanceof net.minecraft.world.level.block.AnvilBlock) {
            menu = (id, inv, p) -> new net.minecraft.world.inventory.AnvilMenu(id, inv);
        } else if (bloc == net.minecraft.world.level.block.Blocks.GRINDSTONE) {
            menu = (id, inv, p) -> new net.minecraft.world.inventory.GrindstoneMenu(id, inv);
        } else if (bloc == net.minecraft.world.level.block.Blocks.STONECUTTER) {
            menu = (id, inv, p) -> new net.minecraft.world.inventory.StonecutterMenu(id, inv);
        } else if (bloc == net.minecraft.world.level.block.Blocks.LOOM) {
            menu = (id, inv, p) -> new net.minecraft.world.inventory.LoomMenu(id, inv);
        } else if (bloc == net.minecraft.world.level.block.Blocks.CARTOGRAPHY_TABLE) {
            menu = (id, inv, p) -> new net.minecraft.world.inventory.CartographyTableMenu(id, inv);
        } else if (bloc == net.minecraft.world.level.block.Blocks.SMITHING_TABLE) {
            menu = (id, inv, p) -> new net.minecraft.world.inventory.SmithingMenu(id, inv);
        }
        if (menu == null) return true; // bloc sans interface : rien ne se passe, comme le vrai
        j.openMenu(new net.minecraft.world.SimpleMenuProvider(menu, titre));
        if (son != null) Outils.son(serveur, j, son);
        return true;
    }

    /** Blocs qu'on ouvre ou actionne : un caché s'en sert au lieu de s'y déguiser. */
    private static boolean ouvrable(BlockState etat) {
        var bloc = etat.getBlock();
        return bloc instanceof net.minecraft.world.level.block.DoorBlock || bloc instanceof net.minecraft.world.level.block.TrapDoorBlock
                || bloc instanceof net.minecraft.world.level.block.FenceGateBlock || bloc instanceof net.minecraft.world.level.block.ButtonBlock
                || bloc instanceof net.minecraft.world.level.block.LeverBlock;
    }

    /** Clic droit sur un bloc : le caché prend son apparence. Renvoie vrai si le clic a été utilisé. */
    static boolean choisir(MinecraftServer serveur, ServerPlayer j, BlockPos pos) {
        Bloc b = BLOCS.get(j.getUUID());
        if (b == null) return false;
        BlockState etat = j.level().getBlockState(pos);
        if (ouvrable(etat)) return false; // portes, trappes, portillons, boutons, leviers : on s'en sert normalement
        if (etat.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)
                || etat.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.BED_PART)) {
            j.sendSystemMessage(net.minecraft.network.chat.Component.literal("§cTrop grand : choisis un bloc d'une seule case"), true);
            return true;
        }
        if (etat.isAir() || etat.equals(b.etat)) return true;
        b.etat = etat;
        if (b.entite != null && !b.entite.isRemoved()) {
            Outils.commande(serveur, "data merge entity " + b.entite.getStringUUID()
                    + " {block_state:" + NbtUtils.writeBlockState(etat) + "}");
        }
        j.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                "§7Tu es maintenant : §e" + etat.getBlock().getName().getString()
                        + " §8(accroupis-toi pour te figer, encore pour bouger)"), true);
        Outils.son(serveur, j, "minecraft:entity.illusioner.mirror_move");
        return true;
    }

    /** Chaque tick : le bloc suit son joueur, ou reste figé sur sa case tant qu'il est accroupi. */
    static void tick(MinecraftServer serveur) {
        if (BLOCS.isEmpty()) return;
        for (var it = BLOCS.entrySet().iterator(); it.hasNext(); ) {
            var entree = it.next();
            ServerPlayer j = serveur.getPlayerList().getPlayer(entree.getKey());
            Bloc b = entree.getValue();
            if (j == null) {
                sortirVrai(serveur, null, b);
                if (b.entite != null) b.entite.discard();
                if (b.boite != null) b.boite.discard();
                if (b.mur != null) b.mur.discard();
                it.remove();
                continue;
            }
            // Bloc perdu (changement de monde, déchargé…) : on le recrée
            if (b.entite == null || b.entite.isRemoved() || b.entite.level() != j.level()
                    || b.boite == null || b.boite.isRemoved() || b.boite.level() != j.level()) {
                if (b.entite != null) b.entite.discard();
                if (b.boite != null) b.boite.discard();
                creer(serveur, j, b);
                if (b.entite == null) continue;
            }
            // Vrai bloc posé : le caché (spectateur) reste au centre ; au moindre déplacement il ressort
            if (b.vraiPos != null) {
                if (j.getCamera() != j) j.setCamera(j); // pas de caméra d'un autre joueur en spectateur
                double dx = j.getX() - (b.vraiPos.getX() + 0.5), dy = j.getY() - b.vraiPos.getY(), dz = j.getZ() - (b.vraiPos.getZ() + 0.5);
                // Sortie seulement en avançant ou en sautant ; s'accroupir (descendre en spectateur) ne fait
                // plus passer à travers le sol : on le remet simplement au centre de sa case.
                if (b.brille || dx * dx + dz * dz > 0.04 || dy > 0.2) {
                    sortirVrai(serveur, j, b);
                } else {
                    if (dx * dx + dy * dy + dz * dz > 0.0025) j.teleportTo(b.vraiPos.getX() + 0.5, b.vraiPos.getY(), b.vraiPos.getZ() + 0.5);
                    continue;
                }
            }
            // S'accroupir = interrupteur : un appui fige le bloc pile sur la grille, un autre le libère
            boolean accroupi = j.isShiftKeyDown();
            if (accroupi && !b.accroupiAvant) {
                if (b.fige == null) {
                    b.fige = j.blockPosition();
                    j.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                            "§aFigé §7— accroupis-toi encore pour bouger"), true);
                } else {
                    b.fige = null;
                    j.sendSystemMessage(net.minecraft.network.chat.Component.literal("§eTu peux bouger"), true);
                }
            }
            b.accroupiAvant = accroupi;
            // Figé : le joueur reste au centre de sa case (on le replace s'il essaie de marcher)
            if (b.fige != null && j.distanceToSqr(b.fige.getX() + 0.5, b.fige.getY(), b.fige.getZ() + 0.5) > 0.0025) {
                j.teleportTo(b.fige.getX() + 0.5, b.fige.getY(), b.fige.getZ() + 0.5);
            }
            // Immobile depuis 1 s : le bloc se cale sur la case du joueur (plus de bloc à cheval sur ses voisins)
            // Une fois calé, le bloc reste calé tant que le joueur ne quitte pas sa case (les petits à-coups,
            // un chercheur qui le bouscule ou le shulker qui le pousse ne le décalent plus).
            boolean bouge = Math.abs(j.getX() - b.avantX) + Math.abs(j.getY() - b.avantY) + Math.abs(j.getZ() - b.avantZ) > 0.01;
            b.avantX = j.getX(); b.avantY = j.getY(); b.avantZ = j.getZ();
            if (b.murPos != null && b.fige == null) {
                if (!j.blockPosition().equals(b.murPos) && !j.blockPosition().equals(b.murPos.above())) b.immobile = 0;
            } else {
                b.immobile = bouge ? 0 : Math.min(b.immobile + 1, 1000);
            }
            BlockPos cale = b.fige != null ? b.fige
                    : b.murPos != null && b.immobile > 0 ? b.murPos
                    : b.immobile >= 20 && j.onGround() ? j.blockPosition() : null;
            double x = cale != null ? cale.getX() : j.getX() - 0.5;
            double y = cale != null ? cale.getY() : j.getY();
            double z = cale != null ? cale.getZ() : j.getZ() - 0.5;
            if (b.entite.getX() != x || b.entite.getY() != y || b.entite.getZ() != z) b.entite.setPos(x, y, z);
            murSolide(serveur, j, b, cale);
            if (b.boite.getX() != x + 0.5 || b.boite.getY() != y - 0.01 || b.boite.getZ() != z + 0.5) b.boite.setPos(x + 0.5, y - 0.01, z + 0.5);
            // Calé sur un bloc plein, dans une case vide, sans brillance : on pose le vrai bloc (rendu identique au décor)
            if (b.murPos != null && b.vraiPos == null && !b.brille && j.level() instanceof ServerLevel niveau
                    && niveau.getBlockState(b.murPos).isAir() && j.blockPosition().equals(b.murPos)) {
                entrerVrai(serveur, j, b, niveau);
            }
        }
    }

    private static java.nio.file.Path fichierVrais(MinecraftServer serveur) {
        return serveur.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("evenements").resolve("blocs-poses.txt");
    }

    /** Note (ou oublie) un vrai bloc posé : retiré au prochain démarrage s'il reste après un plantage. */
    private static void noter(MinecraftServer serveur, ServerLevel niveau, BlockPos pos, boolean pose) {
        try {
            var f = fichierVrais(serveur);
            java.nio.file.Files.createDirectories(f.getParent());
            String ligne = niveau.dimension().identifier() + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
            java.util.List<String> lignes = java.nio.file.Files.exists(f) ? new java.util.ArrayList<>(java.nio.file.Files.readAllLines(f)) : new java.util.ArrayList<>();
            lignes.remove(ligne);
            if (pose) lignes.add(ligne);
            java.nio.file.Files.write(f, lignes);
        } catch (java.io.IOException e) {
            Evenements.LOGGER.warn("Liste des blocs posés illisible", e);
        }
    }

    /** Au démarrage : retire les vrais blocs restés en place (plantage pendant une partie). */
    static void nettoyerVrais(MinecraftServer serveur) {
        var f = fichierVrais(serveur);
        if (!java.nio.file.Files.exists(f)) return;
        try {
            for (String l : java.nio.file.Files.readAllLines(f)) {
                String[] p = l.trim().split(" ");
                if (p.length != 4) continue;
                var cle = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                        net.minecraft.resources.Identifier.parse(p[0]));
                ServerLevel niveau = serveur.getLevel(cle);
                if (niveau != null) niveau.setBlock(new BlockPos(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])),
                        Blocks.AIR.defaultBlockState(), 2);
            }
            java.nio.file.Files.delete(f);
        } catch (java.io.IOException | RuntimeException e) {
            Evenements.LOGGER.warn("Blocs posés non retirés", e);
        }
    }

    private static void entrerVrai(MinecraftServer serveur, ServerPlayer j, Bloc b, ServerLevel niveau) {
        BlockPos pos = b.murPos;
        niveau.setBlock(pos, b.etat, 2 | 16);
        noter(serveur, niveau, pos, true);
        b.vraiPos = pos;
        b.vraiNiveau = niveau;
        if (b.mur != null) b.mur.discard(); // le vrai bloc est solide tout seul
        b.mur = null;
        Outils.commande(serveur, "data merge entity " + b.entite.getStringUUID() + " {block_state:{Name:\"minecraft:air\"}}");
        j.setGameMode(net.minecraft.world.level.GameType.SPECTATOR); // sans message dans le chat
        j.teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        b.avantX = j.getX(); b.avantY = j.getY(); b.avantZ = j.getZ();
    }

    /** Le caché sort de son vrai bloc : le bloc disparaît, il redevient joueur déguisé. */
    private static void sortirVrai(MinecraftServer serveur, ServerPlayer j, Bloc b) {
        if (b.vraiPos == null) return;
        BlockPos case_ = b.vraiPos;
        if (b.vraiNiveau != null && b.vraiNiveau.getBlockState(b.vraiPos).is(b.etat.getBlock())) {
            b.vraiNiveau.setBlock(b.vraiPos, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        if (b.vraiNiveau != null) noter(serveur, b.vraiNiveau, b.vraiPos, false);
        b.vraiPos = null;
        b.vraiNiveau = null;
        b.murPos = null;
        b.fige = null;
        b.immobile = 0;
        b.accroupiAvant = true;
        if (j != null) {
            if (b.entite != null && !b.entite.isRemoved()) {
                Outils.commande(serveur, "data merge entity " + b.entite.getStringUUID() + " {block_state:" + NbtUtils.writeBlockState(b.etat) + "}");
            }
            // Il repart du centre de sa case (jamais sous le sol ni dans un mur), sans message dans le chat
            j.teleportTo(case_.getX() + 0.5, case_.getY(), case_.getZ() + 0.5);
            j.setGameMode(net.minecraft.world.level.GameType.ADVENTURE);
        }
    }

    /** Bloc calé = solide (shulker invisible à sa place) ; bloc qui bouge = plus de mur. */
    private static void murSolide(MinecraftServer serveur, ServerPlayer j, Bloc b, BlockPos cale) {
        boolean present = b.mur != null && !b.mur.isRemoved() && b.mur.level() == j.level();
        // Plante, fleur, torche… : le vrai bloc se traverse, le faux aussi (pas de mur)
        if (cale != null && !b.etat.isCollisionShapeFullBlock(j.level(), cale)) cale = null;
        if (cale == null) {
            if (b.mur != null) b.mur.discard();
            b.mur = null;
            b.murPos = null;
            return;
        }
        if (present && cale.equals(b.murPos)) return;
        if (b.mur != null) b.mur.discard();
        UUID id = UUID.randomUUID();
        int[] t = net.minecraft.core.UUIDUtil.uuidToIntArray(id);
        Outils.commande(serveur, String.format(java.util.Locale.ROOT,
                "execute in %s run summon minecraft:shulker %d %d %d {UUID:[I;%d,%d,%d,%d],Tags:[\"%s\"],NoAI:1b,Silent:1b,Invulnerable:1b,"
                        + "PersistenceRequired:1b,NoGravity:1b,Peek:0b,active_effects:[{id:\"minecraft:invisibility\",duration:-1,show_particles:0b}]}",
                j.level().dimension().identifier(), cale.getX(), cale.getY(), cale.getZ(), t[0], t[1], t[2], t[3], TAG_MUR));
        b.mur = j.level() instanceof ServerLevel niveau ? niveau.getEntity(id) : null;
        b.murPos = cale;
    }

    /** Le bloc d'un caché brille (chercheur proche, fin de partie) ou s'éteint. */
    static void briller(MinecraftServer serveur, ServerPlayer j, boolean brille) {
        Bloc b = BLOCS.get(j.getUUID());
        if (b != null) b.brille = brille; // un vrai bloc ne peut pas briller : il redevient bloc d'affichage
        if (b != null && b.entite != null && !b.entite.isRemoved()) b.entite.setGlowingTag(brille);
    }

    /** Le joueur redevient lui-même (trouvé, parti, fin de partie). */
    static void retirer(MinecraftServer serveur, ServerPlayer j) {
        Bloc b = BLOCS.remove(j.getUUID());
        if (b == null) return;
        sortirVrai(serveur, j, b);
        if (b.entite != null) b.entite.discard();
        if (b.boite != null) b.boite.discard();
        if (b.mur != null) b.mur.discard();
        Outils.commande(serveur, "effect clear " + j.getScoreboardName() + " minecraft:invisibility");
        Outils.commande(serveur, "attribute " + j.getScoreboardName() + " minecraft:scale base reset");
    }

    /** Fin de partie : tout le monde redevient visible, plus aucun bloc qui traîne (même après un redémarrage). */
    static void toutRetirer(MinecraftServer serveur) {
        for (var e : BLOCS.entrySet()) sortirVrai(serveur, serveur.getPlayerList().getPlayer(e.getKey()), e.getValue());
        for (UUID id : BLOCS.keySet()) {
            ServerPlayer j = serveur.getPlayerList().getPlayer(id);
            if (j != null) {
                Outils.commande(serveur, "effect clear " + j.getScoreboardName() + " minecraft:invisibility");
                Outils.commande(serveur, "attribute " + j.getScoreboardName() + " minecraft:scale base reset");
            }
        }
        for (Bloc b : BLOCS.values()) {
            if (b.entite != null) b.entite.discard();
            if (b.boite != null) b.boite.discard();
            if (b.mur != null) b.mur.discard();
        }
        BLOCS.clear();
        Outils.commande(serveur, "kill @e[type=minecraft:shulker,tag=" + TAG_MUR + "]");
        Outils.commande(serveur, "kill @e[type=minecraft:block_display,tag=" + TAG + "]");
        Outils.commande(serveur, "kill @e[type=minecraft:interaction,tag=" + TAG_BOITE + "]");
    }
}
