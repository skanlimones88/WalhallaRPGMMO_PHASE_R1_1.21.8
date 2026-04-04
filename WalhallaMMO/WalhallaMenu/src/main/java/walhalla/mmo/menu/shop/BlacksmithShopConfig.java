package walhalla.mmo.menu.shop;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.logging.Level;

public final class BlacksmithShopConfig {

    private final JavaPlugin plugin;
    private final File file;
    private YamlConfiguration yaml;

    private boolean requireWarriorBranch;
    private Set<String> allowedWeaponKeys;
    private Map<String, TierProfile> profiles;
    private String defaultProfileId;
    private Map<String, Long> buyPrices;
    private Map<Material, Long> materialValues;
    private double customWeaponSellMultiplier;

    private boolean repairsEnabled;
    private long repairMinimumCost;
    private Map<String, Long> repairCustomTierBases;
    private Map<String, Long> repairVanillaQualityBases;
    private Map<String, Double> repairCategoryMultipliers;

    public BlacksmithShopConfig(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "blacksmith-shop.yml");
    }

    public void ensureExists() {
        if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
            plugin.getLogger().warning("No se pudo crear la carpeta de datos de WalhallaMenu.");
        }
        if (!file.exists()) {
            plugin.saveResource("blacksmith-shop.yml", false);
        }
    }

    public void load() {
        ensureExists();
        yaml = YamlConfiguration.loadConfiguration(file);

        requireWarriorBranch = yaml.getBoolean("shop.require-warrior-branch", true);
        allowedWeaponKeys = new LinkedHashSet<>();
        for (String key : yaml.getStringList("shop.allowed-weapon-keys")) {
            if (key != null && !key.isBlank()) {
                allowedWeaponKeys.add(key.trim().toUpperCase(Locale.ROOT));
            }
        }
        if (allowedWeaponKeys.isEmpty()) {
            allowedWeaponKeys = new LinkedHashSet<>(List.of("SWORD", "AXE", "HAMMER"));
        }
        loadProfiles();

        buyPrices = new LinkedHashMap<>();
        ConfigurationSection buy = yaml.getConfigurationSection("buy-prices");
        if (buy != null) {
            for (String key : buy.getKeys(false)) {
                buyPrices.put(key.toLowerCase(Locale.ROOT), Math.max(0L, buy.getLong(key)));
            }
        }

        materialValues = new EnumMap<>(Material.class);
        ConfigurationSection sell = yaml.getConfigurationSection("sell.material-values");
        if (sell != null) {
            for (String key : sell.getKeys(false)) {
                try {
                    Material mat = Material.valueOf(key.toUpperCase(Locale.ROOT));
                    materialValues.put(mat, Math.max(0L, sell.getLong(key)));
                } catch (IllegalArgumentException ex) {
                    plugin.getLogger().log(Level.WARNING,
                        "Material inválido en blacksmith-shop.yml: " + key, ex);
                }
            }
        }

        customWeaponSellMultiplier = yaml.getDouble("sell.custom-weapon-multiplier", 0.45d);
        if (customWeaponSellMultiplier < 0d) customWeaponSellMultiplier = 0d;

        repairsEnabled = yaml.getBoolean("repair.enabled", true);
        repairMinimumCost = Math.max(0L, yaml.getLong("repair.minimum-cost", 1L));

        repairCustomTierBases = new LinkedHashMap<>();
        ConfigurationSection customBases = yaml.getConfigurationSection("repair.custom-tier-bases");
        if (customBases != null) {
            for (String key : customBases.getKeys(false)) {
                repairCustomTierBases.put(key.toUpperCase(Locale.ROOT), Math.max(0L, customBases.getLong(key)));
            }
        }
        if (repairCustomTierBases.isEmpty()) {
            repairCustomTierBases.put("COMMON", 18L);
            repairCustomTierBases.put("UNCOMMON", 38L);
            repairCustomTierBases.put("RARE", 78L);
            repairCustomTierBases.put("EPIC", 150L);
            repairCustomTierBases.put("LEGENDARY", 280L);
        }

        repairVanillaQualityBases = new LinkedHashMap<>();
        ConfigurationSection vanillaBases = yaml.getConfigurationSection("repair.vanilla-quality-bases");
        if (vanillaBases != null) {
            for (String key : vanillaBases.getKeys(false)) {
                repairVanillaQualityBases.put(key.toUpperCase(Locale.ROOT), Math.max(0L, vanillaBases.getLong(key)));
            }
        }
        if (repairVanillaQualityBases.isEmpty()) {
            repairVanillaQualityBases.put("WOODEN", 4L);
            repairVanillaQualityBases.put("LEATHER", 4L);
            repairVanillaQualityBases.put("STONE", 7L);
            repairVanillaQualityBases.put("GOLDEN", 6L);
            repairVanillaQualityBases.put("CHAINMAIL", 8L);
            repairVanillaQualityBases.put("IRON", 14L);
            repairVanillaQualityBases.put("DIAMOND", 28L);
            repairVanillaQualityBases.put("NETHERITE", 48L);
            repairVanillaQualityBases.put("BOW", 10L);
            repairVanillaQualityBases.put("CROSSBOW", 14L);
            repairVanillaQualityBases.put("SHIELD", 12L);
            repairVanillaQualityBases.put("MACE", 34L);
            repairVanillaQualityBases.put("TRIDENT", 30L);
        }

        repairCategoryMultipliers = new LinkedHashMap<>();
        ConfigurationSection multipliers = yaml.getConfigurationSection("repair.category-multipliers");
        if (multipliers != null) {
            for (String key : multipliers.getKeys(false)) {
                repairCategoryMultipliers.put(key.toUpperCase(Locale.ROOT), Math.max(0d, multipliers.getDouble(key)));
            }
        }
        if (repairCategoryMultipliers.isEmpty()) {
            repairCategoryMultipliers.put("HELMET", 0.85d);
            repairCategoryMultipliers.put("CHESTPLATE", 1.35d);
            repairCategoryMultipliers.put("LEGGINGS", 1.15d);
            repairCategoryMultipliers.put("BOOTS", 0.85d);
            repairCategoryMultipliers.put("WEAPON", 1.00d);
            repairCategoryMultipliers.put("RANGED", 1.00d);
            repairCategoryMultipliers.put("OFFHAND", 0.95d);
            repairCategoryMultipliers.put("TOOL", 1.00d);
        }
    }

    private void loadProfiles() {
        profiles = new LinkedHashMap<>();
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
        if (yaml == null) return false;
        try {
            yaml.save(file);
            return true;
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "No se pudo guardar blacksmith-shop.yml", ex);
            return false;
        }
    }

    public boolean requireWarriorBranch() {
        return requireWarriorBranch;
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

    public boolean isAllowedWeaponKey(String weaponKey) {
        return weaponKey != null && allowedWeaponKeys.contains(weaponKey.toUpperCase(Locale.ROOT));
    }

    public Set<String> getAllowedWeaponKeys() {
        return Collections.unmodifiableSet(allowedWeaponKeys);
    }

    public long getBuyPrice(String weaponId) {
        if (weaponId == null) return -1L;
        return buyPrices.getOrDefault(weaponId.toLowerCase(Locale.ROOT), -1L);
    }

    public double getCustomWeaponSellMultiplier() {
        return customWeaponSellMultiplier;
    }

    public long getMaterialSellValue(Material material) {
        if (material == null) return -1L;
        return materialValues.getOrDefault(material, -1L);
    }

    public Map<Material, Long> getMaterialValues() {
        return Collections.unmodifiableMap(materialValues);
    }

    public boolean repairsEnabled() {
        return repairsEnabled;
    }

    public long getRepairMinimumCost() {
        return repairMinimumCost;
    }

    public long getRepairCustomTierBase(String tierName) {
        if (tierName == null) return -1L;
        return repairCustomTierBases.getOrDefault(tierName.toUpperCase(Locale.ROOT), -1L);
    }

    public long getRepairVanillaQualityBase(String qualityKey) {
        if (qualityKey == null) return -1L;
        return repairVanillaQualityBases.getOrDefault(qualityKey.toUpperCase(Locale.ROOT), -1L);
    }

    public double getRepairCategoryMultiplier(String category) {
        if (category == null) return 1.0d;
        return repairCategoryMultipliers.getOrDefault(category.toUpperCase(Locale.ROOT), 1.0d);
    }

    public Map<String, Long> getRepairCustomTierBases() {
        return Collections.unmodifiableMap(repairCustomTierBases);
    }

    public Map<String, Long> getRepairVanillaQualityBases() {
        return Collections.unmodifiableMap(repairVanillaQualityBases);
    }

    public Map<String, Double> getRepairCategoryMultipliers() {
        return Collections.unmodifiableMap(repairCategoryMultipliers);
    }
}
