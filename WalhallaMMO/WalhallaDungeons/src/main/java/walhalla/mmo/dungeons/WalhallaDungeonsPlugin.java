package walhalla.mmo.dungeons;

import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.dungeons.db.DungeonDatabase;
import walhalla.mmo.dungeons.merchant.TokenMerchantGui;
import walhalla.mmo.dungeons.merchant.TokenMerchantListener;
import walhalla.mmo.dungeons.model.DungeonKey;
import walhalla.mmo.party.PartyManager;
import walhalla.mmo.party.WalhallaPartyPlugin;

import java.io.File;
import java.sql.SQLException;

public class WalhallaDungeonsPlugin extends JavaPlugin {

    private DungeonDatabase db;
    private DungeonManager dungeonManager;
    private TokenManager tokenManager;
    private KeyDropManager keyDropManager;
    private DungeonPortalManager portalManager;
    private Type2StaticDungeonManager staticDungeonManager;
    private Type3TowerManager towerManager;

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
        PartyManager partyManager = null;
        var partyPlugin = getServer().getPluginManager().getPlugin("WalhallaParty");
        if (partyPlugin instanceof WalhallaPartyPlugin wp) {
            partyManager = wp.getPartyManager();
            getLogger().info("WalhallaParty detected - dungeon teams use party membership source-of-truth.");
        }

        dungeonManager = new DungeonManager(this, tokenManager, partyManager);
        dungeonManager.loadDefinitions(getConfig());
        if (!dungeonManager.warmupInstanceWorld()) {
            getLogger().warning("Instance world is not available yet. Dungeon entry may fail until it can be loaded.");
        }
        staticDungeonManager = new Type2StaticDungeonManager(this, dungeonManager, tokenManager);
        staticDungeonManager.reload(getConfig());
        towerManager = new Type3TowerManager(this, dungeonManager, tokenManager);
        towerManager.reload(getConfig());
        keyDropManager = new KeyDropManager(dungeonManager);
        portalManager = new DungeonPortalManager(this, dungeonManager, staticDungeonManager, towerManager);
        dungeonManager.setPortalManager(portalManager);

        // Token merchant wiring
        TokenMerchantGui merchantGui = new TokenMerchantGui(this, tokenManager);
        getServer().getPluginManager().registerEvents(
            new TokenMerchantListener(this, tokenManager, merchantGui), this);

        DungeonCommand dungeonCmd = new DungeonCommand(
            this,
            dungeonManager,
            tokenManager,
            portalManager,
            staticDungeonManager,
            towerManager,
            merchantGui
        );
        getCommand("dungeon").setExecutor(dungeonCmd);
        getCommand("dungeon").setTabCompleter(dungeonCmd);

        getServer().getPluginManager().registerEvents(
            new DungeonListener(this, dungeonManager, keyDropManager, portalManager, staticDungeonManager, towerManager), this);

        int builtPortals = portalManager.rebuildConfiguredPortals();
        getLogger().info("Dungeon portals rebuilt: " + builtPortals);

        getLogger().info("WalhallaDungeons enabled - "
            + dungeonManager.getAllDefinitions().size() + " dungeons loaded.");
    }

    @Override
    public void onDisable() {
        if (staticDungeonManager != null) {
            staticDungeonManager.shutdown();
        }
        if (towerManager != null) {
            towerManager.shutdown();
        }
        if (portalManager != null) {
            portalManager.shutdown();
        }
        if (dungeonManager != null) {
            dungeonManager.shutdown();
        }
        if (db != null) db.close();
        getLogger().info("WalhallaDungeons disabled.");
    }
}
