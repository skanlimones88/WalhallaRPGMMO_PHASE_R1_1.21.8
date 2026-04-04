package walhalla.mmo.zones.listeners;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import walhalla.mmo.zones.WalhallaZonesPlugin;

public class ZoneSpawnListener implements Listener {

    private final WalhallaZonesPlugin plugin;

    public ZoneSpawnListener(WalhallaZonesPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        Location spawn = plugin.getConfiguredSpawn();
        if (spawn != null && spawn.getWorld() != null) {
            event.setRespawnLocation(spawn);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFirstJoin(PlayerJoinEvent event) {
        if (event.getPlayer().hasPlayedBefore()) {
            return;
        }
        Location spawn = plugin.getConfiguredSpawn();
        if (spawn == null || spawn.getWorld() == null) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> event.getPlayer().teleport(spawn));
    }
}
