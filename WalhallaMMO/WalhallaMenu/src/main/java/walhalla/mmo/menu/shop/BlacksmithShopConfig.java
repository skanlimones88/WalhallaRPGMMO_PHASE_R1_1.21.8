package walhalla.mmo.menu.shop;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.weapons.model.WeaponQuality;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

public final class BlacksmithShopConfig {

    public record MarketProfile(String id,
                                String displayName,
                                Set<String> allowedWeaponKeys,
                                Set<Branch> requiredBranches) {}

    private final JavaPlugin plugin;
    private final File file;
    private YamlConfiguration yaml;

    private String defaultMarketProfile;
    private String defaultVendorProfile;

    private Map<String, MarketProfile> marketProfiles;
    private Map<String, Long> buyPrices;
    private Map<Material, Long> materialValues;
    private double customWeaponSellMultiplier;
    private Map<String, Set<WeaponQuality>> vendorTierProfiles;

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

        defaultMarketProfile = normalizeProfileId(yaml.getString("shop.default-market-profile", "guerrero"));
        if (defaultMarketProfile == null) {
            defaultMarketProfile = "guerrero";
        }
        defaultVendorProfile = normalizeProfileId(yaml.getString("shop.default-vendor-profile", "default"));
        if (defaultVendorProfile == null) {
            defaultVendorProfile = "default";
        }

        loadMarketProfiles();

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

        loadVendorTierProfiles();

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

    public String getDefaultMarketProfile() {
        return defaultMarketProfile;
    }

    public String resolveMarketProfile(String requestedProfile) {
        String normalized = normalizeProfileId(requestedProfile);
        if (normalized != null && marketProfiles.containsKey(normalized)) {
            return normalized;
        }
        if (marketProfiles.containsKey(defaultMarketProfile)) {
            return defaultMarketProfile;
        }
        return marketProfiles.isEmpty()
            ? "guerrero"
            : marketProfiles.keySet().iterator().next();
    }

    public boolean hasMarketProfile(String profileId) {
        String normalized = normalizeProfileId(profileId);
        return normalized != null && marketProfiles.containsKey(normalized);
    }

    public Set<String> getMarketProfileIds() {
        return Collections.unmodifiableSet(marketProfiles.keySet());
    }

    public String getMarketDisplayName(String marketProfile) {
        String resolved = resolveMarketProfile(marketProfile);
        MarketProfile profile = marketProfiles.get(resolved);
        return profile != null ? profile.displayName() : resolved;
    }

    public Set<String> getAllowedWeaponKeysForMarket(String marketProfile) {
        String resolved = resolveMarketProfile(marketProfile);
        MarketProfile profile = marketProfiles.get(resolved);
        if (profile == null) return Set.of();
        return profile.allowedWeaponKeys();
    }

    public boolean hasAnyBuyCatalog(String marketProfile) {
        return !getAllowedWeaponKeysForMarket(marketProfile).isEmpty();
    }

    public boolean isWeaponKeyAllowedForMarket(String marketProfile, String weaponKey) {
        if (weaponKey == null) return false;
        return getAllowedWeaponKeysForMarket(marketProfile).contains(weaponKey.toUpperCase(Locale.ROOT));
    }

    public Set<Branch> getRequiredBranchesForMarket(String marketProfile) {
        String resolved = resolveMarketProfile(marketProfile);
        MarketProfile profile = marketProfiles.get(resolved);
        if (profile == null) return Set.of();
        return profile.requiredBranches();
    }

    public String describeRequiredBranches(String marketProfile) {
        Set<Branch> required = getRequiredBranchesForMarket(marketProfile);
        if (required.isEmpty()) {
            return "Cualquier rama";
        }
        List<String> names = new ArrayList<>();
        for (Branch branch : Branch.values()) {
            if (required.contains(branch)) {
                names.add(branch.getDisplayName());
            }
        }
        return String.join(", ", names);
    }

    public String getDefaultVendorProfile() {
        return defaultVendorProfile;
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

    public String resolveVendorProfile(String requestedProfile) {
        String normalized = normalizeProfileId(requestedProfile);
        if (normalized != null && vendorTierProfiles.containsKey(normalized)) {
            return normalized;
        }
        if (vendorTierProfiles.containsKey(defaultVendorProfile)) {
            return defaultVendorProfile;
        }
        return vendorTierProfiles.isEmpty()
            ? "default"
            : vendorTierProfiles.keySet().iterator().next();
    }

    public boolean hasVendorProfile(String profileId) {
        String normalized = normalizeProfileId(profileId);
        return normalized != null && vendorTierProfiles.containsKey(normalized);
    }

    public Set<String> getVendorProfileIds() {
        return Collections.unmodifiableSet(vendorTierProfiles.keySet());
    }

    public boolean isTierAllowedForVendor(String profileId, WeaponQuality tier) {
        if (tier == null) return false;
        String resolved = resolveVendorProfile(profileId);
        Set<WeaponQuality> allowed = vendorTierProfiles.get(resolved);
        return allowed != null && allowed.contains(tier);
    }

    public String describeVendorTiers(String profileId) {
        String resolved = resolveVendorProfile(profileId);
        Set<WeaponQuality> tiers = vendorTierProfiles.getOrDefault(resolved, Set.of());
        if (tiers.isEmpty()) return "none";
        List<String> names = new ArrayList<>();
        for (WeaponQuality tier : WeaponQuality.values()) {
            if (tiers.contains(tier)) {
                names.add(tier.displayName);
            }
        }
        return String.join(", ", names);
    }

    // Legacy helpers for old call sites
    public boolean isAllowedWeaponKey(String weaponKey) {
        return isWeaponKeyAllowedForMarket(defaultMarketProfile, weaponKey);
    }

    public Set<String> getAllowedWeaponKeys() {
        return getAllowedWeaponKeysForMarket(defaultMarketProfile);
    }

    private void loadMarketProfiles() {
        marketProfiles = new LinkedHashMap<>();

        ConfigurationSection legacyShop = yaml.getConfigurationSection("shop");
        Set<String> legacyAllowed = parseWeaponKeySet(
            legacyShop != null ? legacyShop.getStringList("allowed-weapon-keys") : List.of()
        );
        boolean requireWarriorBranch = yaml.getBoolean("shop.require-warrior-branch", true);

        ConfigurationSection profiles = yaml.getConfigurationSection("shop.market-profiles");
        if (profiles != null) {
            for (String rawId : profiles.getKeys(false)) {
                String id = normalizeProfileId(rawId);
                if (id == null) continue;

                String path = "shop.market-profiles." + rawId;
                String display = yaml.getString(path + ".display-name", rawId);
                Set<String> allowedKeys = parseWeaponKeySet(yaml.getStringList(path + ".allowed-weapon-keys"));
                Set<Branch> required = parseBranchSet(yaml.getStringList(path + ".required-branches"));
                marketProfiles.put(id, new MarketProfile(
                    id,
                    display,
                    Collections.unmodifiableSet(allowedKeys),
                    Collections.unmodifiableSet(required)
                ));
            }
        }

        if (marketProfiles.isEmpty()) {
            createDefaultMarketProfiles(legacyAllowed, requireWarriorBranch);
        }

        if (!marketProfiles.containsKey(defaultMarketProfile)) {
            defaultMarketProfile = marketProfiles.keySet().iterator().next();
        }
    }

    private void createDefaultMarketProfiles(Set<String> legacyAllowed, boolean requireWarriorBranch) {
        Set<String> warriorKeys = new LinkedHashSet<>(legacyAllowed);
        if (warriorKeys.isEmpty()) {
            warriorKeys = new LinkedHashSet<>(List.of("SWORD", "AXE", "HAMMER"));
        }
        Set<Branch> warriorReq = requireWarriorBranch
            ? EnumSet.of(Branch.GUERRERO)
            : EnumSet.noneOf(Branch.class);

        addMarketProfile("guerrero", "Forja del Guerrero", warriorKeys, warriorReq);
        addMarketProfile("tanque", "Arsenal del Tanque",
            Set.of("HAMMER", "AXE", "SWORD"), EnumSet.of(Branch.TANQUE));
        addMarketProfile("cazador", "Armería del Cazador",
            Set.of("BOW"), EnumSet.of(Branch.CAZADOR));
        addMarketProfile("mago", "Santuario Arcano",
            Set.of("STAFF"), EnumSet.of(Branch.MAGO));

        // Mercados de oficio (venta/recompra por rol, sin catálogo de armas custom por defecto)
        addMarketProfile("lenyador", "Puesto del Leñador",
            Set.of(), EnumSet.of(Branch.LENYADOR));
        addMarketProfile("minero", "Puesto del Minero",
            Set.of(), EnumSet.of(Branch.MINERO));
        addMarketProfile("herrero_oficio", "Puesto del Herrero",
            Set.of(), EnumSet.of(Branch.HERRERO));
        addMarketProfile("pescador", "Puesto del Pescador",
            Set.of(), EnumSet.of(Branch.PESCADOR));
        addMarketProfile("don_hierbas", "Puesto de Hierbas",
            Set.of(), EnumSet.of(Branch.DON_HIERBAS));
    }

    private void addMarketProfile(String id, String display, Set<String> keys, Set<Branch> branches) {
        marketProfiles.put(id, new MarketProfile(
            id,
            display,
            Collections.unmodifiableSet(new LinkedHashSet<>(keys)),
            Collections.unmodifiableSet(EnumSet.copyOf(branches))
        ));
    }

    private void loadVendorTierProfiles() {
        vendorTierProfiles = new LinkedHashMap<>();

        ConfigurationSection profiles = yaml.getConfigurationSection("shop.vendor-profiles");
        if (profiles != null) {
            for (String rawId : profiles.getKeys(false)) {
                String profileId = normalizeProfileId(rawId);
                if (profileId == null) continue;
                List<String> tierNames = profiles.getStringList(rawId + ".allowed-tiers");
                Set<WeaponQuality> allowed = parseTierSet(tierNames);
                if (allowed.isEmpty()) {
                    allowed = EnumSet.allOf(WeaponQuality.class);
                }
                vendorTierProfiles.put(profileId, allowed);
            }
        }

        if (vendorTierProfiles.isEmpty()) {
            vendorTierProfiles.put("default", EnumSet.allOf(WeaponQuality.class));
        }

        if (!vendorTierProfiles.containsKey(defaultVendorProfile)) {
            defaultVendorProfile = "default";
            vendorTierProfiles.putIfAbsent(defaultVendorProfile, EnumSet.allOf(WeaponQuality.class));
        }
    }

    private Set<String> parseWeaponKeySet(List<String> values) {
        Set<String> out = new LinkedHashSet<>();
        if (values == null) return out;
        for (String raw : values) {
            if (raw == null || raw.isBlank()) continue;
            out.add(raw.trim().toUpperCase(Locale.ROOT));
        }
        return out;
    }

    private Set<Branch> parseBranchSet(List<String> values) {
        Set<Branch> out = EnumSet.noneOf(Branch.class);
        if (values == null) return out;
        for (String raw : values) {
            if (raw == null || raw.isBlank()) continue;
            try {
                out.add(Branch.valueOf(raw.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("Rama inválida en market profile: " + raw);
            }
        }
        return out;
    }

    private Set<WeaponQuality> parseTierSet(List<String> tierNames) {
        Set<WeaponQuality> out = EnumSet.noneOf(WeaponQuality.class);
        if (tierNames == null) return out;
        for (String raw : tierNames) {
            if (raw == null || raw.isBlank()) continue;
            try {
                out.add(WeaponQuality.valueOf(raw.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return out;
    }

    private String normalizeProfileId(String raw) {
        if (raw == null) return null;
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return normalized.isBlank() ? null : normalized;
    }
}
