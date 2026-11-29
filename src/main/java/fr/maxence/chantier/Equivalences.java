package fr.maxence.chantier;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Blocs qu'on n'a pas en objet (ou qui se font sur place) comptés comme leur matière de base :
 * herbe, terre labourée, chemin, podzol et mycélium = de la terre.
 */
public final class Equivalences {
    private Equivalences() {}

    private static final Set<Block> TERRE = Set.of(Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.FARMLAND, Blocks.DIRT_PATH,
            Blocks.PODZOL, Blocks.MYCELIUM);
    private static final Set<Item> TERRE_OBJETS = Set.of(Items.GRASS_BLOCK, Items.FARMLAND, Items.DIRT_PATH, Items.PODZOL, Items.MYCELIUM);

    /** L'objet à compter dans la liste pour cet objet. */
    public static Item objet(Item item) {
        return TERRE_OBJETS.contains(item) ? Items.DIRT : item;
    }

    /** L'objet à compter pour ce bloc (terre labourée et chemin n'ont pas d'objet à eux). */
    public static Item objet(Block bloc) {
        return TERRE.contains(bloc) ? Items.DIRT : bloc.asItem();
    }

    /** Ce bloc posé convient-il à la place de celui du plan ? (de la terre là où il faut de l'herbe, etc.) */
    public static boolean convient(Block pose, Block attendu) {
        return pose == attendu || (TERRE.contains(attendu) && TERRE.contains(pose));
    }

    /** Regroupe une liste (herbe + terre + chemin… = terre). */
    public static Map<Item, Integer> regrouper(Map<Item, Integer> liste) {
        Map<Item, Integer> m = new LinkedHashMap<>();
        for (Map.Entry<Item, Integer> e : liste.entrySet()) m.merge(objet(e.getKey()), e.getValue(), Integer::sum);
        return m;
    }
}
