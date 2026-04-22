package walhalla.mmo.professions.api;

import org.bukkit.entity.Player;
import walhalla.mmo.core.api.ProfessionsAPI;
import walhalla.mmo.professions.crafting.CraftingRecipe;
import walhalla.mmo.professions.crafting.CraftingService;
import walhalla.mmo.professions.managers.RecipeUnlockManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Implementation of ProfessionsAPI.
 * Exposes recipe selection and unlock operations to other modules.
 */
public class ProfessionsAPIImpl implements ProfessionsAPI {

    private static final Random RNG = new Random();

    private final CraftingService craftingService;
    private final RecipeUnlockManager unlockManager;

    public ProfessionsAPIImpl(CraftingService craftingService, RecipeUnlockManager unlockManager) {
        this.craftingService = craftingService;
        this.unlockManager = unlockManager;
    }

    @Override
    public String pickRandomRecipeInTierRange(int tierLowInclusive, int tierHighInclusive, UUID playerUuid) {
        if (tierLowInclusive < 1 || tierHighInclusive < tierLowInclusive || tierLowInclusive > 8) {
            return null;
        }

        // Collect all recipes in the tier range
        List<String> eligible = new ArrayList<>();
        for (String recipeId : craftingService.allRecipeIds()) {
            CraftingRecipe recipe = craftingService.findRecipe(recipeId);
            if (recipe == null) continue;
            int tier = recipe.getTier();
            if (tier < tierLowInclusive || tier > tierHighInclusive) continue;

            // Check if player already has this recipe unlocked
            if (unlockManager.hasUnlocked(playerUuid, recipeId)) continue;

            eligible.add(recipeId);
        }

        if (eligible.isEmpty()) return null;
        return eligible.get(RNG.nextInt(eligible.size()));
    }

    @Override
    public boolean unlockRecipe(Player player, String recipeId) {
        if (player == null || recipeId == null || recipeId.isBlank()) {
            return false;
        }

        CraftingRecipe recipe = craftingService.findRecipe(recipeId);
        if (recipe == null) {
            return false;
        }

        // Mark as unlocked
        unlockManager.unlock(player.getUniqueId(), recipeId);
        return true;
    }
}
