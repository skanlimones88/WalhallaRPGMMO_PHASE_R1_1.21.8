package walhalla.mmo.core.api;

import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.Map;

/**
 * Calculates a player's Gear Score (average Item Power across equipped gear).
 *
 * <p>Item Power per slot is read via reflection to avoid a hard compile dependency on
 * WalhallaWeapons. Falls back to a slot-based vanilla estimate (material tier × 100)
 * when the PDC keys are not present.</p>
 *
 * <p><b>Slot weights</b> (Albion-inspired, sum = 1.0):</p>
 * <ul>
 *   <li>Main hand (weapon): 0.40</li>
 *   <li>Head: 0.15</li>
 *   <li>Chest: 0.20</li>
 *   <li>Legs: 0.15</li>
 *   <li>Feet: 0.10</li>
 * </ul>
 *
 * <p>Off-hand and other slots are not counted in the weighted score.</p>
 */
public final class GearScoreCalculator {

    private static final org.bukkit.NamespacedKey KEY_ITEM_LEVEL =
        new org.bukkit.NamespacedKey("walhalla", "item_level");
    private static final org.bukkit.NamespacedKey KEY_ITEM_GRADE =
        new org.bukkit.NamespacedKey("walhalla", "item_grade");
    private static final org.bukkit.NamespacedKey KEY_ITEM_QUALITY =
        new org.bukkit.NamespacedKey("walhalla", "item_quality");

    /** Slot weights: must sum to 1.0 */
    private static final Map<EquipmentSlot, Double> WEIGHTS = Map.of(
        EquipmentSlot.HAND, 0.40,
        EquipmentSlot.HEAD, 0.15,
        EquipmentSlot.CHEST, 0.20,
        EquipmentSlot.LEGS, 0.15,
        EquipmentSlot.FEET, 0.10
    );

    private GearScoreCalculator() {}

    /**
     * Compute the weighted average Item Power across all weighted equipment slots.
     * Returns 0 if the player has no equipped items in tracked slots.
     */
    public static int calculate(Player player) {
        EntityEquipment equip = player.getEquipment();
        if (equip == null) return 0;

        double weightedSum = 0.0;
        double totalWeight = 0.0;

        for (Map.Entry<EquipmentSlot, Double> entry : WEIGHTS.entrySet()) {
            ItemStack item = equip.getItem(entry.getKey());
            if (item == null || item.getType().isAir()) continue;
            double weight = entry.getValue();
            weightedSum += itemPower(item) * weight;
            totalWeight += weight;
        }

        if (totalWeight <= 0.0) return 0;
        return (int) Math.round(weightedSum / totalWeight);
    }

    /**
     * Item Power of a single ItemStack.
     * Reads from Walhalla PDC if present; otherwise estimates from vanilla material.
     * Formula: (itemLevel × 100) + (grade × 100) + qualityIpBonus
     */
    public static int itemPower(ItemStack item) {
        if (item == null || item.getType().isAir()) return 0;
        var meta = item.getItemMeta();
        if (meta == null) return 0;
        var pdc = meta.getPersistentDataContainer();

        Integer level = pdc.get(KEY_ITEM_LEVEL, org.bukkit.persistence.PersistentDataType.INTEGER);
        if (level == null) {
            // Vanilla item — estimate from material
            return estimateVanillaLevel(item) * 100;
        }
        Integer grade = pdc.get(KEY_ITEM_GRADE, org.bukkit.persistence.PersistentDataType.INTEGER);
        String qualityName = pdc.get(KEY_ITEM_QUALITY, org.bukkit.persistence.PersistentDataType.STRING);
        int qualityBonus = parseQualityBonus(qualityName);
        int g = grade != null ? Math.max(0, Math.min(4, grade)) : 0;
        return (level * 100) + (g * 100) + qualityBonus;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static int estimateVanillaLevel(ItemStack item) {
        return switch (item.getType()) {
            case WOODEN_SWORD, WOODEN_AXE, WOODEN_PICKAXE, BOW, CROSSBOW -> 1;
            case STONE_SWORD, STONE_AXE, STONE_PICKAXE                   -> 2;
            case IRON_SWORD, IRON_AXE, IRON_PICKAXE, CHAINMAIL_HELMET,
                 CHAINMAIL_CHESTPLATE, CHAINMAIL_LEGGINGS, CHAINMAIL_BOOTS -> 3;
            case GOLDEN_SWORD, GOLDEN_AXE, GOLDEN_PICKAXE,
                 GOLDEN_HELMET, GOLDEN_CHESTPLATE, GOLDEN_LEGGINGS, GOLDEN_BOOTS -> 4;
            case DIAMOND_SWORD, DIAMOND_AXE, DIAMOND_PICKAXE,
                 DIAMOND_HELMET, DIAMOND_CHESTPLATE, DIAMOND_LEGGINGS, DIAMOND_BOOTS -> 6;
            case NETHERITE_SWORD, NETHERITE_AXE, NETHERITE_PICKAXE,
                 NETHERITE_HELMET, NETHERITE_CHESTPLATE, NETHERITE_LEGGINGS, NETHERITE_BOOTS -> 7;
            default -> 1;
        };
    }

    private static int parseQualityBonus(String qualityName) {
        if (qualityName == null) return 0;
        return switch (qualityName.toUpperCase()) {
            case "UNCOMMON" -> 20;
            case "RARE"     -> 40;
            case "EPIC"     -> 60;
            case "LEGENDARY"-> 100;
            default         -> 0; // COMMON / unknown
        };
    }
}
