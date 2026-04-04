package walhalla.mmo.core.api;

import java.util.UUID;

/**
 * Provides mana data to WalhallaCore without a direct dependency on WalhallaSpells.
 * WalhallaSpells registers its ManaManager via WalhallaAPI.registerManaProvider().
 */
public interface ManaProvider {
    int getMana(UUID uuid);
    int getMaxMana(UUID uuid);

    /**
     * Attempts to consume mana.
     * Default no-op for providers that only expose read APIs.
     */
    default boolean consume(UUID uuid, int amount) {
        return true;
    }
}
