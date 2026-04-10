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

    /**
     * Called after a player prestiges.
     * The provider should recalculate max mana with the reset affinity tier (0)
     * and clamp current mana accordingly.
     * Default no-op.
     */
    default void onPrestige(UUID uuid) {}
}
