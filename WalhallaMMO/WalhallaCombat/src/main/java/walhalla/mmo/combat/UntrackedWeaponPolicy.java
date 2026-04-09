package walhalla.mmo.combat;

import java.util.Locale;
import java.util.logging.Logger;

/**
 * Defines how combat should behave when a weapon cannot be mapped to a tracked path (weaponKey == null).
 */
public enum UntrackedWeaponPolicy {
    /**
     * Backwards-compatible mode.
     * Unknown weapons are treated as SWORD for damage affinity lookup.
     */
    LEGACY_SWORD_FALLBACK,

    /**
     * Unknown weapons are allowed, but receive no weapon affinity bonus.
     */
    NEUTRAL_NO_AFFINITY,

    /**
     * Unknown weapons are blocked from combat damage pipelines.
     */
    BLOCK_DAMAGE;

    public static UntrackedWeaponPolicy fromConfig(String rawValue, Logger logger) {
        if (rawValue == null || rawValue.isBlank()) return LEGACY_SWORD_FALLBACK;
        try {
            return UntrackedWeaponPolicy.valueOf(rawValue.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            if (logger != null) {
                logger.warning("Unknown combat.untracked-weapon-policy.mode='" + rawValue
                    + "'. Using LEGACY_SWORD_FALLBACK.");
            }
            return LEGACY_SWORD_FALLBACK;
        }
    }

    public boolean shouldBlockDamage(String weaponKey) {
        return this == BLOCK_DAMAGE && weaponKey == null;
    }

    public String resolveDamageWeaponKey(String weaponKey) {
        return switch (this) {
            case LEGACY_SWORD_FALLBACK -> weaponKey != null ? weaponKey : "SWORD";
            case NEUTRAL_NO_AFFINITY, BLOCK_DAMAGE -> weaponKey;
        };
    }
}
