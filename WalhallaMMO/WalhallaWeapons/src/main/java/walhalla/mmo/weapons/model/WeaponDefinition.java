package walhalla.mmo.weapons.model;

import org.bukkit.Material;

import java.util.List;

/**
 * Immutable descriptor for a custom Walhalla weapon.
 *
 * <p>Notes:
 * <ul>
 *   <li>{@code itemLevel} is the T1-T8 tier — determines base Item Power and relevant content zone.</li>
 *   <li>{@code quality} is the catalog/base quality used for admin display. The <em>actual</em>
 *       crafted quality is rolled at item creation and stored in the ItemStack PDC.</li>
 *   <li>{@link #itemPower()} returns base IP (level + catalog quality, no grade). Grade bonus
 *       is instance-level — use {@code WeaponItem.getItemPower(ItemStack)} for a live item.</li>
 * </ul>
 */
public final class WeaponDefinition {

    public final String         id;
    public final String         displayName;
    public final String         weaponKey;     // SWORD / AXE / HAMMER / BOW / STAFF
    public final Material       material;
    /** Catalog/base quality — actual crafted quality is rolled per-item. */
    public final WeaponQuality  quality;
    /** Item Level T1-T8: base IP factor (itemLevel × 100). */
    public final int            itemLevel;
    public final double         baseDamage;
    public final double         baseSpeed;
    public final int            affinityXpPerKill;
    public final List<String>   extraLore;

    public WeaponDefinition(String id, String displayName, String weaponKey,
                            Material material, WeaponQuality quality, int itemLevel,
                            double baseDamage, double baseSpeed,
                            int affinityXpPerKill, List<String> extraLore) {
        this.id                = id;
        this.displayName       = displayName;
        this.weaponKey         = weaponKey;
        this.material          = material;
        this.quality           = quality;
        this.itemLevel         = Math.max(1, Math.min(8, itemLevel));
        this.baseDamage        = baseDamage;
        this.baseSpeed         = baseSpeed;
        this.affinityXpPerKill = affinityXpPerKill;
        this.extraLore         = List.copyOf(extraLore);
    }

    /** Effective damage after applying catalog quality multiplier. */
    public double effectiveDamage() {
        return baseDamage * quality.damageMultiplier;
    }

    /** Effective damage for a specific (rolled) quality. */
    public double effectiveDamage(WeaponQuality rolledQuality) {
        return baseDamage * rolledQuality.damageMultiplier;
    }

    /**
     * Base Item Power from definition (itemLevel × 100 + quality.ipBonus).
     * Does NOT include grade bonus — use {@code WeaponItem.getItemPower(ItemStack)} for a live item.
     */
    public int itemPower() {
        return itemLevel * 100 + quality.ipBonus;
    }
}
