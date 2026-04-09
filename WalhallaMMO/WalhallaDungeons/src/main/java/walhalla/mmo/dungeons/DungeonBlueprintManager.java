package walhalla.mmo.dungeons;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.dungeons.model.DungeonBlueprint;

import java.io.File;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Loads and validates dungeon blueprint metadata from blueprints.yml.
 */
public class DungeonBlueprintManager {

    private static final String BLUEPRINTS_FILE = "blueprints.yml";
    private static final String BLUEPRINTS_RESOURCE_ROOT = "blueprints/";

    private final JavaPlugin plugin;
    private final Map<String, DungeonBlueprint> blueprints = new LinkedHashMap<>();

    public DungeonBlueprintManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        ensureBlueprintsConfigExists();
        YamlConfiguration config = YamlConfiguration.loadConfiguration(getBlueprintsFile());
        blueprints.clear();

        ConfigurationSection section = config.getConfigurationSection("blueprints");
        if (section == null) {
            plugin.getLogger().warning("No 'blueprints' section found in " + BLUEPRINTS_FILE);
            return;
        }

        for (String rawId : section.getKeys(false)) {
            ConfigurationSection row = section.getConfigurationSection(rawId);
            if (row == null) {
                continue;
            }
            String id = normalizeId(rawId);
            String schematicPath = row.getString("schematic", "");
            DungeonBlueprint blueprint = new DungeonBlueprint(
                id,
                row.getString("display-name", rawId),
                row.getString("category", "generic"),
                row.getString("biome", "generic"),
                row.getInt("tier", 1),
                row.getInt("min-players", 1),
                row.getInt("max-players", row.getInt("min-players", 1)),
                row.getInt("sections", 1),
                row.getDouble("boss-arena-radius", 12.0),
                schematicPath,
                row.getStringList("tags")
            );

            if (!schematicPath.isBlank()) {
                ensureBundledSchematicCopied(schematicPath);
                File resolved = resolveBlueprintSchematicFile(schematicPath);
                if (!resolved.exists()) {
                    plugin.getLogger().warning("Blueprint '" + id + "' schematic missing: " + resolved.getAbsolutePath());
                }
            }
            blueprints.put(id, blueprint);
        }

        plugin.getLogger().info("Loaded " + blueprints.size() + " dungeon blueprints.");
    }

    public void reload() {
        load();
    }

    public DungeonBlueprint get(String id) {
        if (id == null) {
            return null;
        }
        return blueprints.get(normalizeId(id));
    }

    public boolean hasBlueprint(String id) {
        return get(id) != null;
    }

    public Collection<DungeonBlueprint> getAll() {
        return Collections.unmodifiableCollection(blueprints.values());
    }

    public File resolveBlueprintSchematicFile(String relativePath) {
        return new File(new File(plugin.getDataFolder(), "blueprints"), relativePath);
    }

    private File getBlueprintsFile() {
        return new File(plugin.getDataFolder(), BLUEPRINTS_FILE);
    }

    private void ensureBlueprintsConfigExists() {
        File file = getBlueprintsFile();
        if (file.exists()) {
            return;
        }
        file.getParentFile().mkdirs();
        plugin.saveResource(BLUEPRINTS_FILE, false);
    }

    private void ensureBundledSchematicCopied(String relativePath) {
        File target = resolveBlueprintSchematicFile(relativePath);
        if (target.exists()) {
            return;
        }
        target.getParentFile().mkdirs();
        String resourcePath = BLUEPRINTS_RESOURCE_ROOT + relativePath.replace('\\', '/');
        try {
            plugin.saveResource(resourcePath, false);
        } catch (IllegalArgumentException notBundled) {
            plugin.getLogger().warning("Bundled blueprint resource not found: " + resourcePath);
        }
    }

    private String normalizeId(String value) {
        return value.trim().toLowerCase(Locale.ROOT);
    }
}
