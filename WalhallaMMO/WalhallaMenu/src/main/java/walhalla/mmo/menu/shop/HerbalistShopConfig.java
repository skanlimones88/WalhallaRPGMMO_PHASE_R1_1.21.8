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
        PotionType basePotionType,
        PotionEffectType customEffectType,
        int customEffectDurationSeconds,
        int customEffectAmplifier,
        List<String> description
    ) {}

    private final JavaPlugin plugin;
    private final File file;
    private YamlConfiguration yaml;

    private boolean requireHerbalistBranch;
    private final Map<Material, Long> materialBuyPrices = new LinkedHashMap<>();
    private final Map<Material, Long> materialSellPrices = new LinkedHashMap<>();
    private final List<PotionProduct> potionProducts = new ArrayList<>();

    public HerbalistShopConfig(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "herbalist-shop.yml");
    }

    public void ensureExists() {
        if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
            plugin.getLogger().warning("No se pudo crear la carpeta de datos de WalhallaMenu.");
        }
        if (!file.exists()) {
            plugin.saveResource("herbalist-shop.yml", false);
        }
    }

    public void load() {
        ensureExists();
        yaml = YamlConfiguration.loadConfiguration(file);

        requireHerbalistBranch = yaml.getBoolean("shop.require-herbalist-branch", true);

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
                if (section == null) continue;
                Material icon = parseMaterial(section.getString("material"));
                if (icon == null || (!icon.name().endsWith("POTION") && icon != Material.TIPPED_ARROW)) {
                    icon = Material.POTION;
                }
                String displayName = color(section.getString("name", "&aPoción"));
                long price = Math.max(0L, section.getLong("price", 0L));
                PotionType basePotionType = parsePotionType(section.getString("base-potion-type"));
                PotionEffectType customEffectType = parsePotionEffectType(section.getString("custom-effect.type"));
                int duration = Math.max(1, section.getInt("custom-effect.duration-seconds", 45));
                int amplifier = Math.max(0, section.getInt("custom-effect.amplifier", 0));
                List<String> description = new ArrayList<>();
                for (String line : section.getStringList("description")) {
                    description.add(color(line));
                }
                potionProducts.add(new PotionProduct(id, icon, displayName, price, basePotionType,
                    customEffectType, duration, amplifier, description));
            }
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
            plugin.getLogger().log(Level.SEVERE, "No se pudo guardar herbalist-shop.yml", ex);
            return false;
        }
    }

    public boolean requireHerbalistBranch() {
        return requireHerbalistBranch;
    }

    public List<Material> getBuyableMaterials() {
        return List.copyOf(materialBuyPrices.keySet());
    }

    public long getBuyPrice(Material material) {
        return material == null ? -1L : materialBuyPrices.getOrDefault(material, -1L);
    }

    public long getSellValue(Material material) {
        return material == null ? -1L : materialSellPrices.getOrDefault(material, -1L);
    }

    public List<PotionProduct> getPotionProducts() {
        return Collections.unmodifiableList(potionProducts);
    }

    private Material parseMaterial(String input) {
        if (input == null || input.isBlank()) return null;
        try {
            return Material.valueOf(input.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Material inválido en herbalist-shop.yml: " + input);
            return null;
        }
    }

    private PotionType parsePotionType(String input) {
        if (input == null || input.isBlank()) return null;
        try {
            return PotionType.valueOf(input.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("PotionType inválido en herbalist-shop.yml: " + input);
            return null;
        }
    }

    private PotionEffectType parsePotionEffectType(String input) {
        if (input == null || input.isBlank()) return null;
        return PotionEffectType.getByName(input.trim().toUpperCase(Locale.ROOT));
    }

    private static String color(String input) {
        return input == null ? "" : input.replace('&', '§');
    }
}
