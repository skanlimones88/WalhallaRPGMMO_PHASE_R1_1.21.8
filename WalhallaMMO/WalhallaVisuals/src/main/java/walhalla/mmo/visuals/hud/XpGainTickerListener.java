package walhalla.mmo.visuals.hud;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.events.BranchXPGainEvent;
import walhalla.mmo.core.api.player.Branch;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Debounced XP-gain action-bar ticker.
 *
 * <p>Listens {@link BranchXPGainEvent} at {@link EventPriority#MONITOR}. Per
 * {@code (player, branch)} pair, XP is accumulated in a 400 ms window; on window
 * close a single action-bar line is posted at
 * {@link ActionBarCoordinator.Priority#XP_GAIN}. This keeps the HUD readable when
 * XP arrives in rapid bursts (multi-mob AoE, dungeon clears).</p>
 *
 * <p>The window flush is scheduled via
 * {@code Bukkit.getScheduler().runTaskLater(...)} on the main thread — never
 * a bare {@link Thread}.</p>
 *
 * <p>Format: {@code §e+§f<sum> XP §7(§f<branchDisplay>§7)}</p>
 */
public final class XpGainTickerListener implements Listener {

    // ─────────────────────────────────────────────────────────────────────────
    // Tunable defaults — later agent will move these to visuals.yml.
    // ─────────────────────────────────────────────────────────────────────────

    /** Debounce window in server ticks (400 ms @ 20 TPS = 8 ticks). */
    private static final long DEBOUNCE_TICKS = 8L;

    /** Action-bar TTL posted to the coordinator. */
    private static final int TTL_TICKS = 40;

    // ─────────────────────────────────────────────────────────────────────────

    private final JavaPlugin plugin;
    private final ActionBarCoordinator coordinator;
    private final LegacyComponentSerializer legacy = LegacyComponentSerializer.legacySection();

    /** key = uuid:branchName → mutable accumulator. */
    private final Map<String, Accumulator> buckets = new ConcurrentHashMap<>();

    public XpGainTickerListener(JavaPlugin plugin, ActionBarCoordinator coordinator) {
        this.plugin = plugin;
        this.coordinator = coordinator;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBranchXpGain(BranchXPGainEvent event) {
        if (event.getAmount() <= 0L) return;
        Player player = event.getPlayer();
        Branch branch = event.getBranch();
        if (player == null || branch == null || !player.isOnline()) return;

        String key = bucketKey(player.getUniqueId(), branch);

        Accumulator acc = buckets.computeIfAbsent(key, k -> new Accumulator());
        boolean scheduleFlush;
        synchronized (acc) {
            acc.total += event.getAmount();
            scheduleFlush = !acc.flushScheduled;
            if (scheduleFlush) acc.flushScheduled = true;
        }

        if (scheduleFlush) {
            plugin.getServer().getScheduler().runTaskLater(
                    plugin,
                    () -> flush(player.getUniqueId(), branch, key),
                    DEBOUNCE_TICKS);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        String prefix = uuid + ":";
        buckets.keySet().removeIf(k -> k.startsWith(prefix));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Flush — main thread (scheduled via runTaskLater).
    // ─────────────────────────────────────────────────────────────────────────

    private void flush(UUID uuid, Branch branch, String key) {
        Accumulator acc = buckets.remove(key);
        if (acc == null) return;

        long total;
        synchronized (acc) {
            total = acc.total;
            acc.total = 0L;
            acc.flushScheduled = false;
        }
        if (total <= 0L) return;

        Player player = plugin.getServer().getPlayer(uuid);
        if (player == null || !player.isOnline()) return;

        String line = "§e+§f" + total + " XP §7(§f" + branch.getDisplayName() + "§7)";
        Component message = legacy.deserialize(line);
        coordinator.post(player, ActionBarCoordinator.Priority.XP_GAIN, message, TTL_TICKS);
    }

    private static String bucketKey(UUID uuid, Branch branch) {
        return uuid + ":" + branch.name();
    }

    /** Tiny mutable holder; guarded by its own monitor. */
    private static final class Accumulator {
        long total;
        boolean flushScheduled;
    }
}
