package walhalla.mmo.weapons.model;

import java.util.random.RandomGenerator;

/**
 * Quality (rareza) de un arma Walhalla.
 *
 * <p>Replaces the old {@code WeaponTier} enum. "Quality" is the correct Albion-inspired term:
 * it is a <em>crafting roll result</em>, not a progression tier.
 * Rolled randomly at item creation using weighted probability.</p>
 *
 * <p>Item Power contribution: {@code quality.ipBonus} added on top of itemLevel and grade.</p>
 */
public enum WeaponQuality {
    //                color  displayName       ipBonus  weight  damageMultiplier
    COMMON    ("§f", "Normal",       0,   689, 1.00),
    UNCOMMON  ("§a", "Good",        20,   250, 1.10),
    RARE      ("§9", "Outstanding", 40,    50, 1.22),
    EPIC      ("§5", "Excellent",   60,     9, 1.38),
    LEGENDARY ("§6", "Masterpiece", 100,    1, 1.60);

    /** Chat-color code prefix for this quality. */
    public final String color;
    /** Human-readable quality name (English). */
    public final String displayName;
    /** IP bonus added to the item's Item Power total. */
    public final int    ipBonus;
    /**
     * Relative weight for the weighted-random roll on craft.
     * Higher weight = more common. Total of all weights = 999.
     */
    public final int    weight;
    /** Damage multiplier applied on top of the weapon's base damage. */
    public final double damageMultiplier;

    private static final int TOTAL_WEIGHT;
    static {
        int sum = 0;
        for (WeaponQuality q : values()) sum += q.weight;
        TOTAL_WEIGHT = sum;
    }

    WeaponQuality(String color, String displayName, int ipBonus, int weight, double damageMultiplier) {
        this.color             = color;
        this.displayName       = displayName;
        this.ipBonus           = ipBonus;
        this.weight            = weight;
        this.damageMultiplier  = damageMultiplier;
    }

    /**
     * Roll a random quality using weighted probability.
     * COMMON ≈ 68.9 %, GOOD ≈ 25 %, OUTSTANDING ≈ 5 %, EXCELLENT ≈ 0.9 %, MASTERPIECE ≈ 0.1 %
     */
    public static WeaponQuality roll(RandomGenerator rng) {
        int r = rng.nextInt(TOTAL_WEIGHT);
        int cumulative = 0;
        for (WeaponQuality q : values()) {
            cumulative += q.weight;
            if (r < cumulative) return q;
        }
        return COMMON; // unreachable
    }

    /** Parse from PDC string, falls back to COMMON if unknown. */
    public static WeaponQuality fromString(String s) {
        if (s == null) return COMMON;
        try {
            return valueOf(s.toUpperCase());
        } catch (IllegalArgumentException e) {
            return COMMON;
        }
    }
}
