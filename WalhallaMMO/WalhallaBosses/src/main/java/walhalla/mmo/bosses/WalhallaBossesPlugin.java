package walhalla.mmo.bosses;

import org.bukkit.plugin.java.JavaPlugin;

public class WalhallaBossesPlugin extends JavaPlugin {

    private static WalhallaBossesPlugin instance;

    private BossRegistry registry;
    private BossManager  bossManager;

    @Override
    public void onEnable() {
        instance    = this;
        registry    = new BossRegistry();
        bossManager = new BossManager(registry, new BossSpawner(), this);

        getServer().getPluginManager().registerEvents(new BossListener(bossManager), this);

        var cmd = new BossCommand(registry, bossManager);
        getCommand("boss").setExecutor(cmd);
        getCommand("boss").setTabCompleter(cmd);

        getLogger().info("WalhallaBosses enabled — " + registry.getAll().size() + " boss definitions loaded.");
    }

    @Override
    public void onDisable() {
        getLogger().info("WalhallaBosses disabled.");
    }

    public static WalhallaBossesPlugin getInstance() { return instance; }
    public BossRegistry getRegistry()   { return registry; }
    public BossManager  getBossManager() { return bossManager; }
}
