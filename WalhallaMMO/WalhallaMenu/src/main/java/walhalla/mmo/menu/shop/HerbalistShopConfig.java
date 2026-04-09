package walhalla.mmo.menu.shop;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;

public final class HerbalistShopConfig {

    public record PotionProduct(
        String id,
        Material material,
        String displayName,
        long price,
        int tier,
        PotionType basePotionType,
        PotionEffectType customEffectType,
        int customEffectDurationSeconds,
        int customEffectAmplifier,
        List<String> description
    ) {
    }

    private final JavaPlugin plugin;
    private final File file;
    private YamlConfiguration yaml;

    private boolean requireHerbalistBranch;
    private final Map<Material, Integer> materialTiers = new LinkedHashMap<>();
    private final Map<Material, Long> materialBuyPrices = new LinkedHashMap<>();
    private final Map<Material, Long> materialSellPrices = new LinkedHashMap<>();
    private final List<PotionProduct> potionProducts = new ArrayList<>();
    private final Map<String, TierProfile> profiles = new LinkedHashMap<>();
    private String defaultProfileId = "default";

    public HerbalistShopConfig(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "herbalist-shop.yml");
    }

    public void ensureExists() {
        if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
            plugin.getLogger().warning("Could not create WalhallaMenu data folder.");
        }
        if (!file.exists()) {
            plugin.saveResource("herbalist-shop.yml", false);
        }
    }

    public void load() {
        ensureExists();
        yaml = YamlConfiguration.loadConfiguration(file);

        requireHerbalistBranch = yaml.getBoolean("shop.require-herbalist-branch", true);

        materialTiers.clear();
        ConfigurationSection tierSection = yaml.getConfigurationSection("material-tiers");
        if (tierSection != null) {
            for (String key : tierSection.getKeys(false)) {
                Material material = parseMaterial(key);
                if (material != null) {
                    materialTiers.put(material, Math.max(1, tierSection.getInt(key, 1)));
                }
            }
        }

        loadProfiles();

        materialBuyPrices.clear();
        ConfigurationSection buySection = yaml.getConfigurationSection("buy-materials");
        if (buySection != null) {
            for (String key : buySection.getKeys(false)) {
                Material material = parseMaterial(key);
                if (material != null) {
                    materialBuyPrices.put(material, Math.max(0L, buySection.getLong(key)));
                }
            }
        }

        materialSellPrices.clear();
        ConfigurationSection sellSection = yaml.getConfigurationSection("sell-materials");
        if (sellSection != null) {
            for (String key : sellSection.getKeys(false)) {
                Material material = parseMaterial(key);
                if (material != null) {
                    materialSellPrices.put(material, Math.max(0L, sellSection.getLong(key)));
                }
            }
        }

        potionProducts.clear();
        ConfigurationSection potions = yaml.getConfigurationSection("potions");
        if (potions != null) {
            for (String id : potions.getKeys(false)) {
                ConfigurationSection section = potions.getConfigurationSection(id);
                if (section == null) {
                    continue;
                }
                Material icon = parseMaterial(section.getString("material"));
                if (icon == null || (!icon.name().endsWith("POTION") && icon != Material.TIPPED_ARROW)) {
                    icon = Material.POTION;
                }
                String displayName = color(section.getString("name", "&aPotion"));
                long price = Math.max(0L, section.getLong("price", 0L));
                int tier = Math.max(1, section.getInt("tier", inferPotionTier(section.getString("base-potion-type"))));
                PotionType basePotionType = parsePotionType(section.getString("base-potion-type"));
                PotionEffectType customEffectType = parsePotionEffectType(section.getString("custom-effect.type"));
                int duration = Math.max(1, section.getInt("custom-effect.duration-seconds", 45));
                int amplifier = Math.max(0, section.getInt("custom-effect.amplifier", 0));
                List<String> description = new ArrayList<>();
                for (String line : section.getStringList("description")) {
                    description.add(color(line));
                }
                potionProducts.add(
                    new PotionProduct(
                        id,
                        icon,
                        displayName,
                        price,
                        tier,
                        basePotionType,
                        customEffectType,
                        duration,
                        amplifier,
                        description
                    )
                );
            }
        }
    }

    private void loadProfiles() {
        profiles.clear();
        defaultProfileId = "default";

        ConfigurationSection profileSection = yaml.getConfigurationSection("profiles");
        if (profileSection != null) {
            for (String rawId : profileSection.getKeys(false)) {
                ConfigurationSection section = profileSection.getConfigurationSection(rawId);
                if (section == null) {
                    continue;
                }
                String id = rawId.toLowerCase(Locale.ROOT);
                String display = section.getString("display", rawId);
                int minTier = Math.max(1, section.getInt("min-tier", 1));
                int maxTier = Math.max(minTier, section.getInt("max-tier", 8));
                profiles.put(id, new TierProfile(id, display, minTier, maxTier));
            }
        }

        String configuredDefault = yaml.getString("default-profile", "default");
        if (configuredDefault != null && !configuredDefault.isBlank()) {
            defaultProfileId = configuredDefault.toLowerCase(Locale.ROOT);
        }

        if (profiles.isEmpty()) {
            profiles.put("default", new TierProfile("default", "Default Vendor", 1, 8));
            defaultProfileId = "default";
            return;
        }
        if (!profiles.containsKey(defaultProfileId)) {
            defaultProfileId = profiles.keySet().iterator().next();
        }
    }

    public void reload() {
        load();
    }

    public boolean save() {
        if (yaml == null) {
            return false;
        }
        try {
            yaml.save(file);
            return true;
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not save herbalist-shop.yml", ex);
            return false;
        }
    }

    public boolean requireHerbalistBranch() {
        return requireHerbalistBranch;
    }

    public String getDefaultProfileId() {
        return defaultProfileId;
    }

    public String resolveProfileId(String profileId) {
        if (profileId == null || profileId.isBlank()) {
            return defaultProfileId;
        }
        String normalized = profileId.toLowerCase(Locale.ROOT);
        if (profiles.containsKey(normalized)) {
            return normalized;
        }
        return defaultProfileId;
    }

    public TierProfile getProfile(String profileId) {
        return profiles.get(resolveProfileId(profileId));
    }

    public Map<String, TierProfile> getProfiles() {
        return Collections.unmodifiableMap(profiles);
    }

    public List<Material> getBuyableMaterials() {
        return List.copyOf(materialBuyPrices.keySet());
    }

    public long getBuyPrice(Material material) {
        return material == null ? -1L : materialBuyPrices.getOrDefault(material, -1L);
    }

    public int getMaterialTier(Material material) {
        if (material == null) {
            return 1;
        }
        return materialTiers.getOrDefault(material, inferMaterialTier(material));
    }

    public long getSellValue(Material material) {
        return material == null ? -1L : materialSellPrices.getOrDefault(material, -1L);
    }

    public List<PotionProduct> getPotionProducts() {
        return Collections.unmodifiableList(potionProducts);
    }

    private int inferPotionTier(String potionTypeName) {
        if (potionTypeName == null || potionTypeName.isBlank()) {
            return 1;
        }
        String upper = potionTypeName.toUpperCase(Locale.ROOT);
        if (upper.contains("STRONG") || upper.contains("LONG")) {
            return 4;
        }
        return switch (upper) {
            case "HEALING", "SWIFTNESS", "NIGHT_VISION" -> 2;
            case "REGENERATION", "FIRE_RESISTANCE", "STRENGTH" -> 3;
            case "INVISIBILITY", "SLOW_FALLING" -> 4;
            default -> 2;
        };
    }

    private int inferMaterialTier(Material material) {
        String name = material.name();
        if (name.contains("GHAST_TEAR") || name.contains("BLAZE_POWDER")) {
            return 6;
        }
        if (name.contains("MAGMA_CREAM") || name.contains("GLOWSTONE")) {
            return 5;
        }
        if (name.contains("FERMENTED") || name.contains("REDSTONE")) {
            return 4;
        }
        if (name.contains("NETHER_WART") || name.contains("SPIDER_EYE")) {
            return 3;
        }
        return 2;
    }

    private Material parseMaterial(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        try {
            return Material.valueOf(input.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Invalid material in herbalist-shop.yml: " + input);
            return null;
        }
    }

    private PotionType parsePotionType(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        try {
            return PotionType.valueOf(input.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Invalid PotionType in herbalist-shop.yml: " + input);
            return null;
        }
    }

    private PotionEffectType parsePotionEffectType(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        return PotionEffectType.getByName(input.trim().toUpperCase(Locale.ROOT));
    }

    private static String color(String input) {
        return input == null ? "" : input.replace('&', '\u00A7');
    }
}
