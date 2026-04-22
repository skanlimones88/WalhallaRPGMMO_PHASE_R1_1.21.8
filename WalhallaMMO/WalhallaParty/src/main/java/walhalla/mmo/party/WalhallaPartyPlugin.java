package walhalla.mmo.party;

import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.party.db.PartyDatabase;

import java.io.File;
import java.sql.SQLException;

public class WalhallaPartyPlugin extends JavaPlugin {

    private PartyManager partyManager;
    private PartyDatabase partyDb;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getDataFolder().mkdirs();
        File dbFile = new File(getDataFolder(), "party.db");

        try {
            this.partyDb = new PartyDatabase(dbFile.getAbsolutePath(), getLogger());
        } catch (SQLException e) {
            getLogger().severe("Failed to init party DB — parties will not persist: " + e.getMessage());
            this.partyDb = null;
        }

        partyManager = new PartyManager(partyDb, this);

        // Rehydrate parties on startup (sync — data dir is tiny, no players online yet)
        if (partyDb != null) {
            int count = partyManager.loadFromDb();
            getLogger().info("Loaded " + count + " persisted parties.");
        }

        PartyCommand cmd = new PartyCommand(partyManager);
        getCommand("party").setExecutor(cmd);
        getCommand("party").setTabCompleter(cmd);

        getServer().getPluginManager().registerEvents(new PartyListener(partyManager), this);
        getServer().getPluginManager().registerEvents(new PartyMobKillListener(partyManager, this), this);

        getLogger().info("WalhallaParty enabled.");
    }

    @Override
    public void onDisable() {
        if (partyDb != null) partyDb.close();
        getLogger().info("WalhallaParty disabled.");
    }

    public PartyManager getPartyManager() { return partyManager; }
}
