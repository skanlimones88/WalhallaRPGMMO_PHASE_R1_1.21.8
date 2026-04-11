package walhalla.mmo.professions.managers;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.util.EnumSet;
import java.util.Set;

/**
 * Grants branch XP and WCRAFT for trade profession actions.
 */
public class ProfessionXPManager {

    // ── Material sets per trade branch ────────────────────────────────────────

    private static final Set<Material> LOGS = EnumSet.of(
        Material.OAK_LOG, Material.SPRUCE_LOG, Material.BIRCH_LOG,
        Material.JUNGLE_LOG, Material.ACACIA_LOG, Material.DARK_OAK_LOG,
        Material.MANGROVE_LOG, Material.CHERRY_LOG, Material.BAMBOO_BLOCK,
        Material.OAK_WOOD, Material.SPRUCE_WOOD, Material.BIRCH_WOOD,
        Material.JUNGLE_WOOD, Material.ACACIA_WOOD, Material.DARK_OAK_WOOD
    );

    private static final Set<Material> ORES = EnumSet.of(
        Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE,
        Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE,
        Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE,
        Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE,
        Material.EMERALD_ORE, Material.DEEPSLATE_EMERALD_ORE,
        Material.LAPIS_ORE, Material.DEEPSLATE_LAPIS_ORE,
        Material.REDSTONE_ORE, Material.DEEPSLATE_REDSTONE_ORE,
        Material.COPPER_ORE, Material.DEEPSLATE_COPPER_ORE,
        Material.NETHER_QUARTZ_ORE, Material.NETHER_GOLD_ORE,
        Material.ANCIENT_DEBRIS
    );

    private static final Set<Material> HERBS = EnumSet.of(
        Material.WHEAT, Material.CARROTS, Material.POTATOES, Material.BEETROOTS,
        Material.NETHER_WART, Material.SWEET_BERRY_BUSH, Material.PITCHER_PLANT,
        Material.TORCHFLOWER, Material.DANDELION, Material.POPPY,
        Material.BLUE_ORCHID, Material.ALLIUM, Material.AZURE_BLUET,
        Material.RED_TULIP, Material.ORANGE_TULIP, Material.WHITE_TULIP,
        Material.PINK_TULIP, Material.OXEYE_DAISY, Material.CORNFLOWER,
        Material.LILY_OF_THE_VALLEY, Material.WITHER_ROSE,
        Material.SUNFLOWER, Material.LILAC, Material.ROSE_BUSH, Material.PEONY,
        Material.FERN, Material.LARGE_FERN, Material.TALL_GRASS,
        Material.BROWN_MUSHROOM, Material.RED_MUSHROOM,
        Material.SUGAR_CANE, Material.BAMBOO, Material.CACTUS
    );

    // WCRAFT per action
    private static final long WCRAFT_LENYADOR = 3L;
    private static final long WCRAFT_MINERO   = 5L;
    private static final long WCRAFT_HIERBAS  = 2L;
    private static final long WCRAFT_PESCADOR = 4L;
    private static final long WCRAFT_HERRERO  = 5L;

    // Base XP per generic action (fish/repair/herbs).
    private static final long XP_BASE_ACTION = 10L;

    public void onBlockBreak(Player player, Material broken) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null || !profile.hasBranchesSelected()) return;

        if (LOGS.contains(broken) && profile.hasBranch(Branch.LENYADOR)) {
            int level = WalhallaAPI.get().getXP().getBranchLevel(profile, Branch.LENYADOR);
            long xpGain = woodcuttingXpFor(broken, level);
            long wcraftGain = WCRAFT_LENYADOR + (level / 20L);
            grantXPAndCurrency(player, profile, Branch.LENYADOR, xpGain, wcraftGain);
            // LENYADOR L25 — Visión del Bosque: Night Vision 3 s after each chop
            if (TradeSkillRegistry.isUnlocked(Branch.LENYADOR, level, "len_vision_bosque")) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 60, 0, false, false));
            }
        } else if (ORES.contains(broken) && profile.hasBranch(Branch.MINERO)) {
            int level = WalhallaAPI.get().getXP().getBranchLevel(profile, Branch.MINERO);
            long xpGain = miningXpFor(broken, level);
            long wcraftGain = WCRAFT_MINERO + (level / 15L) + (isHighTierOre(broken) ? 1L : 0L);
            grantXPAndCurrency(player, profile, Branch.MINERO, xpGain, wcraftGain);
            // MINERO L25 — Visión Subterránea: Night Vision 3 s after each ore mined
            if (TradeSkillRegistry.isUnlocked(Branch.MINERO, level, "min_vision_subterranea")) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 60, 0, false, false));
            }
        } else if (HERBS.contains(broken) && profile.hasBranch(Branch.DON_HIERBAS)) {
            grantXPAndCurrency(player, profile, Branch.DON_HIERBAS, XP_BASE_ACTION, WCRAFT_HIERBAS);
            // DON_HIERBAS L15 — Conocimiento Herbal: Regeneration I 3 s after each harvest
            int level = WalhallaAPI.get().getXP().getBranchLevel(profile, Branch.DON_HIERBAS);
            if (TradeSkillRegistry.isUnlocked(Branch.DON_HIERBAS, level, "dh_conocimiento")) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 60, 0, false, false));
            }
        }
    }

    public void onFishCatch(Player player) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null || !profile.hasBranch(Branch.PESCADOR)) return;
        grantXPAndCurrency(player, profile, Branch.PESCADOR, XP_BASE_ACTION, WCRAFT_PESCADOR);
    }

    public void onRepairAction(Player player) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null || !profile.hasBranch(Branch.HERRERO)) return;
        grantXPAndCurrency(player, profile, Branch.HERRERO, XP_BASE_ACTION, WCRAFT_HERRERO);
    }

    private long woodcuttingXpFor(Material broken, int branchLevel) {
        long baseXp = switch (broken) {
            case DARK_OAK_LOG, MANGROVE_LOG, CHERRY_LOG, JUNGLE_LOG, ACACIA_LOG -> 12L;
            case BAMBOO_BLOCK -> 11L;
            default -> 10L;
        };
        return baseXp + (Math.max(0, branchLevel) / 8L);
    }

    private long miningXpFor(Material broken, int branchLevel) {
        String name = broken.name();
        long baseXp;
        if (broken == Material.ANCIENT_DEBRIS) {
            baseXp = 32L;
        } else if (name.contains("DIAMOND") || name.contains("EMERALD")) {
            baseXp = 22L;
        } else if (name.contains("GOLD") || name.contains("IRON") || name.contains("COPPER")) {
            baseXp = 16L;
        } else if (name.contains("LAPIS") || name.contains("REDSTONE")) {
            baseXp = 15L;
        } else if (name.contains("QUARTZ")) {
            baseXp = 12L;
        } else {
            baseXp = 10L;
        }
        return baseXp + (Math.max(0, branchLevel) / 6L);
    }

    private boolean isHighTierOre(Material broken) {
        return broken == Material.ANCIENT_DEBRIS
            || broken.name().contains("DIAMOND")
            || broken.name().contains("EMERALD");
    }

    private void grantXPAndCurrency(Player player, PlayerProfile profile,
                                     Branch branch, long xpGain, long wcraft) {
        WalhallaAPI.get().getBranch().grantXP(player, branch, Math.max(1L, xpGain));
        profile.depositWcraft(wcraft);
    }
}
