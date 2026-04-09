package walhalla.mmo.menu.shop;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

public final class MageShopConfig {

    public record EnchantOffer(
        String id,
        Material icon,
        String displayName,
        long price,
        int tier,
        Set<String> allowedCategories,
        Map<Enchantment, Integer> enchantments,
        List<String> description
    ) {
        public boolean allows(String category) {
            return category != null && (allowedCategories.contains("ANY") || allowedCategories.contains(category.toUpperCase(Locale.ROOT)));
        }

        public boolean allowsTier(int targetTier) {
            return targetTier >= tier;
        }
    }

    private final JavaPlugin plugin;
    private final File file;
    private YamlConfiguration yaml;

    private boolean requireMageBranch;
    private Set<String> allowedWeaponKeys;
    private Map<String, TierProfile> profiles;
    private String defaultProfileId;
    private Map<String, Long> buyPrices;
    private Map<String, Long> spellPrices;
    private List<EnchantOffer> enchantOffers;

    public MageShopConfig(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "mage-shop.yml");
    }

    public void ensureExists() {
        if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
            plugin.getLogger().warning("No se pudo crear la carpeta de datos de WalhallaMenu.");
        }
        if (!file.exists()) {
            plugin.saveResource("mage-shop.yml", false);
        }
    }

    public void load() {
        ensureExists();
        yaml = YamlConfiguration.loadConfiguration(file);

        requireMageBranch = yaml.getBoolean("shop.require-mage-branch", true);
        allowedWeaponKeys = new LinkedHashSet<>();
        for (String key : yaml.getStringList("shop.allowed-weapon-keys")) {
            if (key != null && !key.isBlank()) {
                allowedWeaponKeys.add(key.trim().toUpperCase(Locale.ROOT));
            }
        }
        if (allowedWeaponKeys.isEmpty()) {
            allowedWeaponKeys = new LinkedHashSet<>(List.of("STAFF"));
        }
        loadProfiles();

        buyPrices = new LinkedHashMap<>();
        ConfigurationSection buy = yaml.getConfigurationSection("buy-prices");
        if (buy != null) {
            for (String key : buy.getKeys(false)) {
                buyPrices.put(key.toLowerCase(Locale.ROOT), Math.max(0L, buy.getLong(key)));
            }
        }

        spellPrices = new LinkedHashMap<>();
        ConfigurationSection spells = yaml.getConfigurationSection("spell-prices");
        if (spells != null) {
            for (String key : spells.getKeys(false)) {
                spellPrices.put(key.toLowerCase(Locale.ROOT), Math.max(0L, spells.getLong(key)));
            }
        }

        enchantOffers = new ArrayList<>();
        ConfigurationSection offers = yaml.getConfigurationSection("enchant.offers");
        if (offers != null) {
            for (String id : offers.getKeys(false)) {
                ConfigurationSection section = offers.getConfigurationSection(id);
                if (section == null) continue;
                Material icon = parseMaterial(section.getString("icon"), Material.ENCHANTED_BOOK);
                String displayName = color(section.getString("name", "&dOferta Arcana"));
                long price = Math.max(0L, section.getLong("price", 0L));
                int tier = Math.max(1, section.getInt("tier", 1));
                Set<String> allowed = new LinkedHashSet<>();
                for (String entry : section.getStringList("allowed-categories")) {
                    if (entry != null && !entry.isBlank()) {
                        allowed.add(entry.trim().toUpperCase(Locale.ROOT));
                    }
                }
                if (allowed.isEmpty()) {
                    allowed.add("ANY");
                }
                Map<Enchantment, Integer> enchantments = new LinkedHashMap<>();
                ConfigurationSection enchants = section.getConfigurationSection("enchantments");
                if (enchants != null) {
                    for (String enchantKey : enchants.getKeys(false)) {
                        Enchantment enchantment = parseEnchantment(enchantKey);
                        if (enchantment == null) {
                            plugin.getLogger().warning("Encantamiento inválido en mage-shop.yml: " + enchantKey);
                            continue;
                        }
                        enchantments.put(enchantment, Math.max(1, enchants.getInt(enchantKey, 1)));
                    }
                }
                List<String> description = new ArrayList<>();
                for (String line : section.getStringList("description")) {
                    description.add(color(line));
                }
                if (description.isEmpty()) {
                    description.add("§7Canalización arcana sobre tu equipo.");
                }
                if (!enchantments.isEmpty()) {
                    enchantOffers.add(new EnchantOffer(id, icon, displayName, price, tier, allowed, enchantments, description));
                }
            }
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
            plugin.getLogger().log(Level.SEVERE, "No se pudo guardar mage-shop.yml", ex);
            return false;
        }
    }

    public boolean requireMageBranch() {
        return requireMageBranch;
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

    public long getBuyPrice(String weaponId) {
        if (weaponId == null) return -1L;
        return buyPrices.getOrDefault(weaponId.toLowerCase(Locale.ROOT), -1L);
    }

    public long getSpellPrice(String spellId) {
        if (spellId == null) return -1L;
        return spellPrices.getOrDefault(spellId.toLowerCase(Locale.ROOT), -1L);
    }

    public List<EnchantOffer> getEnchantOffers() {
        return Collections.unmodifiableList(enchantOffers);
    }

    private Material parseMaterial(String input, Material fallback) {
        if (input == null || input.isBlank()) {
            return fallback;
        }
        try {
            return Material.valueOf(input.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Material inválido en mage-shop.yml: " + input);
            return fallback;
        }
    }

    private Enchantment parseEnchantment(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        return Enchantment.getByName(input.trim().toUpperCase(Locale.ROOT));
    }

    private static String color(String input) {
        return input == null ? "" : input.replace('&', '§');
    }
}
