package walhalla.mmo.visuals.hud;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Central action-bar surface for WalhallaVisuals.
 *
 * <p>Every visual subsystem (combat feedback, casts, XP gain, zone transitions,
 * level-up, passive HUD) funnels its action-bar output through {@link #post}. A
 * single main-thread {@link BukkitTask} running every tick picks the highest-
 * priority non-expired entry per online player and emits it via
 * {@link Player#sendActionBar(Component)}. Idle HUD only wins when nothing
 * more urgent is active.</p>
 *
 * <h3>Ordering rules</h3>
 * <ul>
 *   <li>Higher {@link Priority#weight()} wins.</li>
 *   <li>On ties, the newest {@code post()} wins (token-based, monotonic).</li>
 *   <li>Older entries at the same priority are discarded the next tick.</li>
 *   <li>Expired entries (where {@code now >= expiresAt}) are dropped.</li>
 * </ul>
 *
 * <h3>Thread model</h3>
 * All writes happen from event listeners on the main thread. The inner maps use
 * {@link ConcurrentHashMap} so an occasional sync-from-async caller cannot corrupt
 * state; the ticker always reads and emits from the main thread.
 */
public final class ActionBarCoordinator {

    // ─────────────────────────────────────────────────────────────────────────
    // Tunable defaults — no config file wired yet. A later agent replaces
    // these constants with values read from {@code visuals.yml}.
    // ─────────────────────────────────────────────────────────────────────────

    /** Coordinator ticker cadence in server ticks. */
    private static final long TICK_PERIOD = 1L;

    /** Initial delay before the coordinator's first tick (in server ticks). */
    private static final long TICK_INITIAL_DELAY = 1L;

    // ─────────────────────────────────────────────────────────────────────────
    // Priority ladder — higher weight wins. On ties the newest post wins.
    // ─────────────────────────────────────────────────────────────────────────

    /** Source of an action-bar message. Higher {@link #weight()} wins. */
    public enum Priority {
        LEVEL_UP(100),
        CAST(80),
        COMBAT(60),
        XP_GAIN(50),
        ZONE(40),
        SYSTEM(20),
        IDLE(10);

        private final int weight;

        Priority(int weight) {
            this.weight = weight;
        }

        public int weight() {
            return weight;
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Internal state
    // ─────────────────────────────────────────────────────────────────────────

    /** Per-player, per-priority currently-posted entry. */
    private final Map<UUID, Map<Priority, Entry>> entries = new ConcurrentHashMap<>();

    /** Monotonic counter: newer tokens win ties, older tokens are discarded. */
    private final AtomicLong tokenSource = new AtomicLong();

    private final Plugin plugin;
    private BukkitTask task;

    public ActionBarCoordinator(Plugin plugin) {
        this.plugin = plugin;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Lifecycle
    // ─────────────────────────────────────────────────────────────────────────

    /** Start the repeating ticker on the main thread. Safe to call once. */
    public void start() {
        if (task != null) return;
        task = plugin.getServer().getScheduler()
                .runTaskTimer(plugin, this::tick, TICK_INITIAL_DELAY, TICK_PERIOD);
    }

    /** Stop the ticker and drop all pending entries. Safe to call multiple times. */
    public void shutdown() {
        if (task != null) {
            try { task.cancel(); } catch (IllegalStateException ignored) { }
            task = null;
        }
        entries.clear();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Public API
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Post a message for a player at the given priority.
     *
     * <p>The message becomes a candidate for this player's next tick render. If a
     * higher-priority slot is currently active it will be rendered instead; the
     * lower-priority entry stays queued until the higher one expires.</p>
     *
     * <p>Callers must invoke from the main thread. The returned token can be
     * ignored; it's exposed for future cancellation APIs.</p>
     *
     * @param player   target player (must be online)
     * @param priority logical source
     * @param message  rendered component
     * @param ttlTicks time-to-live in server ticks (clamped to a minimum of 1)
     * @return the monotonic token assigned to this entry
     */
    public long post(Player player, Priority priority, Component message, int ttlTicks) {
        if (player == null || priority == null || message == null) return -1L;
        int ttl = Math.max(1, ttlTicks);
        long now = Bukkit.getCurrentTick();
        long token = tokenSource.incrementAndGet();

        Map<Priority, Entry> perPriority = entries.computeIfAbsent(
                player.getUniqueId(), k -> new ConcurrentHashMap<>());
        perPriority.put(priority, new Entry(message, now + ttl, token));
        return token;
    }

    /** Drop every pending entry for a player at the given priority. */
    public void cancel(Player player, Priority priority) {
        if (player == null || priority == null) return;
        Map<Priority, Entry> perPriority = entries.get(player.getUniqueId());
        if (perPriority != null) {
            perPriority.remove(priority);
        }
    }

    /** Drop every pending entry for a player (call on quit). */
    public void clear(UUID uuid) {
        if (uuid == null) return;
        entries.remove(uuid);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Ticker — main thread only
    // ─────────────────────────────────────────────────────────────────────────

    private void tick() {
        long now = Bukkit.getCurrentTick();

        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            Map<Priority, Entry> perPriority = entries.get(uuid);
            if (perPriority == null || perPriority.isEmpty()) continue;

            Priority bestPriority = null;
            Entry bestEntry = null;

            for (Map.Entry<Priority, Entry> slot : perPriority.entrySet()) {
                Entry e = slot.getValue();
                if (now >= e.expiresAt) {
                    perPriority.remove(slot.getKey());
                    continue;
                }
                Priority p = slot.getKey();
                if (bestEntry == null
                        || p.weight() > bestPriority.weight()
                        || (p.weight() == bestPriority.weight() && e.token > bestEntry.token)) {
                    bestPriority = p;
                    bestEntry = e;
                }
            }

            if (perPriority.isEmpty()) {
                entries.remove(uuid);
            }

            if (bestEntry != null) {
                player.sendActionBar(bestEntry.message);
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Immutable record for a single slot.
    // ─────────────────────────────────────────────────────────────────────────

    private record Entry(Component message, long expiresAt, long token) { }
}
