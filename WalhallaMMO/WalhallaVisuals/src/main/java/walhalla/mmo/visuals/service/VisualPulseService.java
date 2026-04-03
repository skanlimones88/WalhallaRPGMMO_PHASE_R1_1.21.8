package walhalla.mmo.visuals.service;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight per-player actionbar queue so multiple systems can emit pulses
 * without overwriting each other in the same tick.
 */
public class VisualPulseService {

    private final JavaPlugin plugin;
    private final Map<UUID, ArrayDeque<String>> actionbarQueues = new ConcurrentHashMap<>();
    private BukkitTask pumpTask;

    public VisualPulseService(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        if (!plugin.getConfig().getBoolean("pulse-queue.enabled", true)) return;
        int intervalTicks = Math.max(2, plugin.getConfig().getInt("pulse-queue.interval-ticks", 8));
        pumpTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::flushOnePulsePerPlayer, intervalTicks, intervalTicks);
    }

    public void stop() {
        if (pumpTask != null) {
            pumpTask.cancel();
            pumpTask = null;
        }
        actionbarQueues.clear();
    }

    public void enqueueActionBar(Player player, String message) {
        if (player == null || !player.isOnline()) return;
        if (message == null || message.isBlank()) return;

        int maxQueue = Math.max(1, plugin.getConfig().getInt("pulse-queue.max-per-player", 6));
        ArrayDeque<String> queue = actionbarQueues.computeIfAbsent(player.getUniqueId(), _k -> new ArrayDeque<>());
        synchronized (queue) {
            String tail = queue.peekLast();
            if (message.equals(tail)) return;
            while (queue.size() >= maxQueue) queue.pollFirst();
            queue.offerLast(message);
        }
    }

    private void flushOnePulsePerPlayer() {
        actionbarQueues.keySet().removeIf(uuid -> {
            Player p = plugin.getServer().getPlayer(uuid);
            return p == null || !p.isOnline();
        });

        for (Player player : plugin.getServer().getOnlinePlayers()) {
            ArrayDeque<String> queue = actionbarQueues.get(player.getUniqueId());
            if (queue == null) continue;

            String next;
            synchronized (queue) {
                next = queue.pollFirst();
            }
            if (next != null && !next.isBlank()) {
                player.sendActionBar(Component.text(next));
            }
        }
    }
}
