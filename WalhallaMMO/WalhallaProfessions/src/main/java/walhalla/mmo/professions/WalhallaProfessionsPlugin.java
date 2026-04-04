package walhalla.mmo.professions;

import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.professions.commands.CraftCommand;
import walhalla.mmo.professions.commands.ProfessionCommand;
import walhalla.mmo.professions.commands.RepairCommand;
import walhalla.mmo.professions.crafting.CraftingConfig;
import walhalla.mmo.professions.crafting.CraftingService;
import walhalla.mmo.professions.gui.CraftingGui;
import walhalla.mmo.professions.listeners.CraftingStationListener;
import walhalla.mmo.professions.listeners.GatheringListener;
import walhalla.mmo.professions.managers.ProfessionResourceDropManager;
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
        ProfessionResourceDropManager dropManager = new ProfessionResourceDropManager();
        RepairManager repairManager = new RepairManager(xpManager, WalhallaAPI.get().getWeaponPath());
        CraftingConfig craftingConfig = new CraftingConfig(this);
        craftingConfig.load();
        CraftingService craftingService = new CraftingService(craftingConfig);
        CraftingGui craftingGui = new CraftingGui(this, craftingService);
        CraftCommand craftCommand = new CraftCommand(craftingService, craftingGui);

        getServer().getPluginManager().registerEvents(new GatheringListener(xpManager, dropManager), this);
        getServer().getPluginManager().registerEvents(craftingGui, this);
        getServer().getPluginManager().registerEvents(new CraftingStationListener(craftingService, craftingGui), this);

        getCommand("repair").setExecutor(new RepairCommand(repairManager));
        getCommand("prof").setExecutor(new ProfessionCommand());
        getCommand("prof").setTabCompleter(new ProfessionCommand());
        getCommand("craft").setExecutor(craftCommand);
        getCommand("craft").setTabCompleter(craftCommand);

        getLogger().info("WalhallaProfessions enabled.");
    }

    @Override
    public void onDisable() {
        getLogger().info("WalhallaProfessions disabled.");
    }
}
