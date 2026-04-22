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

        // Initial purge soon (30s) to reconcile any stale rows from last shutdown,
        // then run every 5 minutes to keep the table lean.
        purgeTask = getServer().getScheduler().runTaskTimerAsynchronously(
            this, marketManager::purgeExpired, 20L * 30, 20L * 60 * 5
        );

        MarketCommand marketCmd = new MarketCommand(marketManager, this, guiListener);
        var cmd = getCommand("market");
        if (cmd == null) {
            getLogger().severe("Command 'market' is not declared in plugin.yml — disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        cmd.setExecutor(marketCmd);
        cmd.setTabCompleter(marketCmd);
        getServer().getPluginManager().registerEvents(guiListener, this);

        getLogger().info("WalhallaMarket enabled.");
    }

    @Override
    public void onDisable() {
        if (purgeTask != null) {
            try { purgeTask.cancel(); } catch (Exception ignored) {}
            purgeTask = null;
        }
        try {
            // Only unregister if Core is still alive and we own the provider.
            if (marketManager != null) {
                WalhallaAPI.get().registerPendingPayoutProvider(null);
            }
        } catch (IllegalStateException ignored) {
            // Core already shut down — nothing to clear.
        } catch (Exception e) {
            getLogger().warning("Failed to deregister pending payout provider: " + e.getMessage());
        }
        if (db != null) {
            db.disconnect();
            db = null;
        }
        getLogger().info("WalhallaMarket disabled.");
    }

    public MarketManager getMarketManager() { return marketManager; }
    public MarketGuiListener getGuiListener() { return guiListener; }
}