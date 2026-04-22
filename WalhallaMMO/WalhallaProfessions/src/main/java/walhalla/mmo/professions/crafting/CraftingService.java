package walhalla.mmo.professions.crafting;

import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.CampfireRecipe;
import org.bukkit.inventory.CookingRecipe;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.SmithingTransformRecipe;
import org.bukkit.inventory.SmokingRecipe;
import org.bukkit.inventory.StonecuttingRecipe;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.i18n.GameplayI18n;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.integration.IntegrationBus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public final class CraftingService {

    public record CraftResult(boolean success, String message, int crafted) {}

    private final CraftingConfig config;
    private walhalla.mmo.professions.managers.RecipeMasteryManager masteryManager;
    private final Map<String, CraftingRecipe> allRecipes = new LinkedHashMap<>();
    private final Map<String, List<CraftingRecipe>> recipesByStation = new LinkedHashMap<>();

    public CraftingService(CraftingConfig config) {
        this.config = config;
        rebuildRecipeIndex();
    }

    /** Optional — set after construction when mastery tracking is available. */
    public void setMasteryManager(walhalla.mmo.professions.managers.RecipeMasteryManager manager) {
        this.masteryManager = manager;
    }

    public walhalla.mmo.professions.managers.RecipeMasteryManager getMasteryManager() {
        return masteryManager;
    }

    public void reload() {
        config.load();
        rebuildRecipeIndex();
    }

    public Map<String, CraftingStation> getStations() {
        return config.getStations();
    }

    public List<CraftingRecipe> getRecipesForStation(String stationId) {
        String key = stationId == null ? "" : stationId.toLowerCase(Locale.ROOT);
        return new ArrayList<>(recipesByStation.getOrDefault(key, List.of()));
    }

    public CraftingStation getStation(String stationId) {
        if (stationId == null || stationId.isBlank()) return null;
        return config.getStations().get(stationId.toLowerCase(Locale.ROOT));
    }

    public List<CraftingRecipe> getAccessibleRecipes(PlayerProfile profile, String stationId) {
        CraftingStation station = getStation(stationId);
        if (profile == null || station == null || !profile.hasBranch(station.getBranch())) {
            return List.of();
        }

        int unlockedTier = unlockedTier(profile, station.getBranch());
        List<CraftingRecipe> accessible = new ArrayList<>();
        for (CraftingRecipe recipe : getRecipesForStation(station.getId())) {
            if (!profile.hasBranch(recipe.getBranch())) continue;
            if (recipe.getTier() > unlockedTier) continue;
            accessible.add(recipe);
        }
        return accessible;
    }

    public String getStationForBlock(Material block) {
        if (block == null) return null;
        String stationId = switch (block) {
            case SMITHING_TABLE, ANVIL, CHIPPED_ANVIL, DAMAGED_ANVIL -> "forge";
            case FURNACE, BLAST_FURNACE, STONECUTTER -> "smelter";
            case SMOKER, CAMPFIRE, SOUL_CAMPFIRE -> "kitchen";
            case BREWING_STAND, CAULDRON, WATER_CAULDRON, LAVA_CAULDRON, POWDER_SNOW_CAULDRON -> "alchemy";
            // Keep vanilla containers (CHEST/BARREL) usable as storage and never hijack them as stations.
            case CARTOGRAPHY_TABLE, LOOM -> "sawmill";
            default -> null;
        };
        return stationId != null && config.getStations().containsKey(stationId) ? stationId : null;
    }

    public CraftingRecipe findRecipe(String recipeId) {
        if (recipeId == null || recipeId.isBlank()) return null;
        return allRecipes.get(recipeId.toLowerCase(Locale.ROOT));
    }

    public List<String> allRecipeIds() {
        return new ArrayList<>(allRecipes.keySet());
    }

    public int unlockedTier(PlayerProfile profile, Branch branch) {
        if (profile == null || branch == null) return 1;
        long xp = profile.getBranchXP(branch);
        int[] thresholds = config.getTierXpThresholds();
        int tier = 1;
        for (int i = 0; i < thresholds.length; i++) {
            if (xp >= thresholds[i]) {
                tier = i + 1;
            } else {
                break;
            }
        }
        return Math.max(1, Math.min(8, tier));
    }

    public CraftResult craft(Player player, CraftingRecipe recipe, int amount) {
        if (player == null || recipe == null) {
            return new CraftResult(false, GameplayI18n.text(player, "crafting.error.invalid_request"), 0);
        }
        int count = Math.max(1, amount);

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) {
            return new CraftResult(false, GameplayI18n.text(player, "crafting.error.profile_not_loaded"), 0);
        }
        if (!profile.hasBranch(recipe.getBranch())) {
            return new CraftResult(false,
                GameplayI18n.text(player, "crafting.error.branch_required", recipe.getBranch().getDisplayName()), 0);
        }
        int unlocked = unlockedTier(profile, recipe.getBranch());
        if (unlocked < recipe.getTier()) {
            return new CraftResult(false,
                GameplayI18n.text(
                    player,
                    "crafting.error.tier_locked",
                    recipe.getBranch().getDisplayName(),
                    unlocked,
                    recipe.getTier()
                ),
                0
            );
        }

        // ── Mastery bonus application ─────────────────────────────────────────
        int mastery = masteryManager != null
            ? masteryManager.getMastery(player.getUniqueId(), recipe.getId()) : 0;
        double costMult = walhalla.mmo.professions.managers.RecipeMasteryManager.costMultiplier(mastery);

        int possibleByInputs = maxCraftsByInputs(player, recipe);
        if (possibleByInputs <= 0) {
            return new CraftResult(false, GameplayI18n.text(player, "crafting.error.not_enough_materials"), 0);
        }
        int possibleByWcraft = maxCraftsByWcraft(profile, recipe, costMult);
        int possibleByOutput = maxCraftsByOutputSpace(player, recipe);
        int craftable = Math.min(count, Math.min(possibleByInputs, Math.min(possibleByWcraft, possibleByOutput)));
        if (craftable <= 0) {
            if (possibleByOutput <= 0) {
                return new CraftResult(false, GameplayI18n.text(player, "crafting.error.no_output_space"), 0);
            }
            return new CraftResult(false, GameplayI18n.text(player, "crafting.error.not_enough_wcraft"), 0);
        }

        long totalCost = (long)(recipe.getWcraftCost() * craftable * costMult);
        // Atomic economy check-and-withdraw BEFORE inventory mutation so the rollback path is symmetric.
        if (totalCost > 0L && !profile.withdrawWcraft(totalCost)) {
            return new CraftResult(false, GameplayI18n.text(player, "crafting.error.not_enough_wcraft"), 0);
        }

        ItemStack[] storageSnapshot = cloneStorage(player.getInventory().getStorageContents());
        consumeInputs(player, recipe, craftable);

        if (!giveOutput(player, recipe, craftable)) {
            // Restore inventory snapshot and refund via deposit so concurrent wcraft changes aren't clobbered.
            player.getInventory().setStorageContents(storageSnapshot);
            if (totalCost > 0L) {
                profile.depositWcraft(totalCost);
            }
            return new CraftResult(false, GameplayI18n.text(player, "crafting.error.cancelled_no_space"), 0);
        }

        // Mastery bonus output — drops on ground rather than vanishing silently when inventory is full.
        int bonusPerCraft = walhalla.mmo.professions.managers.RecipeMasteryManager.bonusOutput(mastery);
        if (bonusPerCraft > 0) {
            giveOrDropOutput(player, recipe.getOutputMaterial(), bonusPerCraft * craftable);
        }

        int totalXp = recipe.getBranchXpReward() * craftable;
        long totalReward = recipe.getWcraftReward() * craftable;
        boolean xpApplied = WalhallaAPI.get().getBranch().grantXPChecked(player, recipe.getBranch(), totalXp);
        if (totalReward > 0L) {
            profile.depositWcraft(totalReward);
        }

        // Material return roll (#108)
        rollMaterialReturn(player, recipe, craftable, mastery);

        // Guild contribution for T6+ crafts (CANON §10: +20 GEXP per member, per item).
        if (recipe.getTier() >= 6) {
            for (int i = 0; i < craftable; i++) {
                IntegrationBus.fireGuildContribution(player.getUniqueId(), "CRAFT_T6_PLUS");
            }
        }

        // Increment mastery after a successful craft
        int newMastery = masteryManager != null
            ? masteryManager.incrementMastery(player.getUniqueId(), recipe.getId()) : 0;

        String masteryNote = newMastery > 0 && newMastery % 25 == 0
            ? " §d(Maestría " + newMastery + "!)" : "";
        String message = "Crafted " + craftable + "x " + prettyMaterial(recipe.getOutputMaterial())
            + " at " + recipe.getStationId().toUpperCase(Locale.ROOT)
            + ". XP +" + (xpApplied ? totalXp : 0)
            + (totalReward > 0L ? " | WCRAFT +" + totalReward : "")
            + masteryNote;
        String masteryNoteLocalized = newMastery > 0 && newMastery % 25 == 0
            ? GameplayI18n.text(player, "crafting.success.mastery_note", newMastery)
            : "";
        String rewardSegment = totalReward > 0L
            ? GameplayI18n.text(player, "crafting.success.reward_segment", totalReward)
            : "";
        message = GameplayI18n.text(
            player,
            "crafting.success.summary",
            craftable,
            prettyMaterial(recipe.getOutputMaterial()),
            recipe.getStationId().toUpperCase(Locale.ROOT),
            (xpApplied ? totalXp : 0),
            rewardSegment,
            masteryNoteLocalized
        );
        return new CraftResult(true, message, craftable);
    }

    public int maxCraftsByWcraft(PlayerProfile profile, CraftingRecipe recipe) {
        return maxCraftsByWcraft(profile, recipe, 1.0);
    }

    public int maxCraftsByWcraft(PlayerProfile profile, CraftingRecipe recipe, double costMult) {
        if (profile == null || recipe == null) return 0;
        long effectiveCost = (long)(recipe.getWcraftCost() * costMult);
        if (effectiveCost <= 0L) return Integer.MAX_VALUE;
        return (int) Math.min(Integer.MAX_VALUE, profile.getWcraft() / effectiveCost);
    }

    public int maxCraftsByInputs(Player player, CraftingRecipe recipe) {
        if (player == null || recipe == null) return 0;
        Map<Material, Integer> available = countInventory(player);
        int max = Integer.MAX_VALUE;
        for (Map.Entry<Material, Integer> req : recipe.getInputs().entrySet()) {
            int have = available.getOrDefault(req.getKey(), 0);
            int can = have / req.getValue();
            max = Math.min(max, can);
        }
        return max == Integer.MAX_VALUE ? 0 : max;
    }

    public int maxCraftsByOutputSpace(Player player, CraftingRecipe recipe) {
        if (player == null || recipe == null) return 0;
        Material output = recipe.getOutputMaterial();
        int perCraft = Math.max(1, recipe.getOutputAmount());
        int maxStack = output.getMaxStackSize();
        if (maxStack <= 0) return 0;

        int capacity = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (stack == null || stack.getType().isAir()) {
                capacity += maxStack;
                continue;
            }
            if (stack.getType() == output) {
                capacity += Math.max(0, maxStack - stack.getAmount());
            }
        }
        return Math.max(0, capacity / perCraft);
    }

    private Map<Material, Integer> countInventory(Player player) {
        Map<Material, Integer> map = new LinkedHashMap<>();
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (stack == null || stack.getType().isAir()) continue;
            map.merge(stack.getType(), stack.getAmount(), Integer::sum);
        }
        return map;
    }

    private void consumeInputs(Player player, CraftingRecipe recipe, int crafts) {
        Map<Material, Integer> needed = new LinkedHashMap<>();
        for (Map.Entry<Material, Integer> req : recipe.getInputs().entrySet()) {
            needed.put(req.getKey(), req.getValue() * crafts);
        }

        ItemStack[] storage = player.getInventory().getStorageContents();
        for (int i = 0; i < storage.length; i++) {
            ItemStack stack = storage[i];
            if (stack == null || stack.getType().isAir()) continue;
            Material material = stack.getType();
            int required = needed.getOrDefault(material, 0);
            if (required <= 0) continue;

            int remove = Math.min(required, stack.getAmount());
            int left = stack.getAmount() - remove;
            if (left <= 0) {
                storage[i] = null;
            } else {
                stack.setAmount(left);
                storage[i] = stack;
            }
            needed.put(material, required - remove);
        }
        player.getInventory().setStorageContents(storage);
    }

    private boolean giveOutput(Player player, CraftingRecipe recipe, int crafts) {
        int total = recipe.getOutputAmount() * crafts;
        Material output = recipe.getOutputMaterial();
        int maxStack = output.getMaxStackSize();
        if (maxStack <= 0) return false;

        // Refuse to partially fill: craftable is already sized by maxCraftsByOutputSpace, but re-check
        // in case something slipped (e.g., inventory churn between compute and execute).
        if (maxCraftsByOutputSpace(player, recipe) * recipe.getOutputAmount() < total) {
            return false;
        }

        while (total > 0) {
            int stackSize = Math.min(total, maxStack);
            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(new ItemStack(output, stackSize));
            for (ItemStack leftover : leftovers.values()) {
                if (leftover != null && !leftover.getType().isAir()) {
                    // Last-resort safety after the pre-check — drop rather than vanish.
                    player.getWorld().dropItemNaturally(player.getLocation(), leftover);
                }
            }
            total -= stackSize;
        }
        return true;
    }

    private void giveOrDropOutput(Player player, Material material, int amount) {
        if (amount <= 0 || material == null) return;
        int maxStack = material.getMaxStackSize();
        if (maxStack <= 0) return;
        int remaining = amount;
        while (remaining > 0) {
            int stackSize = Math.min(remaining, maxStack);
            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(new ItemStack(material, stackSize));
            for (ItemStack leftover : leftovers.values()) {
                if (leftover != null && !leftover.getType().isAir()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), leftover);
                }
            }
            remaining -= stackSize;
        }
    }

    // ── Material Return Rate (#108) ────────────────────────────────────────────

    private static final double BASE_RETURN_CHANCE = 0.05; // 5 % base
    private static final double MAX_RETURN_CHANCE  = 0.35; // 35 % cap
    private static final Random RETURN_RNG = new Random();

    /**
     * Rolls material returns after a successful craft.
     *
     * <p>Return chance = 5% base + mastery bonus (up to 15% at mastery 100) +
     * zone bonus (0% safe, 5% neutral, 10% dangerous).</p>
     *
     * <p>For each unit of each input consumed, independently rolls the return chance.
     * Returned materials are added to inventory (silently skipped if full).</p>
     *
     * @param player     the crafter
     * @param recipe     the recipe that was crafted
     * @param craftable  how many times it was crafted
     * @param mastery    current recipe mastery (0–100)
     */
    public void rollMaterialReturn(Player player, CraftingRecipe recipe, int craftable, int mastery) {
        double masteryBonus = Math.min(mastery, 100) * 0.0015; // up to +15% at mastery 100
        double zoneBonus = getZoneReturnBonus(player);
        double chance = Math.min(MAX_RETURN_CHANCE, BASE_RETURN_CHANCE + masteryBonus + zoneBonus);

        for (Map.Entry<Material, Integer> input : recipe.getInputs().entrySet()) {
            Material mat = input.getKey();
            int totalConsumed = input.getValue() * craftable;
            int returned = 0;
            for (int i = 0; i < totalConsumed; i++) {
                if (RETURN_RNG.nextDouble() < chance) returned++;
            }
            if (returned > 0) {
                giveOrDropOutput(player, mat, returned);
            }
        }
    }

    private double getZoneReturnBonus(Player player) {
        try {
            var zPlugin = player.getServer().getPluginManager().getPlugin("WalhallaZones");
            if (!(zPlugin instanceof walhalla.mmo.zones.WalhallaZonesPlugin zp)) return 0.0;
            var zone = zp.getZoneManager().getPlayerZone(player);
            if (zone == null) return 0.0;
            return switch (zone.getType()) {
                case SAFE, INTRAMUROS -> 0.0;
                case CONTESTED -> 0.05;
                case DANGEROUS -> 0.10;
                case BLACK -> 0.15;
            };
        } catch (Exception ignored) {
            return 0.0;
        }
    }

    private ItemStack[] cloneStorage(ItemStack[] storage) {
        ItemStack[] cloned = new ItemStack[storage.length];
        for (int i = 0; i < storage.length; i++) {
            ItemStack stack = storage[i];
            cloned[i] = stack == null ? null : stack.clone();
        }
        return cloned;
    }

    public String prettyMaterial(Material material) {
        String[] parts = material.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    private void rebuildRecipeIndex() {
        allRecipes.clear();
        recipesByStation.clear();

        for (CraftingRecipe recipe : config.getRecipes().values()) {
            registerRecipe(recipe);
        }

        if (config.importVanillaRecipes()) {
            importVanillaRecipes();
        }
    }

    private void registerRecipe(CraftingRecipe recipe) {
        allRecipes.put(recipe.getId(), recipe);
        recipesByStation.computeIfAbsent(recipe.getStationId(), ignored -> new ArrayList<>()).add(recipe);
        recipesByStation.get(recipe.getStationId()).sort(Comparator
            .comparingInt(CraftingRecipe::getTier)
            .thenComparing(CraftingRecipe::getId));
    }

    private void importVanillaRecipes() {
        Iterator<Recipe> iterator = Bukkit.recipeIterator();
        int generatedCounter = 0;
        while (iterator.hasNext()) {
            Recipe recipe = iterator.next();
            CraftingRecipe converted = convertVanillaRecipe(recipe, generatedCounter);
            if (converted == null) continue;

            String id = converted.getId();
            if (allRecipes.containsKey(id)) {
                id = id + "_" + generatedCounter;
                converted = new CraftingRecipe(
                    id,
                    converted.getStationId(),
                    converted.getBranch(),
                    converted.getTier(),
                    converted.getOutputMaterial(),
                    converted.getOutputAmount(),
                    converted.getInputs(),
                    converted.getWcraftCost(),
                    converted.getBranchXpReward(),
                    converted.getWcraftReward()
                );
            }
            registerRecipe(converted);
            generatedCounter++;
        }
    }

    private CraftingRecipe convertVanillaRecipe(Recipe recipe, int fallbackIndex) {
        if (recipe == null || recipe.getResult() == null || recipe.getResult().getType().isAir()) {
            return null;
        }

        Map<Material, Integer> inputs = extractInputs(recipe);
        if (inputs.isEmpty()) return null;

        ItemStack output = recipe.getResult();
        Material outType = output.getType();

        int tier = classifyTier(outType);
        String station = classifyStation(outType, config.vanillaCombatRecipesToForge());
        Branch branch = stationBranch(station);

        long wcraftCost = Math.max(0L, tier - 1L);
        int xpReward = 6 + (tier * 2);
        long wcraftReward = Math.max(1L, tier / 2L);

        String id = "vanilla:" + toRecipeId(recipe, fallbackIndex);
        return new CraftingRecipe(
            id,
            station,
            branch,
            tier,
            outType,
            Math.max(1, output.getAmount()),
            inputs,
            wcraftCost,
            xpReward,
            wcraftReward
        );
    }

    private String toRecipeId(Recipe recipe, int fallbackIndex) {
        if (recipe instanceof Keyed keyed) {
            return keyed.getKey().toString().toLowerCase(Locale.ROOT).replace('/', '_');
        }
        return "generated_" + fallbackIndex;
    }

    private Map<Material, Integer> extractInputs(Recipe recipe) {
        Map<Material, Integer> inputs = new EnumMap<>(Material.class);

        if (recipe instanceof ShapedRecipe shaped) {
            Map<Character, RecipeChoice> choiceMap = shaped.getChoiceMap();
            for (String row : shaped.getShape()) {
                if (row == null) continue;
                for (char c : row.toCharArray()) {
                    if (c == ' ') continue;
                    RecipeChoice choice = choiceMap.get(c);
                    Material mat = resolveChoiceMaterial(choice);
                    if (mat == null) continue;
                    inputs.merge(mat, 1, Integer::sum);
                }
            }
            return inputs;
        }

        if (recipe instanceof ShapelessRecipe shapeless) {
            for (RecipeChoice choice : shapeless.getChoiceList()) {
                Material mat = resolveChoiceMaterial(choice);
                if (mat == null) continue;
                inputs.merge(mat, 1, Integer::sum);
            }
            return inputs;
        }

        if (recipe instanceof SmithingTransformRecipe smithing) {
            addChoice(inputs, smithing.getTemplate(), 1);
            addChoice(inputs, smithing.getBase(), 1);
            addChoice(inputs, smithing.getAddition(), 1);
            return inputs;
        }

        if (recipe instanceof StonecuttingRecipe stonecutting) {
            addChoice(inputs, stonecutting.getInputChoice(), 1);
            return inputs;
        }

        if (recipe instanceof FurnaceRecipe furnace) {
            addChoice(inputs, furnace.getInputChoice(), 1);
            return inputs;
        }
        if (recipe instanceof SmokingRecipe smoking) {
            addChoice(inputs, smoking.getInputChoice(), 1);
            return inputs;
        }
        if (recipe instanceof CampfireRecipe campfire) {
            addChoice(inputs, campfire.getInputChoice(), 1);
            return inputs;
        }
        if (recipe instanceof CookingRecipe<?> genericCooking) {
            addChoice(inputs, genericCooking.getInputChoice(), 1);
            return inputs;
        }

        return inputs;
    }

    private void addChoice(Map<Material, Integer> inputs, RecipeChoice choice, int count) {
        Material material = resolveChoiceMaterial(choice);
        if (material == null) return;
        inputs.merge(material, count, Integer::sum);
    }

    private Material resolveChoiceMaterial(RecipeChoice choice) {
        if (choice == null) return null;
        if (choice instanceof RecipeChoice.MaterialChoice materialChoice) {
            List<Material> choices = materialChoice.getChoices();
            return choices.isEmpty() ? null : choices.getFirst();
        }
        if (choice instanceof RecipeChoice.ExactChoice exactChoice) {
            List<ItemStack> choices = exactChoice.getChoices();
            return choices.isEmpty() ? null : choices.getFirst().getType();
        }
        return null;
    }

    private int classifyTier(Material material) {
        String name = material.name();
        if (name.contains("NETHERITE") || name.contains("END_CRYSTAL") || name.contains("DRAGON")) return 8;
        if (name.contains("DIAMOND") || name.contains("ANCIENT_DEBRIS") || name.contains("NETHER_STAR")) return 7;
        if (name.contains("OBSIDIAN") || name.contains("EMERALD") || name.contains("TRIDENT")) return 6;
        if (name.contains("GOLD")) return 5;
        if (name.contains("IRON") || name.contains("LAPIS")) return 4;
        if (name.contains("COPPER") || name.contains("REDSTONE")) return 3;
        if (name.contains("STONE") || name.contains("CHAINMAIL")) return 2;
        return 1;
    }

    private String classifyStation(Material material, boolean combatRecipesToForge) {
        String name = material.name();
        Set<String> fishFood = Set.of("COD", "SALMON", "TROPICAL_FISH", "PUFFERFISH", "KELP");

        if (combatRecipesToForge) {
            boolean combatGear = name.contains("SWORD")
                || name.contains("AXE")
                || name.contains("BOW")
                || name.contains("CROSSBOW")
                || name.contains("TRIDENT")
                || name.contains("SHIELD")
                || name.contains("MACE")
                || name.contains("BLAZE_ROD")
                || name.contains("CHESTPLATE")
                || name.contains("HELMET")
                || name.contains("LEGGINGS")
                || name.contains("BOOTS");
            if (combatGear) return "forge";
        }

        if (name.contains("SWORD") || name.contains("AXE") || name.contains("PICKAXE")
            || name.contains("CHESTPLATE") || name.contains("HELMET") || name.contains("LEGGINGS")
            || name.contains("BOOTS") || name.contains("SHIELD") || name.contains("MACE")) {
            return "forge";
        }
        if (name.contains("POTION") || name.contains("BREWING") || name.contains("SPIDER_EYE")
            || name.contains("BLAZE_POWDER") || name.contains("GHAST_TEAR")) {
            return "alchemy";
        }
        if (name.contains("PLANK") || name.contains("WOOD") || name.contains("LOG") || name.contains("STICK")
            || name.contains("BOOKSHELF") || name.contains("CHEST")) {
            return "sawmill";
        }
        if (name.contains("INGOT") || name.contains("NUGGET") || name.contains("ORE")
            || name.contains("STONE") || name.contains("GLASS") || name.contains("BRICK")) {
            return "smelter";
        }
        if (fishFood.stream().anyMatch(name::contains) || name.contains("COOKED") || name.contains("BREAD")
            || name.contains("STEW") || name.contains("PIE")) {
            return "kitchen";
        }
        return "smelter";
    }

    private Branch stationBranch(String station) {
        return switch (station) {
            case "sawmill" -> Branch.LENYADOR;
            case "smelter" -> Branch.MINERO;
            case "alchemy" -> Branch.DON_HIERBAS;
            case "kitchen" -> Branch.PESCADOR;
            default -> Branch.HERRERO;
        };
    }
}
