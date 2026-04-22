package walhalla.mmo.visuals.service;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import walhalla.mmo.core.api.ActionBarCoordinator;
import walhalla.mmo.core.api.WalhallaAPI;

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
    private volatile BukkitTask pumpTask;
    private volatile boolean enabled;
    private volatile int intervalTicksCached = 8;
    private volatile int maxPerPlayerCached = 6;

    public VisualPulseService(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        this.enabled = plugin.getConfig().getBoolean("pulse-queue.enabled", true);
        this.intervalTicksCached = Math.max(2, plugin.getConfig().getInt("pulse-queue.interval-ticks", 8));
        this.maxPerPlayerCached  = Math.max(1, plugin.getConfig().getInt("pulse-queue.max-per-player", 6));
        if (!enabled) return;
        pumpTask = plugin.getServer().getScheduler().runTaskTimer(
            plugin, this::flushOnePulsePerPlayer, intervalTicksCached, intervalTicksCached);
    }

    public void stop() {
        if (pumpTask != null) {
            pumpTask.cancel();
            pumpTask = null;
        }
        actionbarQueues.clear();
        enabled = false;
    }

    public void enqueueActionBar(Player player, String message) {
        if (player == null || !player.isOnline()) return;
        if (message == null || message.isBlank()) return;

        // Pump disabled → bypass the queue entirely (otherwise we'd leak queues that
        // are never drained). Send directly so listeners still produce feedback.
        if (!enabled) {
            player.sendActionBar(net.kyori.adventure.text.Component.text(message));
            return;
        }

        int maxQueue = maxPerPlayerCached;
        ArrayDeque<String> queue = actionbarQueues.computeIfAbsent(player.getUniqueId(), _k -> new ArrayDeque<>());
        synchronized (queue) {
            String tail = queue.peekLast();
            if (message.equals(tail)) return;
            while (queue.size() >= maxQueue) queue.pollFirst();
            queue.offerLast(message);
        }
    }

    private void flushOnePulsePerPlayer() {
        final int intervalTicks = intervalTicksCached;

        ActionBarCoordinator ab;
        try {
            ab = WalhallaAPI.get().getActionBar();
        } catch (Throwable t) {
            ab = null;
        }

        // Iterate only players that have queues — O(queued) instead of O(online).
        for (UUID uuid : actionbarQueues.keySet()) {
            Player player = plugin.getServer().getPlayer(uuid);
            if (player == null || !player.isOnline()) {
                actionbarQueues.remove(uuid);
                continue;
            }

            ArrayDeque<String> queue = actionbarQueues.get(uuid);
            if (queue == null) continue;

            String next;
            boolean emptied;
            synchronized (queue) {
                next = queue.pollFirst();
                emptied = queue.isEmpty();
            }
            if (emptied) actionbarQueues.remove(uuid, queue);

            if (next == null || next.isBlank()) continue;

            if (ab != null) {
                ab.post(uuid, ActionBarCoordinator.Priority.PROGRESS, next, intervalTicks + 4);
            } else {
                player.sendActionBar(net.kyori.adventure.text.Component.text(next));
            }
        }
    }
}
