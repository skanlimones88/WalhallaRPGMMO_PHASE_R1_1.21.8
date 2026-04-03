package walhalla.mmo.core.api;

/**
 * Computed combat stats for a player, derived from branch XP.
 *
 *   Strength     (STR) — GUERRERO XP → +1% physical damage per point
 *   Intelligence (INT) — MAGO XP     → +1% magic/element damage per point + max mana
 *   Endurance    (END) — TANQUE XP   → defense rating: dmg*(1 - END/(END+100))
 *   Dexterity    (DEX) — CAZADOR XP  → +0.5% bonus crit chance per point, cap 40%
 *
 * 1 stat point = 1 000 branch XP.
 * Max at 100 000 XP = 100 points (e.g. END 100 ≈ 50% damage reduction, DEX 100 = 40% crit).
 */
public record CombatStats(int strength, int intelligence, int endurance, int dexterity) {

    public static final CombatStats ZERO = new CombatStats(0, 0, 0, 0);

    /** Fractional bonus for physical damage: +1% per STR point. */
    public double physicalBonus() { return strength / 100.0; }

    /** Fractional bonus for magic/element damage: +1% per INT point. */
    public double magicBonus() { return intelligence / 100.0; }

    /**
     * Damage multiplier after applying this defense rating (victim's END).
     * Formula: 1 - (END / (END + 100)) → smoothly approaches 0, never hits it.
     * At END=0: no reduction. At END=100: 50% reduction. At END=200: 67% reduction.
     */
    public double defenseMultiplier() {
        if (endurance <= 0) return 1.0;
        return 1.0 - (endurance / (endurance + 100.0));
    }

    /**
     * Bonus crit chance (0.0 – 0.40) from DEX.
     * +0.5% per DEX point, hard-capped at 40%.
     */
    public double critChanceBonus() {
        return Math.min(dexterity * 0.005, 0.40);
    }
}
