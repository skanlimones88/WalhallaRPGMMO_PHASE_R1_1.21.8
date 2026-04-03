package walhalla.mmo.market;

import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.market.commands.MarketCommand;
import walhalla.mmo.market.gui.MarketGuiListener;
import walhalla.mmo.market.managers.MarketManager;
import walhalla.mmo.market.persistence.MarketDatabase;

import java.sql.SQLException;

public class WalhallaMarketPlugin extends JavaPlugin {

    private MarketDatabase db;
    private MarketManager marketManager;
    private BukkitTask purgeTask;
    private MarketGuiListener guiListener;

    @Override
    public void onEnable() {
        if (getServer().getPluginManager().getPlugin("WalhallaCore") == null) {
            getLogger().severe("WalhallaCore not found! Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getDataFolder().mkdirs();
        saveDefaultConfig();

        db = new MarketDatabase(getDataFolder(), getLogger());
        try {
            db.connect();
        } catch (SQLException e) {
            getLogger().severe("Failed to connect to market database: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        marketManager = new MarketManager(db, this, getConfig(), getLogger());
        guiListener = new MarketGuiListener(this, marketManager);
        WalhallaAPI.get().registerPendingPayoutProvider(marketManager::claimPendingPayouts);

        purgeTask = getServer().getScheduler().runTaskTimerAsynchronously(
            this, marketManager::purgeExpired, 20L * 60 * 10, 20L * 60 * 10
        );

        MarketCommand marketCmd = new MarketCommand(marketManager, this, guiListener);
        getCommand("market").setExecutor(marketCmd);
        getCommand("market").setTabCompleter(marketCmd);
        getServer().getPluginManager().registerEvents(guiListener, this);

        getLogger().info("WalhallaMarket enabled.");
    }

    @Override
    public void onDisable() {
        if (purgeTask != null) purgeTask.cancel();
        try {
            WalhallaAPI.get().registerPendingPayoutProvider(null);
        } catch (IllegalStateException ignored) {
            // Core already shut down.
        }
        if (db != null) db.disconnect();
        getLogger().info("WalhallaMarket disabled.");
    }

    public MarketManager getMarketManager() { return marketManager; }
    public MarketGuiListener getGuiListener() { return guiListener; }
}
