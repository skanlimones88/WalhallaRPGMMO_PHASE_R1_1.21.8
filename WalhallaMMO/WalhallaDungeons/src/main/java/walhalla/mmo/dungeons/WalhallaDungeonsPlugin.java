package walhalla.mmo.dungeons;

import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.dungeons.db.DungeonDatabase;
import walhalla.mmo.dungeons.model.DungeonKey;
import walhalla.mmo.party.PartyManager;
import walhalla.mmo.party.WalhallaPartyPlugin;

import java.io.File;
import java.sql.SQLException;

public class WalhallaDungeonsPlugin extends JavaPlugin {

    private DungeonDatabase db;
    private DungeonManager dungeonManager;
    private DungeonBlueprintManager blueprintManager;
    private DungeonInstanceManager instanceManager;
    private TokenManager tokenManager;
    private KeyDropManager keyDropManager;
    private DungeonPortalManager portalManager;
    private org.bukkit.scheduler.BukkitTask tickTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getDataFolder().mkdirs();

        File dbFile = new File(getDataFolder(), "dungeons.db");
        try {
            db = new DungeonDatabase(dbFile.getAbsolutePath(), getLogger());
        } catch (SQLException e) {
            getLogger().severe("Failed to open dungeons.db: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        DungeonKey.init(this);
        tokenManager = new TokenManager(db, this);
        blueprintManager = new DungeonBlueprintManager(this);
        blueprintManager.load();
        instanceManager = new DungeonInstanceManager(this, blueprintManager);
        instanceManager.reload();

        PartyManager partyManager = null;
        var partyPlugin = getServer().getPluginManager().getPlugin("WalhallaParty");
        if (partyPlugin instanceof WalhallaPartyPlugin wp) {
            partyManager = wp.getPartyManager();
            getLogger().info("WalhallaParty detected; dungeons use party roster.");
        }

        dungeonManager = new DungeonManager(this, tokenManager, blueprintManager, instanceManager, partyManager);
        dungeonManager.loadDefinitions(getConfig());
        keyDropManager = new KeyDropManager(dungeonManager);
        portalManager = new DungeonPortalManager(this, dungeonManager);
        portalManager.bootstrapPermanentPortals();

        DungeonCommand dungeonCmd = new DungeonCommand(this, dungeonManager, tokenManager, portalManager);
        getCommand("dungeon").setExecutor(dungeonCmd);
        getCommand("dungeon").setTabCompleter(dungeonCmd);

        getServer().getPluginManager().registerEvents(
            new DungeonListener(dungeonManager, keyDropManager, portalManager), this);

        tickTask = getServer().getScheduler().runTaskTimer(this, () -> {
            dungeonManager.tickActiveSessions();
            portalManager.tick();
        }, 20L, 20L);

        getLogger().info("WalhallaDungeons enabled - " + dungeonManager.getAllDefinitions().size()
            + " dungeons loaded; active portals: " + portalManager.getActivePortalCount());
    }

    @Override
    public void onDisable() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        if (portalManager != null) {
            portalManager.shutdown();
            portalManager = null;
        }
        instanceManager = null;
        if (db != null) db.close();
        getLogger().info("WalhallaDungeons disabled.");
    }

    public void reloadDungeonRuntime() {
        reloadConfig();
        blueprintManager.reload();
        if (instanceManager != null) {
            instanceManager.reload();
        }
        dungeonManager.loadDefinitions(getConfig());
        portalManager.bootstrapPermanentPortals();
    }

    public DungeonManager getDungeonManager() {
        return dungeonManager;
    }

    public DungeonPortalManager getPortalManager() {
        return portalManager;
    }

    public DungeonBlueprintManager getBlueprintManager() {
        return blueprintManager;
    }

    public DungeonInstanceManager getInstanceManager() {
        return instanceManager;
    }
}
