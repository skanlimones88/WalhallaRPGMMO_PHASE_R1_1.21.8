package walhalla.mmo.core.api;

import java.util.UUID;

/**
 * Cross-module access to skill cooldown state.
 * Implemented by WalhallaSkills and exposed through WalhallaAPI.
 */
public interface CooldownProvider {

    boolean isOnCooldown(UUID playerUuid, String skillId);

    /** Remaining cooldown in milliseconds (0 when ready). */
    long getRemainingCooldown(UUID playerUuid, String skillId);

    /** Sets cooldown duration in milliseconds for the given skill. */
    void setCooldown(UUID playerUuid, String skillId, long durationMs);
}

