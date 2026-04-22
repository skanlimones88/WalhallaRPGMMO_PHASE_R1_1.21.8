package walhalla.mmo.bosses;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.bosses.model.ActiveBoss;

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
        // Cancel any tasks we scheduled (tick + ability loops) up-front so they stop
        // referencing activeBosses while we tear it down.
        Bukkit.getScheduler().cancelTasks(this);

        if (bossManager != null) {
            var active = new java.util.ArrayList<>(bossManager.getAll());
            if (!active.isEmpty()) {
                Bukkit.broadcastMessage("§c§l[BOSS] §7Server reload/shutdown — " + active.size()
                    + " boss(es) being removed.");
                for (ActiveBoss boss : active) {
                    try {
                        if (boss.entity != null && boss.entity.isValid()) {
                            boss.entity.remove();
                        }
                    } catch (Throwable t) {
                        getLogger().warning("[WalhallaBosses] Failed to remove boss entity "
                            + (boss.entity != null ? boss.entity.getUniqueId() : "null")
                            + ": " + t.getMessage());
                    }
                }
            }
        }

        getLogger().info("WalhallaBosses disabled.");
    }

    public static WalhallaBossesPlugin getInstance() { return instance; }
    public BossRegistry getRegistry()   { return registry; }
    public BossManager  getBossManager() { return bossManager; }
}
