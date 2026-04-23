package walhalla.mmo.weapons;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;

/**
 * Single source of truth for CustomModelData per weapon id.
 *
 * <p>Loaded from the bundled {@code weapon_cmd.yml}. Values must mirror the
 * overrides in the Walhalla resource pack ({@code assets/minecraft/models/item/&lt;base&gt;.json}).
 *
 * <p>Usage: {@code cmdMap.get("iron_longsword").ifPresent(meta::setCustomModelData)}.
 */
public final class WeaponCmdMap {

    private static final String RESOURCE = "weapon_cmd.yml";

    private final Map<String, Integer> byId;

    public WeaponCmdMap(Plugin plugin) {
        this.byId = Collections.unmodifiableMap(load(plugin));
    }

    private Map<String, Integer> load(Plugin plugin) {
        Map<String, Integer> out = new LinkedHashMap<>();
        try (InputStream in = plugin.getResource(RESOURCE)) {
            if (in == null) {
                plugin.getLogger().warning("[WeaponCmdMap] " + RESOURCE + " not found on classpath — custom model data disabled.");
                return out;
            }
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                YamlConfiguration cfg = YamlConfiguration.loadConfiguration(reader);
                var section = cfg.getConfigurationSection("weapons");
                if (section == null) {
                    plugin.getLogger().warning("[WeaponCmdMap] No 'weapons' section in " + RESOURCE);
                    return out;
                }
                for (String key : section.getKeys(false)) {
                    int cmd = section.getInt(key, -1);
                    if (cmd <= 0) {
                        plugin.getLogger().warning("[WeaponCmdMap] Invalid CMD for '" + key + "' — skipping.");
                        continue;
                    }
                    out.put(key.toLowerCase(), cmd);
                }
            }
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "[WeaponCmdMap] Failed to read " + RESOURCE, ex);
        }
        plugin.getLogger().info("[WeaponCmdMap] Loaded " + out.size() + " CMD mappings.");
        return out;
    }

    public Optional<Integer> get(String weaponId) {
        if (weaponId == null) return Optional.empty();
        return Optional.ofNullable(byId.get(weaponId.toLowerCase()));
    }

    public int size() {
        return byId.size();
    }
}
