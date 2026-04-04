package walhalla.mmo.professions.crafting;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.player.Branch;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

public final class CraftingConfig {

    private final JavaPlugin plugin;
    private final File file;

    private final Map<String, CraftingStation> stations = new LinkedHashMap<>();
    private final Map<String, CraftingRecipe> recipes = new LinkedHashMap<>();
    private final Map<Material, String> stationByBlock = new EnumMap<>(Material.class);
    private final int[] tierXpThresholds = new int[8];
    private boolean importVanillaRecipes;

    public CraftingConfig(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "crafting.yml");
    }

    public void ensureExists() {
        if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
            plugin.getLogger().warning("Could not create WalhallaProfessions data folder.");
        }
        if (!file.exists()) {
            plugin.saveResource("crafting.yml", false);
        }
    }

    public void load() {
        ensureExists();
        stations.clear();
        recipes.clear();
        stationByBlock.clear();
        setDefaultThresholds();
        importVanillaRecipes = true;

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        loadThresholds(yaml);
        importVanillaRecipes = yaml.getBoolean("import-vanilla-recipes", true);
        loadStations(yaml);
        loadRecipes(yaml);
    }

    private void setDefaultThresholds() {
        int[] defaults = {0, 220, 600, 1300, 2400, 3900, 6000, 8800};
        System.arraycopy(defaults, 0, tierXpThresholds, 0, tierXpThresholds.length);
    }

    private void loadThresholds(YamlConfiguration yaml) {
        List<Integer> list = yaml.getIntegerList("tier-xp-thresholds");
        if (list == null || list.size() < 8) {
            return;
        }
        for (int i = 0; i < 8; i++) {
            tierXpThresholds[i] = Math.max(0, list.get(i));
        }
    }

    private void loadStations(YamlConfiguration yaml) {
        ConfigurationSection section = yaml.getConfigurationSection("stations");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            ConfigurationSection stationSec = section.getConfigurationSection(key);
            if (stationSec == null) {
                continue;
            }

            String id = key.trim().toLowerCase(Locale.ROOT);
            String display = stationSec.getString("display", id);
            Branch branch = parseBranch(stationSec.getString("branch"));
            if (branch == null) {
                plugin.getLogger().warning("Station " + id + " has invalid or missing branch.");
                continue;
            }
            stations.put(id, new CraftingStation(id, display, branch));

            List<String> rawBlocks = stationSec.getStringList("blocks");
            if (rawBlocks.isEmpty()) {
                rawBlocks = defaultBlocksForStation(id);
            }
            for (String raw : rawBlocks) {
                Material block = Material.matchMaterial(raw.toUpperCase(Locale.ROOT));
                if (block == null || !block.isBlock()) {
                    plugin.getLogger().warning("Station " + id + " has invalid block mapping: " + raw);
                    continue;
                }
                stationByBlock.put(block, id);
            }
        }
    }

    private List<String> defaultBlocksForStation(String stationId) {
        return switch (stationId) {
            case "forge" -> List.of("SMITHING_TABLE", "ANVIL", "CHIPPED_ANVIL", "DAMAGED_ANVIL");
            case "sawmill" -> List.of("LOOM", "FLETCHING_TABLE");
            case "smelter" -> List.of("FURNACE", "BLAST_FURNACE");
            case "alchemy" -> List.of("BREWING_STAND");
            case "kitchen" -> List.of("SMOKER", "CAMPFIRE");
            default -> List.of();
        };
    }

    private void loadRecipes(YamlConfiguration yaml) {
        ConfigurationSection section = yaml.getConfigurationSection("recipes");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            ConfigurationSection recipeSec = section.getConfigurationSection(key);
            if (recipeSec == null) {
                continue;
            }
            try {
                CraftingRecipe recipe = parseRecipe(key, recipeSec);
                if (recipe != null) {
                    recipes.put(recipe.getId(), recipe);
                }
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "Invalid recipe " + key + " in crafting.yml", ex);
            }
        }
    }

    private CraftingRecipe parseRecipe(String id, ConfigurationSection recipeSec) {
        String stationId = recipeSec.getString("station", "").trim().toLowerCase(Locale.ROOT);
        if (!stations.containsKey(stationId)) {
            plugin.getLogger().warning("Recipe " + id + " references unknown station " + stationId);
            return null;
        }
        Branch branch = parseBranch(recipeSec.getString("branch"));
        if (branch == null) {
            return null;
        }

        int tier = Math.max(1, Math.min(8, recipeSec.getInt("tier", 1)));

        String outputName = recipeSec.getString("output.material", "").trim().toUpperCase(Locale.ROOT);
        Material output = Material.matchMaterial(outputName);
        if (output == null) {
            plugin.getLogger().warning("Recipe " + id + " has invalid output material " + outputName);
            return null;
        }
        int outputAmount = Math.max(1, recipeSec.getInt("output.amount", 1));

        ConfigurationSection inputSec = recipeSec.getConfigurationSection("inputs");
        if (inputSec == null || inputSec.getKeys(false).isEmpty()) {
            plugin.getLogger().warning("Recipe " + id + " has no inputs.");
            return null;
        }

        Map<Material, Integer> inputs = new EnumMap<>(Material.class);
        for (String inputKey : inputSec.getKeys(false)) {
            Material mat = Material.matchMaterial(inputKey.toUpperCase(Locale.ROOT));
            if (mat == null) {
                plugin.getLogger().warning("Recipe " + id + " has invalid input material " + inputKey);
                continue;
            }
            int amount = Math.max(1, inputSec.getInt(inputKey, 1));
            inputs.put(mat, amount);
        }
        if (inputs.isEmpty()) {
            return null;
        }

        long wcraftCost = Math.max(0L, recipeSec.getLong("wcraft-cost", 0L));
        int xpReward = Math.max(1, recipeSec.getInt("xp-reward", 8));
        long wcraftReward = Math.max(0L, recipeSec.getLong("wcraft-reward", 0L));

        return new CraftingRecipe(
            id.trim().toLowerCase(Locale.ROOT),
            stationId,
            branch,
            tier,
            output,
            outputAmount,
            inputs,
            wcraftCost,
            xpReward,
            wcraftReward
        );
    }

    private Branch parseBranch(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Branch.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public String getStationForBlock(Material block) {
        if (block == null) {
            return null;
        }
        return stationByBlock.get(block);
    }

    public Set<Material> getStationBlocks() {
        if (stationByBlock.isEmpty()) {
            return Collections.emptySet();
        }
        return Collections.unmodifiableSet(EnumSet.copyOf(stationByBlock.keySet()));
    }

    public Map<String, CraftingStation> getStations() {
        return Collections.unmodifiableMap(stations);
    }

    public Map<String, CraftingRecipe> getRecipes() {
        return Collections.unmodifiableMap(recipes);
    }

    public int[] getTierXpThresholds() {
        return tierXpThresholds.clone();
    }

    public boolean importVanillaRecipes() {
        return importVanillaRecipes;
    }

    public List<CraftingRecipe> getRecipesForStation(String stationId) {
        String key = stationId == null ? "" : stationId.toLowerCase(Locale.ROOT);
        List<CraftingRecipe> list = new ArrayList<>();
        for (CraftingRecipe recipe : recipes.values()) {
            if (recipe.getStationId().equals(key)) {
                list.add(recipe);
            }
        }
        return list;
    }
}
