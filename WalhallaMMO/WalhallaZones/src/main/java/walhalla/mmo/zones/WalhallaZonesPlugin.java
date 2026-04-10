package walhalla.mmo.zones;

import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.zones.commands.PvPCommand;
import walhalla.mmo.zones.commands.ZonesCommand;
import walhalla.mmo.zones.listeners.DeathListener;
import walhalla.mmo.zones.listeners.IntegrationMobKillListener;
import walhalla.mmo.zones.listeners.PvPListener;
import walhalla.mmo.zones.listeners.ZoneAdminToolListener;
import walhalla.mmo.zones.listeners.ZoneBlockListener;
import walhalla.mmo.zones.listeners.ZoneSpawnListener;
import walhalla.mmo.zones.managers.AntiZergManager;
import walhalla.mmo.zones.managers.DeathPenaltyManager;
import walhalla.mmo.zones.managers.PvPManager;
import walhalla.mmo.zones.managers.ZoneEncounterDirector;
import walhalla.mmo.zones.managers.ZoneManager;

public class WalhallaZonesPlugin extends JavaPlugin {

    private ZoneManager zoneManager;
    private PvPManager pvpManager;
    private ZoneEncounterDirector encounterDirector;
    private ZoneAdminToolListener adminToolListener;

    @Override
    public void onEnable() {
        if (getServer().getPluginManager().getPlugin("WalhallaCore") == null) {
            getLogger().severe("WalhallaCore not found! Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getDataFolder().mkdirs();
        saveDefaultConfig();

        // Managers
        zoneManager = new ZoneManager(this);
        zoneManager.loadZones();
        zoneManager.startDetector();
        zoneManager.startAmbient();
        encounterDirector = new ZoneEncounterDirector(this, zoneManager);
        encounterDirector.start();

        pvpManager = new PvPManager(zoneManager);
        AntiZergManager antiZerg = new AntiZergManager(this);
        DeathPenaltyManager penaltyManager = new DeathPenaltyManager(zoneManager, getLogger());

        // Listeners
        getServer().getPluginManager().registerEvents(new PvPListener(pvpManager, antiZerg), this);
        getServer().getPluginManager().registerEvents(new DeathListener(penaltyManager, zoneManager, pvpManager), this);
        getServer().getPluginManager().registerEvents(new IntegrationMobKillListener(zoneManager, this), this);
        getServer().getPluginManager().registerEvents(new ZoneBlockListener(zoneManager), this);
        adminToolListener = new ZoneAdminToolListener(this);
        getServer().getPluginManager().registerEvents(adminToolListener, this);
        getServer().getPluginManager().registerEvents(new ZoneSpawnListener(this), this);
        getServer().getPluginManager().registerEvents(encounterDirector, this);

        applyConfiguredSpawnIfPresent();

        // Commands
        ZonesCommand zonesCmd = new ZonesCommand(this, zoneManager, pvpManager, encounterDirector, adminToolListener);
        getCommand("whzones").setExecutor(zonesCmd);
        getCommand("whzones").setTabCompleter(zonesCmd);
        getCommand("pvp").setExecutor(new PvPCommand(pvpManager, zoneManager));

        getLogger().info("WalhallaZones enabled. Zones loaded: " + zoneManager.getZoneCount());
    }

    @Override
    public void onDisable() {
        if (zoneManager != null) zoneManager.stopDetector();
        if (encounterDirector != null) encounterDirector.stop();
        getLogger().info("WalhallaZones disabled.");
    }


    private void applyConfiguredSpawnIfPresent() {
        var spawn = getConfiguredSpawn();
        if (spawn == null || spawn.getWorld() == null) {
            return;
        }
        spawn.getWorld().setSpawnLocation(spawn.getBlockX(), spawn.getBlockY(), spawn.getBlockZ(), spawn.getYaw());
    }

    public org.bukkit.Location getConfiguredSpawn() {
        String worldName = getConfig().getString("player-spawn.world", "").trim();
        if (worldName.isEmpty()) {
            return null;
        }
        var world = getServer().getWorld(worldName);
        if (world == null) {
            return null;
        }
        double x = getConfig().getDouble("player-spawn.x");
        double y = getConfig().getDouble("player-spawn.y");
        double z = getConfig().getDouble("player-spawn.z");
        float yaw = (float) getConfig().getDouble("player-spawn.yaw", 0.0D);
        float pitch = (float) getConfig().getDouble("player-spawn.pitch", 0.0D);
        return new org.bukkit.Location(world, x, y, z, yaw, pitch);
    }

    public void saveConfiguredSpawn(org.bukkit.Location location) {
        if (location == null || location.getWorld() == null) {
            return;
        }
        getConfig().set("player-spawn.world", location.getWorld().getName());
        getConfig().set("player-spawn.x", location.getX());
        getConfig().set("player-spawn.y", location.getY());
        getConfig().set("player-spawn.z", location.getZ());
        getConfig().set("player-spawn.yaw", location.getYaw());
        getConfig().set("player-spawn.pitch", location.getPitch());
        saveConfig();
        location.getWorld().setSpawnLocation(location.getBlockX(), location.getBlockY(), location.getBlockZ(), location.getYaw());
    }

    public void clearConfiguredSpawn() {
        getConfig().set("player-spawn", null);
        saveConfig();
    }

    public ZoneManager getZoneManager() { return zoneManager; }
    public PvPManager getPvPManager() { return pvpManager; }
    public ZoneEncounterDirector getEncounterDirector() { return encounterDirector; }
    public ZoneAdminToolListener getAdminToolListener() { return adminToolListener; }
}
