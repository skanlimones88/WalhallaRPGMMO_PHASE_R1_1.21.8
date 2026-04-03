package walhalla.mmo.zones.util;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

public final class ProtectedHarvestRules {

    private static final Set<Material> MINING_BLOCKS = EnumSet.of(
            Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE,
            Material.COPPER_ORE, Material.DEEPSLATE_COPPER_ORE,
            Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE,
            Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE,
            Material.REDSTONE_ORE, Material.DEEPSLATE_REDSTONE_ORE,
            Material.LAPIS_ORE, Material.DEEPSLATE_LAPIS_ORE,
            Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE,
            Material.EMERALD_ORE, Material.DEEPSLATE_EMERALD_ORE,
            Material.NETHER_QUARTZ_ORE, Material.NETHER_GOLD_ORE,
            Material.ANCIENT_DEBRIS,
            Material.AMETHYST_CLUSTER, Material.LARGE_AMETHYST_BUD,
            Material.MEDIUM_AMETHYST_BUD, Material.SMALL_AMETHYST_BUD
    );

    private static final Set<Material> FARMING_BLOCKS = EnumSet.of(
            Material.WHEAT, Material.CARROTS, Material.POTATOES, Material.BEETROOTS,
            Material.NETHER_WART, Material.COCOA, Material.SWEET_BERRY_BUSH,
            Material.CAVE_VINES, Material.CAVE_VINES_PLANT
    );

    private static final Set<Material> HERBALISM_BLOCKS = EnumSet.of(
            Material.SHORT_GRASS, Material.TALL_GRASS, Material.FERN, Material.LARGE_FERN,
            Material.DEAD_BUSH, Material.DANDELION, Material.POPPY, Material.BLUE_ORCHID,
            Material.ALLIUM, Material.AZURE_BLUET, Material.RED_TULIP, Material.ORANGE_TULIP,
            Material.WHITE_TULIP, Material.PINK_TULIP, Material.OXEYE_DAISY, Material.CORNFLOWER,
            Material.LILY_OF_THE_VALLEY, Material.SUNFLOWER, Material.LILAC, Material.ROSE_BUSH,
            Material.PEONY, Material.BROWN_MUSHROOM, Material.RED_MUSHROOM, Material.SUGAR_CANE,
            Material.CACTUS, Material.BAMBOO, Material.KELP, Material.KELP_PLANT,
            Material.SEA_PICKLE, Material.SEAGRASS, Material.TALL_SEAGRASS, Material.VINE,
            Material.GLOW_LICHEN, Material.HANGING_ROOTS, Material.GLOW_BERRIES,
            Material.TWISTING_VINES, Material.TWISTING_VINES_PLANT,
            Material.WEEPING_VINES, Material.WEEPING_VINES_PLANT
    );

    private ProtectedHarvestRules() {}

    public static boolean canPassProtection(Player player, Material blockType) {
        if (player == null || blockType == null || blockType == Material.AIR) return false;
        ItemStack tool = player.getInventory().getItemInMainHand();
        if (tool == null || tool.getType() == Material.AIR) return false;
        Material toolType = tool.getType();

        if (MINING_BLOCKS.contains(blockType)) return toolType.name().endsWith("_PICKAXE");
        if (isWoodResource(blockType)) return toolType.name().endsWith("_AXE");
        if (FARMING_BLOCKS.contains(blockType)) return toolType.name().endsWith("_HOE");
        if (HERBALISM_BLOCKS.contains(blockType)) return toolType == Material.SHEARS;
        return false;
    }

    private static boolean isWoodResource(Material material) {
        try {
            return Tag.LOGS.isTagged(material);
        } catch (Throwable ignored) {
            String key = material.name().toUpperCase(Locale.ROOT);
            return key.endsWith("_LOG") || key.endsWith("_WOOD") || key.endsWith("_STEM") || key.endsWith("_HYPHAE");
        }
    }
}
