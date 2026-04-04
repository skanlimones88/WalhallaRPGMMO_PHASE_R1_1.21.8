package walhalla.mmo.dungeons;

import walhalla.mmo.dungeons.db.DungeonDatabase;
import walhalla.mmo.dungeons.model.DungeonKey;
import walhalla.mmo.party.PartyManager;
import walhalla.mmo.party.WalhallaPartyPlugin;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.SQLException;

public class WalhallaDungeonsPlugin extends JavaPlugin {

    private DungeonDatabase db;
    private DungeonManager dungeonManager;
    private TokenManager tokenManager;
    private KeyDropManager keyDropManager;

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

        tokenManager   = new TokenManager(db, this);
        PartyManager partyManager = null;
        var partyPlugin = getServer().getPluginManager().getPlugin("WalhallaParty");
        if (partyPlugin instanceof WalhallaPartyPlugin wp) {
            partyManager = wp.getPartyManager();
            getLogger().info("WalhallaParty detected — dungeon teams use party membership source-of-truth.");
        }

        dungeonManager = new DungeonManager(tokenManager, partyManager);
        dungeonManager.loadDefinitions(getConfig());
        keyDropManager = new KeyDropManager(dungeonManager);

        DungeonCommand dungeonCmd = new DungeonCommand(dungeonManager, tokenManager);
        getCommand("dungeon").setExecutor(dungeonCmd);
        getCommand("dungeon").setTabCompleter(dungeonCmd);

        getServer().getPluginManager().registerEvents(
            new DungeonListener(dungeonManager, keyDropManager), this);

        getLogger().info("WalhallaDungeons enabled — "
            + dungeonManager.getAllDefinitions().size() + " dungeons loaded.");
    }

    @Override
    public void onDisable() {
        if (db != null) db.close();
        getLogger().info("WalhallaDungeons disabled.");
    }
}
