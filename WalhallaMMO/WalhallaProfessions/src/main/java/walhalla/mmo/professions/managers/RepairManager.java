package walhalla.mmo.professions.managers;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.managers.WeaponPathManager;

/**
 * HERRERO repair system.
 *
 * - Any player can repair T1-T4 gear for WCRAFT.
 * - Gear at 0% durability (max damage) can ONLY be repaired by HERRERO.
 * - HERRERO affinity tier gives a repair cost discount.
 * - Repair restores 50% of missing durability per use. Full repair = 2 uses.
 */
public class RepairManager {

    private final ProfessionXPManager xpManager;
    private final WeaponPathManager weaponPathManager;

    // Base WCRAFT cost by material tier
    private static final int COST_T1 = 5;
    private static final int COST_T2 = 15;
    private static final int COST_T3 = 40;
    private static final int COST_T4 = 100;
    private static final int COST_T5 = 250;
    private static final int COST_T6 = 600;

    // HERRERO affinity discount per tier
    private static final double[] HERRERO_DISCOUNT = {0.0, 0.05, 0.15, 0.25, 0.35, 0.50};

    public RepairManager(ProfessionXPManager xpManager, WeaponPathManager weaponPathManager) {
        this.xpManager = xpManager;
        this.weaponPathManager = weaponPathManager;
    }

    public enum RepairResult {
        SUCCESS, ALREADY_FULL, NOT_REPAIRABLE, NEEDS_HERRERO, INSUFFICIENT_WCRAFT
    }

    /**
     * Attempt to repair the item in the player's main hand.
     */
    public RepairResult repair(Player player) {
        ItemStack item = player.getInventory().getItemInMainHand();
        if (item == null || item.getType().isAir()) return RepairResult.NOT_REPAIRABLE;

        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof Damageable dmg)) return RepairResult.NOT_REPAIRABLE;

        int maxDur = item.getType().getMaxDurability();
        if (maxDur <= 0) return RepairResult.NOT_REPAIRABLE;
        if (dmg.getDamage() == 0) return RepairResult.ALREADY_FULL;

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) return RepairResult.NOT_REPAIRABLE;

        boolean isHerrero = profile.hasBranch(Branch.HERRERO);
        boolean isBroken = dmg.getDamage() >= maxDur;

        // Broken gear requires HERRERO
        if (isBroken && !isHerrero) return RepairResult.NEEDS_HERRERO;

        long cost = getRepairCost(item.getType(), profile, isHerrero);
        if (!profile.withdrawWcraft(cost)) return RepairResult.INSUFFICIENT_WCRAFT;

        // Restore 50% of missing durability
        int missing = dmg.getDamage();
        int restore = Math.max(1, missing / 2);
        dmg.setDamage(Math.max(0, missing - restore));
        item.setItemMeta(dmg);

        if (isHerrero) xpManager.onRepairAction(player);
        return RepairResult.SUCCESS;
    }

    public long getRepairCost(Material mat, PlayerProfile profile, boolean isHerrero) {
        int base = baseCost(mat);
        if (!isHerrero) return base;

        int tier = weaponPathManager.getAffinityTier(profile, "HAMMER"); // HERRERO uses hammer affinity
        double discount = HERRERO_DISCOUNT[Math.min(tier, HERRERO_DISCOUNT.length - 1)];
        return Math.max(1, Math.round(base * (1.0 - discount)));
    }

    private int baseCost(Material mat) {
        String name = mat.name();
        if (name.contains("WOOD") || name.contains("LEATHER") || name.contains("GOLDEN")) return COST_T1;
        if (name.contains("STONE") || name.contains("CHAINMAIL"))                          return COST_T2;
        if (name.contains("IRON"))                                                          return COST_T3;
        if (name.contains("DIAMOND"))                                                       return COST_T5;
        if (name.contains("NETHERITE"))                                                     return COST_T6;
        return COST_T4; // default mid
    }
}
