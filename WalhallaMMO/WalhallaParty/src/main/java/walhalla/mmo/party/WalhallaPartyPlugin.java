package walhalla.mmo.party;

import org.bukkit.plugin.java.JavaPlugin;

public class WalhallaPartyPlugin extends JavaPlugin {

    private PartyManager partyManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        partyManager = new PartyManager();

        PartyCommand cmd = new PartyCommand(partyManager);
        getCommand("party").setExecutor(cmd);
        getCommand("party").setTabCompleter(cmd);

        getServer().getPluginManager().registerEvents(new PartyListener(partyManager), this);
        getServer().getPluginManager().registerEvents(new PartyMobKillListener(partyManager, this), this);

        getLogger().info("WalhallaParty enabled.");
    }

    @Override
    public void onDisable() {
        getLogger().info("WalhallaParty disabled.");
    }

    public PartyManager getPartyManager() { return partyManager; }
}
