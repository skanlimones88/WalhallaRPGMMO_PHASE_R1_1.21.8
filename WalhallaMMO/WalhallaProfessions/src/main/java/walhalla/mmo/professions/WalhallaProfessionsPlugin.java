package walhalla.mmo.professions;

import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.professions.commands.ProfessionCommand;
import walhalla.mmo.professions.commands.RepairCommand;
import walhalla.mmo.professions.listeners.GatheringListener;
import walhalla.mmo.professions.managers.ProfessionXPManager;
import walhalla.mmo.professions.managers.RepairManager;

public class WalhallaProfessionsPlugin extends JavaPlugin {

    @Override
    public void onEnable() {
        if (getServer().getPluginManager().getPlugin("WalhallaCore") == null) {
            getLogger().severe("WalhallaCore not found! Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        ProfessionXPManager xpManager = new ProfessionXPManager();
        RepairManager repairManager = new RepairManager(xpManager, WalhallaAPI.get().getWeaponPath());

        getServer().getPluginManager().registerEvents(new GatheringListener(xpManager), this);

        getCommand("repair").setExecutor(new RepairCommand(repairManager));
        getCommand("prof").setExecutor(new ProfessionCommand());
        getCommand("prof").setTabCompleter(new ProfessionCommand());

        getLogger().info("WalhallaProfessions enabled.");
    }

    @Override
    public void onDisable() {
        getLogger().info("WalhallaProfessions disabled.");
    }
}
