package walhalla.mmo.core;

import org.bukkit.Location;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.ActionBarCoordinator;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.commands.WalhallaCommand;
import walhalla.mmo.core.commands.PrestigeCommand;
import walhalla.mmo.core.integration.BetonQuestBridgeListener;
import walhalla.mmo.core.integration.WalhallaVaultEconomy;
import walhalla.mmo.core.integration.IntegrationMetrics;
import walhalla.mmo.core.integration.IntegrationMetricsListener;
import walhalla.mmo.core.integration.TemplateCommands;
import walhalla.mmo.core.listeners.IntegrationDebugListener;
import walhalla.mmo.core.listeners.PlayerListener;
import walhalla.mmo.core.listeners.WeaponListener;
import walhalla.mmo.core.managers.BranchManager;
import walhalla.mmo.core.managers.EconomyManager;
import walhalla.mmo.core.managers.PlayerDataManager;
import walhalla.mmo.core.managers.WeaponPathManager;
import walhalla.mmo.core.managers.XPManager;
import walhalla.mmo.core.persistence.DatabaseManager;
import walhalla.mmo.core.stats.AccumulativeStatManager;
import walhalla.mmo.core.stats.BranchStatContributionsLoader;
import walhalla.mmo.core.stats.Stat;
import walhalla.mmo.core.stats.listeners.StatsInvalidationListener;
import walhalla.mmo.core.stats.sources.EquipmentStatSource;
import walhalla.mmo.core.stats.sources.PotionEffectStatSource;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public class ValhallaCorePlugin extends JavaPlugin {

    private DatabaseManager databaseManager;
    private PlayerDataManager playerDataManager;
    private XPManager xpManager;
    private BranchManager branchManager;
    private WeaponPathManager weaponPathManager;
    private EconomyManager economyManager;
    private WalhallaHud hud;
    private Object placeholderExpansion;
    private WalhallaVaultEconomy vaultEconomy;
    private IntegrationMetrics integrationMetrics;

    @Override
    public void onEnable() {
        getDataFolder().mkdirs();
        saveDefaultConfig();

        // Database
        databaseManager = new DatabaseManager(getDataFolder(), getLogger());
        try {
            String dbType = getConfig().getString("database.type", "sqlite").trim().toLowerCase();
            if (dbType.equals("mysql")) {
                String host     = getConfig().getString("database.host", "127.0.0.1");
                int    port     = getConfig().getInt("database.port", 3306);
                String dbName   = getConfig().getString("database.name", "walhalla");
                String user     = getConfig().getString("database.user", "root");
                String password = getConfig().getString("database.password", "");
                databaseManager.connectMySQL(host, port, dbName, user, password);
            } else {
                databaseManager.connect();
            }
        } catch (SQLException e) {
            getLogger().severe("Failed to connect to database: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Managers
        playerDataManager = new PlayerDataManager(this, databaseManager);
        xpManager         = new XPManager(playerDataManager, getLogger());
        branchManager     = new BranchManager(playerDataManager, xpManager, this);
        boolean allowVanillaStickAsStaff = getConfig()
            .getBoolean("combat.weapon-path.allow-vanilla-stick-as-staff", true);
        weaponPathManager = new WeaponPathManager(playerDataManager, allowVanillaStickAsStaff);
        economyManager    = new EconomyManager(playerDataManager, this, databaseManager);

        playerDataManager.startAutoFlush();
        integrationMetrics = new IntegrationMetrics();

        // API singleton
        WalhallaAPI.init(playerDataManager, branchManager, weaponPathManager, economyManager, xpManager);
        WalhallaAPI.get().registerActionBar(new ActionBarCoordinator(this));

        // ── Stats pipeline ──────────────────────────────────────────────
        // Register built-in stat sources: branch-level (YAML), equipment (PDC),
        // potion effects (v1 minimal set). Then start the invalidation listener.
        saveResource("branch_stat_contributions.yml", /* replace = */ false);
        AccumulativeStatManager stats = WalhallaAPI.get().stats();
        BranchStatContributionsLoader.loadAndRegister(this, stats);
        for (Stat stat : Stat.values()) {
            stats.register(stat, new EquipmentStatSource(stat));
        }
        stats.register(Stat.MOVEMENT_SPEED,
            new PotionEffectStatSource(Stat.MOVEMENT_SPEED,
                org.bukkit.potion.PotionEffectType.SPEED, 0.02D));
        stats.register(Stat.ATTACK_DAMAGE,
            new PotionEffectStatSource(Stat.ATTACK_DAMAGE,
                org.bukkit.potion.PotionEffectType.STRENGTH, 3.0D));
        stats.register(Stat.HEALTH_REGEN,
            new PotionEffectStatSource(Stat.HEALTH_REGEN,
                org.bukkit.potion.PotionEffectType.REGENERATION, 0.5D));
        getServer().getPluginManager().registerEvents(
            new StatsInvalidationListener(this, stats), this);
        getLogger().info("[WalhallaCore] Stats pipeline online — "
            + stats.totalSourcesRegistered() + " sources registered.");

        // Listeners
        getServer().getPluginManager().registerEvents(new PlayerListener(playerDataManager, xpManager), this);
        getServer().getPluginManager().registerEvents(new WeaponListener(weaponPathManager), this);
        if (getConfig().getBoolean("integration.debug.mob-kill", false)) {
            getServer().getPluginManager().registerEvents(new IntegrationDebugListener(getLogger()), this);
            getLogger().warning("[WalhallaCore] Integration debug logging is enabled for mob-kill events.");
        }
        getServer().getPluginManager().registerEvents(new IntegrationMetricsListener(integrationMetrics), this);
        if (getConfig().getBoolean("integrations.betonquest.enabled", true)
            && getServer().getPluginManager().isPluginEnabled("BetonQuest")) {
            getServer().getPluginManager().registerEvents(new BetonQuestBridgeListener(this, getConfig()), this);
            getLogger().info("[WalhallaCore] BetonQuest bridge enabled (command template mode).");
        }

        // HUD: 3 permanent BossBars (health / mana / affinity)
        hud = new WalhallaHud(this);
        hud.start();

        // Commands
        WalhallaCommand walhallaCmd = new WalhallaCommand(this, playerDataManager, branchManager, integrationMetrics);
        getCommand("walhalla").setExecutor(walhallaCmd);
        getCommand("walhalla").setTabCompleter(walhallaCmd);
        PrestigeCommand prestigeCmd = new PrestigeCommand(playerDataManager, xpManager);
        getCommand("prestige").setExecutor(prestigeCmd);
        getCommand("prestige").setTabCompleter(prestigeCmd);

        scheduleCitizensBootstrapIfNeeded();

        if (getConfig().getBoolean("integrations.placeholders.enabled", true)
            && getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            try {
                Class<?> expansionClass = Class.forName(
                    "walhalla.mmo.core.integration.placeholders.WalhallaPlaceholderExpansion");
                Object expansion = expansionClass.getConstructor(org.bukkit.plugin.java.JavaPlugin.class)
                    .newInstance(this);
                Object registered = expansionClass.getMethod("register").invoke(expansion);
                if (registered instanceof Boolean ok && ok) {
                    placeholderExpansion = expansion;
                    getLogger().info("[WalhallaCore] PlaceholderAPI expansion registered: %walhalla_*%");
                } else {
                    getLogger().warning("[WalhallaCore] Placeholder expansion returned false during registration.");
                }
            } catch (Throwable t) {
                getLogger().warning("[WalhallaCore] Failed to register PlaceholderAPI expansion: " + t.getMessage());
            }
        }

        if (getConfig().getBoolean("integrations.vault.enabled", true)
            && getServer().getPluginManager().isPluginEnabled("Vault")) {
            vaultEconomy = new WalhallaVaultEconomy(economyManager, playerDataManager);
            getServer().getServicesManager().register(
                net.milkbowl.vault.economy.Economy.class,
                vaultEconomy,
                this,
                org.bukkit.plugin.ServicePriority.Normal);
            getLogger().info("[WalhallaCore] Vault economy provider registered (WCOIN).");
        }

        getLogger().info("WalhallaCore enabled.");
    }

    @Override
    public void onDisable() {
        if (hud != null) hud.cleanup();
        if (playerDataManager != null) {
            playerDataManager.saveAll();
        }
        if (databaseManager != null) {
            databaseManager.disconnect();
        }
        if (vaultEconomy != null) {
            getServer().getServicesManager().unregister(
                net.milkbowl.vault.economy.Economy.class, vaultEconomy);
            vaultEconomy = null;
        }
        if (placeholderExpansion != null) {
            try {
                placeholderExpansion.getClass().getMethod("unregister").invoke(placeholderExpansion);
            } catch (Exception ignored) {}
            placeholderExpansion = null;
        }
        WalhallaAPI.shutdown();
        getLogger().info("WalhallaCore disabled.");
    }

    // Static accessor for other modules that depend on Core as a plugin
    public static ValhallaCorePlugin getInstance() {
        return getPlugin(ValhallaCorePlugin.class);
    }

    private void scheduleCitizensBootstrapIfNeeded() {
        if (!getConfig().getBoolean("integrations.citizens.enabled", true)) {
            return;
        }
        if (!getConfig().getBoolean("integrations.citizens.auto-bootstrap-on-enable", false)) {
            return;
        }
        if (!getServer().getPluginManager().isPluginEnabled("Citizens")) {
            return;
        }

        long delayTicks = Math.max(1L, getConfig().getLong("integrations.citizens.auto-bootstrap-delay-ticks", 80L));
        getServer().getScheduler().runTaskLater(this, () -> {
            if (getConfig().getBoolean("integrations.citizens.skip-if-citizens-has-npcs", true)
                && citizensHasNpcData()) {
                getLogger().info("[WalhallaCore] Citizens bootstrap skipped: NPC data already present.");
                return;
            }

            List<String> commands = getConfig().getStringList("integrations.citizens.bootstrap-commands");
            if (commands.isEmpty()) {
                getLogger().warning("[WalhallaCore] Citizens bootstrap is enabled but no bootstrap commands are configured.");
                return;
            }

            Location spawn = resolveBootstrapLocation();
            if (spawn == null || spawn.getWorld() == null) {
                getLogger().warning("[WalhallaCore] Citizens bootstrap skipped: unable to resolve a world spawn location.");
                return;
            }

            Map<String, String> ctx = new LinkedHashMap<>();
            ctx.put("world", spawn.getWorld().getName());
            ctx.put("x", String.format(Locale.US, "%.2f", spawn.getX()));
            ctx.put("y", String.format(Locale.US, "%.2f", spawn.getY()));
            ctx.put("z", String.format(Locale.US, "%.2f", spawn.getZ()));
            ctx.put("yaw", String.format(Locale.US, "%.2f", spawn.getYaw()));
            ctx.put("pitch", String.format(Locale.US, "%.2f", spawn.getPitch()));

            int dispatched = TemplateCommands.dispatchAll(commands, ctx);
            getLogger().info("[WalhallaCore] Citizens bootstrap executed " + dispatched + " command(s).");
        }, delayTicks);
    }

    private Location resolveBootstrapLocation() {
        if (getServer().getWorlds().isEmpty()) {
            return null;
        }
        String worldName = getConfig().getString("integrations.citizens.bootstrap-world", "").trim();
        if (!worldName.isEmpty()) {
            var world = getServer().getWorld(worldName);
            if (world != null) {
                return world.getSpawnLocation();
            }
            getLogger().warning("[WalhallaCore] Configured integrations.citizens.bootstrap-world '" + worldName + "' was not found. Falling back to first loaded world.");
        }
        return getServer().getWorlds().get(0).getSpawnLocation();
    }

    private boolean citizensHasNpcData() {
        File citizensSaves = new File(getDataFolder().getParentFile(), "Citizens/saves.yml");
        if (!citizensSaves.isFile()) {
            return false;
        }
        String content;
        try {
            content = Files.readString(citizensSaves.toPath(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            getLogger().warning("[WalhallaCore] Could not inspect Citizens saves.yml: " + e.getMessage());
            return false;
        }
        if (content.trim().equals("{}")) {
            return false;
        }
        Pattern hasIdIndex = Pattern.compile("(?m)^\\s*last-created-npc-id:\\s*\\d+\\s*$");
        if (hasIdIndex.matcher(content).find()) {
            return true;
        }
        Pattern hasNpcList = Pattern.compile("(?ms)^\\s*npc:\\s*\\R\\s*-\\s*");
        if (hasNpcList.matcher(content).find()) {
            return true;
        }
        Pattern hasNpcNode = Pattern.compile("(?m)^\\s*['\"]?\\d+['\"]?:\\s*$");
        return hasNpcNode.matcher(content).find();
    }
}