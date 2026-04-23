package walhalla.mmo.guilds;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.guilds.db.GuildDatabase;
import walhalla.mmo.guilds.listeners.GuildXPListener;
import walhalla.mmo.guilds.managers.GuildXPManager;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.SQLException;

public class WalhallaGuildsPlugin extends JavaPlugin {

    private GuildDatabase db;
    private GuildManager guildManager;
    private TerritoryManager territoryManager;
    private GuildXPManager xpManager;

    @Override
    public void onEnable() {
        // Ensure data folder exists
        getDataFolder().mkdirs();
        saveDefaultConfig();
        File dbFile = new File(getDataFolder(), "guilds.db");

        try {
            db = new GuildDatabase(dbFile.getAbsolutePath(), getLogger());
        } catch (SQLException e) {
            getLogger().severe("Failed to open guilds.db: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        guildManager = new GuildManager(db);
        guildManager.setPlugin(this);
        territoryManager = new TerritoryManager(db, guildManager, this, getConfig());

        xpManager = new GuildXPManager(this, guildManager);
        getServer().getPluginManager().registerEvents(new GuildXPListener(xpManager), this);

        GuildCommand guildCommand = new GuildCommand(guildManager, territoryManager, this);
        getCommand("guild").setExecutor(guildCommand);
        getCommand("guild").setTabCompleter(guildCommand);

        getServer().getPluginManager().registerEvents(new GuildListener(guildManager), this);

        // Register cross-module API so WalhallaCombat (and others) can look up guild/territory data.
        try {
            WalhallaAPI.get().registerGuilds(new GuildsAPIImpl(guildManager, territoryManager));
        } catch (IllegalStateException e) {
            getLogger().warning("WalhallaCore not ready — GuildsAPI not registered: " + e.getMessage());
        }

        getLogger().info("WalhallaGuilds enabled — " + guildManager.getAllGuilds().size() + " guilds loaded.");
    }

    public GuildManager getGuildManager()         { return guildManager; }
    public TerritoryManager getTerritoryManager() { return territoryManager; }
    public GuildXPManager getXpManager()          { return xpManager; }

    @Override
    public void onDisable() {
        if (territoryManager != null) territoryManager.shutdown();
        if (db != null) db.close();
        getLogger().info("WalhallaGuilds disabled.");
    }
}
