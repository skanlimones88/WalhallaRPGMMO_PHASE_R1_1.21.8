package walhalla.mmo.core.api;

import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * API for cross-module profession/recipe operations.
 * Registered by WalhallaProfessions on enable.
 * Null-check always when accessing via WalhallaAPI.getProfessions().
 */
public interface ProfessionsAPI {

    /**
     * Picks a random recipe from a tier range (inclusive) that the player doesn't already have unlocked.
     *
     * @param tierLowInclusive   lower tier bound (e.g., 3 for T3-T4)
     * @param tierHighInclusive  upper tier bound (e.g., 4 for T3-T4)
     * @param playerUuid         player UUID
     * @return the recipe ID, or null if no eligible recipes exist
     */
    String pickRandomRecipeInTierRange(int tierLowInclusive, int tierHighInclusive, UUID playerUuid);

    /**
     * Unlocks a recipe for a player.
     *
     * @param player    the player
     * @param recipeId  the recipe ID to unlock
     * @return true if unlock was successful, false otherwise
     */
    boolean unlockRecipe(Player player, String recipeId);
}
