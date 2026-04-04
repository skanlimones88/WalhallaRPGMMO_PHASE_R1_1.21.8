package walhalla.mmo.weapons.model;

import org.bukkit.Material;

import java.util.List;

/**
 * Immutable descriptor for a custom Walhalla weapon.
 *
 * baseDamage: raw attack damage added on top of vanilla (added via attribute modifier).
 * baseSpeed : attack speed offset (0 = vanilla default ~4 attacks/sec).
 * affinityXpPerKill: weapon affinity XP granted when the player kills with this weapon.
 */
public final class WeaponDefinition {

    public final String       id;
    public final String       displayName;
    public final String       weaponKey;   // SWORD / AXE / HAMMER / BOW / STAFF
    public final Material     material;
    public final WeaponTier   tier;
    public final double       baseDamage;
    public final double       baseSpeed;
    public final int          affinityXpPerKill;
    public final List<String> extraLore;

    public WeaponDefinition(String id, String displayName, String weaponKey,
                            Material material, WeaponTier tier,
                            double baseDamage, double baseSpeed,
                            int affinityXpPerKill, List<String> extraLore) {
        this.id               = id;
        this.displayName      = displayName;
        this.weaponKey        = weaponKey;
        this.material         = material;
        this.tier             = tier;
        this.baseDamage       = baseDamage;
        this.baseSpeed        = baseSpeed;
        this.affinityXpPerKill = affinityXpPerKill;
        this.extraLore        = List.copyOf(extraLore);
    }

    /** Effective damage after applying tier multiplier. */
    public double effectiveDamage() {
        return baseDamage * tier.damageMultiplier;
    }
}
