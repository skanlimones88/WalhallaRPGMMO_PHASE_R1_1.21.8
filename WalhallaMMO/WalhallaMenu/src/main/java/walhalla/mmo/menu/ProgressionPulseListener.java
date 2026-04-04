package walhalla.mmo.menu;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps players oriented with low-noise progression hints.
 */
public class ProgressionPulseListener implements Listener {

    private final JavaPlugin plugin;
    private final Map<UUID, Integer> killCounts = new ConcurrentHashMap<>();

    public ProgressionPulseListener(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            ProgressionAdvisor.NextStep step = ProgressionAdvisor.evaluate(player);
            player.sendActionBar(Component.text("§6Siguiente paso: §f" + step.title()));
        }, 50L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        killCounts.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobKill(WalhallaMobKillEvent event) {
        Player killer = event.getKiller();
        if (!killer.isOnline()) return;

        int kills = killCounts.merge(killer.getUniqueId(), 1, Integer::sum);
        if (kills == 1 || kills == 5 || kills % 10 == 0) {
            ProgressionAdvisor.NextStep step = ProgressionAdvisor.evaluate(killer);
            killer.sendActionBar(Component.text("§eObjetivo: §f" + step.action()));
        }
    }
}

