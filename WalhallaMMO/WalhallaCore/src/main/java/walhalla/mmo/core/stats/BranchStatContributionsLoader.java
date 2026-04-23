package walhalla.mmo.core.stats;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.stats.sources.BranchLevelStatSource;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import java.util.logging.Level;

/**
 * Parses {@code branch_stat_contributions.yml} (packaged resource, optional override in
 * the plugin data folder) and registers one {@link BranchLevelStatSource} per
 * (branch, stat) entry into the given {@link AccumulativeStatManager}.
 *
 * <p>Returns the number of registered sources. Missing/invalid entries are logged at
 * {@link Level#WARNING} but do not abort the load.</p>
 */
public final class BranchStatContributionsLoader {

    private BranchStatContributionsLoader() {}

    public static int loadAndRegister(Plugin plugin, AccumulativeStatManager manager) {
        YamlConfiguration yaml = readYaml(plugin);
        if (yaml == null) return 0;

        Map<Branch, Map<Stat, Double>> table = new EnumMap<>(Branch.class);
        for (String branchKey : yaml.getKeys(false)) {
            Branch branch = parseBranch(branchKey);
            if (branch == null) {
                plugin.getLogger().warning("[stats] Unknown branch in branch_stat_contributions.yml: " + branchKey);
                continue;
            }
            ConfigurationSection section = yaml.getConfigurationSection(branchKey);
            if (section == null) continue;

            Map<Stat, Double> perStat = new EnumMap<>(Stat.class);
            for (String statKey : section.getKeys(false)) {
                Stat stat = Stat.byName(statKey);
                if (stat == null) {
                    plugin.getLogger().warning(
                        "[stats] Unknown stat '" + statKey + "' under branch " + branch + " — skipping.");
                    continue;
                }
                double value = section.getDouble(statKey, 0.0D);
                if (value == 0.0D) continue;
                perStat.put(stat, value);
            }
            if (!perStat.isEmpty()) table.put(branch, perStat);
        }

        int registered = 0;
        for (Map.Entry<Branch, Map<Stat, Double>> e : table.entrySet()) {
            for (Map.Entry<Stat, Double> s : e.getValue().entrySet()) {
                manager.register(s.getKey(), new BranchLevelStatSource(e.getKey(), s.getKey(), s.getValue()));
                registered++;
            }
        }
        plugin.getLogger().info("[stats] Registered " + registered
            + " branch-level stat sources from branch_stat_contributions.yml.");
        return registered;
    }

    private static YamlConfiguration readYaml(Plugin plugin) {
        // 1) data folder override (if present, takes precedence).
        File override = new File(plugin.getDataFolder(), "branch_stat_contributions.yml");
        if (override.isFile()) {
            try {
                return YamlConfiguration.loadConfiguration(override);
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING,
                    "[stats] Failed to read data-folder branch_stat_contributions.yml — falling back to bundled resource.", t);
            }
        }

        // 2) packaged resource.
        try (InputStream in = plugin.getResource("branch_stat_contributions.yml")) {
            if (in == null) {
                plugin.getLogger().warning("[stats] branch_stat_contributions.yml is missing from the plugin JAR.");
                return null;
            }
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return YamlConfiguration.loadConfiguration(reader);
            }
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "[stats] I/O error reading branch_stat_contributions.yml.", ex);
            return null;
        }
    }

    private static Branch parseBranch(String key) {
        if (key == null) return null;
        try {
            return Branch.valueOf(key.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
