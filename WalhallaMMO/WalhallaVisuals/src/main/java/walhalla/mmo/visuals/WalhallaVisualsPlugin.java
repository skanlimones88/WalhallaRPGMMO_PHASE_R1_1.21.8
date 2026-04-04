package walhalla.mmo.visuals;

import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.visuals.listeners.DailyProgressVisualListener;
import walhalla.mmo.visuals.listeners.MobKillVisualListener;
import walhalla.mmo.visuals.listeners.QuestProgressVisualListener;
import walhalla.mmo.visuals.service.VisualPulseService;

public class WalhallaVisualsPlugin extends JavaPlugin {

    private VisualPulseService pulseService;

    @Override
    public void onEnable() {
        if (getServer().getPluginManager().getPlugin("WalhallaCore") == null) {
            getLogger().severe("WalhallaCore not found! Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        saveDefaultConfig();
        pulseService = new VisualPulseService(this);
        pulseService.start();

        getServer().getPluginManager().registerEvents(new MobKillVisualListener(this, pulseService), this);
        getServer().getPluginManager().registerEvents(new QuestProgressVisualListener(this, pulseService), this);
        getServer().getPluginManager().registerEvents(new DailyProgressVisualListener(this, pulseService), this);
        getLogger().info("WalhallaVisuals enabled.");
    }

    @Override
    public void onDisable() {
        if (pulseService != null) {
            pulseService.stop();
            pulseService = null;
        }
        getLogger().info("WalhallaVisuals disabled.");
    }
}
