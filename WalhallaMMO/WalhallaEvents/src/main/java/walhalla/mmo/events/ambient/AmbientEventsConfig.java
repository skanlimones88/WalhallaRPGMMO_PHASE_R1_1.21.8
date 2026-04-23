package walhalla.mmo.events.ambient;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.logging.Level;

/**
 * Loads and exposes the ambient_events.yml toggles.
 * Never mutated after construction — safe to read from any thread.
 */
public final class AmbientEventsConfig {

    private final boolean auroraEnabled;

    private final boolean meteorEnabled;
    private final int meteorIntervalMinutes;
    private final int meteorMinPlayers;

    private final boolean traderEnabled;
    private final int traderIntervalMinutes;
    private final int traderLifespanMinutes;

    public AmbientEventsConfig(Plugin plugin) {
        File file = new File(plugin.getDataFolder(), "ambient_events.yml");
        if (!file.exists()) {
            try {
                plugin.getDataFolder().mkdirs();
                InputStream in = plugin.getResource("ambient_events.yml");
                if (in != null) {
                    try (OutputStream out = Files.newOutputStream(file.toPath())) {
                        in.transferTo(out);
                    }
                    in.close();
                }
            } catch (IOException e) {
                plugin.getLogger().log(Level.WARNING, "Failed to write ambient_events.yml default: " + e.getMessage());
            }
        }

        FileConfiguration cfg;
        if (file.exists()) {
            cfg = YamlConfiguration.loadConfiguration(file);
        } else {
            // Fallback: load packaged defaults from the jar
            InputStream in = plugin.getResource("ambient_events.yml");
            cfg = in != null
                ? YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8))
                : new YamlConfiguration();
        }

        this.auroraEnabled = cfg.getBoolean("aurora.enabled", true);

        this.meteorEnabled         = cfg.getBoolean("meteor-shower.enabled", true);
        this.meteorIntervalMinutes = Math.max(1, cfg.getInt("meteor-shower.interval-minutes", 180));
        this.meteorMinPlayers      = Math.max(1, cfg.getInt("meteor-shower.min-players", 2));

        this.traderEnabled         = cfg.getBoolean("wandering-trader.enabled", true);
        this.traderIntervalMinutes = Math.max(1, cfg.getInt("wandering-trader.interval-minutes", 240));
        this.traderLifespanMinutes = Math.max(1, cfg.getInt("wandering-trader.lifespan-minutes", 10));
    }

    public boolean isAuroraEnabled()        { return auroraEnabled; }

    public boolean isMeteorEnabled()        { return meteorEnabled; }
    public int getMeteorIntervalMinutes()   { return meteorIntervalMinutes; }
    public int getMeteorMinPlayers()        { return meteorMinPlayers; }

    public boolean isTraderEnabled()        { return traderEnabled; }
    public int getTraderIntervalMinutes()   { return traderIntervalMinutes; }
    public int getTraderLifespanMinutes()   { return traderLifespanMinutes; }
}
