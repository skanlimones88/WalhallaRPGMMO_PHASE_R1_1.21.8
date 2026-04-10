package walhalla.mmo.professions.managers;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public final class ProfessionResourceDropManager {

    private static final double LENYADOR_BONUS_BASE_CHANCE = 0.20D;
    private static final double MINERO_BONUS_BASE_CHANCE = 0.24D;
    private static final double BONUS_CHANCE_PER_LEVEL = 0.006D;
    private static final double BONUS_CHANCE_CAP = 0.60D;

    private static final Map<EntityType, Material> MOB_T1 = new EnumMap<>(EntityType.class);
    private static final Map<EntityType, Material> MOB_T2 = new EnumMap<>(EntityType.class);
    private static final Map<EntityType, Material> MOB_T3 = new EnumMap<>(EntityType.class);
    private static final Map<EntityType, Material> MOB_T4 = new EnumMap<>(EntityType.class);
    private static final Map<EntityType, Material> MOB_T5 = new EnumMap<>(EntityType.class);
    private static final Map<EntityType, Material> MOB_T6 = new EnumMap<>(EntityType.class);
    private static final Map<EntityType, Material> MOB_T7 = new EnumMap<>(EntityType.class);
    private static final Map<EntityType, Material> MOB_T8 = new EnumMap<>(EntityType.class);

    static {
        MOB_T1.put(EntityType.ZOMBIE, Material.ROTTEN_FLESH);
        MOB_T1.put(EntityType.SKELETON, Material.BONE);
        MOB_T1.put(EntityType.SPIDER, Material.STRING);
        MOB_T1.put(EntityType.COW, Material.LEATHER);

        MOB_T2.put(EntityType.CREEPER, Material.GUNPOWDER);
        MOB_T2.put(EntityType.CAVE_SPIDER, Material.SPIDER_EYE);
        MOB_T2.put(EntityType.RABBIT, Material.RABBIT_HIDE);
        MOB_T2.put(EntityType.SLIME, Material.SLIME_BALL);

        MOB_T3.put(EntityType.BLAZE, Material.BLAZE_POWDER);
        MOB_T3.put(EntityType.ENDERMAN, Material.ENDER_PEARL);
        MOB_T3.put(EntityType.WITCH, Material.GLASS_BOTTLE);
        MOB_T3.put(EntityType.DROWNED, Material.COPPER_INGOT);

        MOB_T4.put(EntityType.GHAST, Material.GHAST_TEAR);
        MOB_T4.put(EntityType.WITHER_SKELETON, Material.COAL);
        MOB_T4.put(EntityType.PIGLIN, Material.GOLD_NUGGET);

        MOB_T5.put(EntityType.PIGLIN_BRUTE, Material.GOLD_INGOT);
        MOB_T5.put(EntityType.GUARDIAN, Material.PRISMARINE_SHARD);
        MOB_T5.put(EntityType.ELDER_GUARDIAN, Material.PRISMARINE_CRYSTALS);

        MOB_T6.put(EntityType.EVOKER, Material.EMERALD);
        MOB_T6.put(EntityType.VINDICATOR, Material.IRON_INGOT);
        MOB_T6.put(EntityType.PHANTOM, Material.PHANTOM_MEMBRANE);

        MOB_T7.put(EntityType.WARDEN, Material.DIAMOND);
        MOB_T7.put(EntityType.WITHER, Material.NETHER_STAR);

        MOB_T8.put(EntityType.ENDER_DRAGON, Material.DRAGON_BREATH);
    }

    public void onBlockBreak(Player player, Material broken, Location location) {
        if (player == null || broken == null || location == null) return;
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null || !profile.hasBranchesSelected()) return;

        if (isWoodBlock(broken)) {
            if (!profile.hasBranch(Branch.LENYADOR)) return;
            int level = WalhallaAPI.get().getXP().getBranchLevel(profile, Branch.LENYADOR);
            if (!rollBonusDrop(LENYADOR_BONUS_BASE_CHANCE, level)) return;
            Material bonus = bonusForBlock(broken);
            if (bonus == null) return;
            int amount = bonusAmountForBlock(broken) + amountBonusFromLevel(level);
            drop(location, bonus, amount);
            return;
        }

        if (isOreBlock(broken)) {
            if (!profile.hasBranch(Branch.MINERO)) return;
            int level = WalhallaAPI.get().getXP().getBranchLevel(profile, Branch.MINERO);
            if (!rollBonusDrop(MINERO_BONUS_BASE_CHANCE, level)) return;
            Material bonus = bonusForBlock(broken);
            if (bonus == null) return;
            int amount = bonusAmountForBlock(broken) + amountBonusFromLevel(level);
            drop(location, bonus, amount);
            return;
        }

        Material bonus = bonusForBlock(broken);
        if (bonus == null) return;
        int amount = bonusAmountForBlock(broken);
        drop(location, bonus, amount);
    }

    public void onFishCatch(Player player, Location location) {
        if (player == null || location == null) return;
        Material[] pool = {
            Material.COD,
            Material.SALMON,
            Material.KELP,
            Material.PRISMARINE_SHARD,
            Material.GLOW_INK_SAC
        };
        Material rolled = pool[ThreadLocalRandom.current().nextInt(pool.length)];
        int amount = rolled == Material.PRISMARINE_SHARD ? 1 : 2;
        drop(location, rolled, amount);
    }

    public void onMobKill(Player killer, EntityType type, Location location) {
        if (killer == null || type == null || location == null) return;
        Material material = resolveMobDrop(type);
        if (material == null) return;
        int tier = mobTier(type);
        int amount = tier >= 6 ? 1 : ThreadLocalRandom.current().nextInt(1, 3);
        drop(location, material, amount);
    }

    private void drop(Location location, Material material, int amount) {
        World world = location.getWorld();
        if (world == null || amount <= 0) return;
        world.dropItemNaturally(location, new ItemStack(material, amount));
    }

    private boolean isWoodBlock(Material material) {
        String name = material.name();
        return name.contains("LOG") || name.contains("WOOD") || material == Material.BAMBOO_BLOCK;
    }

    private boolean isOreBlock(Material material) {
        String name = material.name();
        return name.contains("ORE") || material == Material.ANCIENT_DEBRIS;
    }

    private boolean rollBonusDrop(double baseChance, int branchLevel) {
        double chance = Math.min(BONUS_CHANCE_CAP, baseChance + (Math.max(0, branchLevel) * BONUS_CHANCE_PER_LEVEL));
        return ThreadLocalRandom.current().nextDouble() <= chance;
    }

    private int amountBonusFromLevel(int branchLevel) {
        if (branchLevel >= 45) return 2;
        if (branchLevel >= 20) return 1;
        return 0;
    }

    private Material bonusForBlock(Material material) {
        String name = material.name();
        if (name.contains("LOG") || name.contains("WOOD") || material == Material.BAMBOO_BLOCK) {
            if (name.contains("CHERRY") || name.contains("MANGROVE") || name.contains("DARK_OAK")) return Material.DARK_OAK_LOG;
            if (name.contains("JUNGLE") || name.contains("ACACIA")) return Material.ACACIA_LOG;
            if (name.contains("SPRUCE")) return Material.SPRUCE_LOG;
            if (name.contains("BIRCH")) return Material.BIRCH_LOG;
            return Material.OAK_LOG;
        }
        if (name.contains("ORE") || material == Material.ANCIENT_DEBRIS) {
            if (material == Material.ANCIENT_DEBRIS) return Material.NETHERITE_SCRAP;
            if (name.contains("DIAMOND")) return Material.DIAMOND;
            if (name.contains("EMERALD")) return Material.EMERALD;
            if (name.contains("GOLD")) return Material.RAW_GOLD;
            if (name.contains("IRON")) return Material.RAW_IRON;
            if (name.contains("COPPER")) return Material.RAW_COPPER;
            if (name.contains("LAPIS")) return Material.LAPIS_LAZULI;
            if (name.contains("REDSTONE")) return Material.REDSTONE;
            if (name.contains("QUARTZ")) return Material.QUARTZ;
            return Material.COAL;
        }
        if (isHerb(material)) {
            if (material == Material.NETHER_WART) return Material.NETHER_WART;
            if (material == Material.SUGAR_CANE) return Material.SUGAR_CANE;
            if (material == Material.BROWN_MUSHROOM || material == Material.RED_MUSHROOM) return material;
            return Material.WHEAT_SEEDS;
        }
        return null;
    }

    private int bonusAmountForBlock(Material material) {
        String name = material.name().toUpperCase(Locale.ROOT);
        if (name.contains("DIAMOND") || name.contains("EMERALD") || name.contains("ANCIENT_DEBRIS")) return 1;
        if (name.contains("ORE")) return 2;
        if (name.contains("LOG") || name.contains("WOOD")) return 2;
        return 1;
    }

    private boolean isHerb(Material material) {
        return switch (material) {
            case WHEAT, CARROTS, POTATOES, BEETROOTS,
                NETHER_WART, SWEET_BERRY_BUSH, PITCHER_PLANT,
                TORCHFLOWER, DANDELION, POPPY, BLUE_ORCHID, ALLIUM,
                AZURE_BLUET, RED_TULIP, ORANGE_TULIP, WHITE_TULIP,
                PINK_TULIP, OXEYE_DAISY, CORNFLOWER, LILY_OF_THE_VALLEY,
                WITHER_ROSE, SUNFLOWER, LILAC, ROSE_BUSH, PEONY, FERN,
                LARGE_FERN, TALL_GRASS, BROWN_MUSHROOM, RED_MUSHROOM,
                SUGAR_CANE, BAMBOO, CACTUS -> true;
            default -> false;
        };
    }

    private Material resolveMobDrop(EntityType type) {
        if (MOB_T8.containsKey(type)) return MOB_T8.get(type);
        if (MOB_T7.containsKey(type)) return MOB_T7.get(type);
        if (MOB_T6.containsKey(type)) return MOB_T6.get(type);
        if (MOB_T5.containsKey(type)) return MOB_T5.get(type);
        if (MOB_T4.containsKey(type)) return MOB_T4.get(type);
        if (MOB_T3.containsKey(type)) return MOB_T3.get(type);
        if (MOB_T2.containsKey(type)) return MOB_T2.get(type);
        return MOB_T1.get(type);
    }

    private int mobTier(EntityType type) {
        if (MOB_T8.containsKey(type)) return 8;
        if (MOB_T7.containsKey(type)) return 7;
        if (MOB_T6.containsKey(type)) return 6;
        if (MOB_T5.containsKey(type)) return 5;
        if (MOB_T4.containsKey(type)) return 4;
        if (MOB_T3.containsKey(type)) return 3;
        if (MOB_T2.containsKey(type)) return 2;
        if (MOB_T1.containsKey(type)) return 1;
        return 0;
    }
}
