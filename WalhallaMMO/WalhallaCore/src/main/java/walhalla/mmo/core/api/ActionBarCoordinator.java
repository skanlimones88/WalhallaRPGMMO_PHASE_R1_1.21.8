package walhalla.mmo.core.api;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Single-owner ActionBar coordinator — prevents multiple modules from stomping each other.
 *
 * Usage (from any module):
 * <pre>
 *   WalhallaAPI.get().getActionBar().post(
 *       player.getUniqueId(),
 *       ActionBarCoordinator.Priority.COMBAT,
 *       "§c-42 dmg",
 *       60   // TTL in ticks
 *   );
 * </pre>
 *
 * On every tick the coordinator sends the highest-priority non-expired entry to each player.
 * Entries expire after their TTL and are silently discarded.
 */
public class ActionBarCoordinator {

    // ── Priority constants (higher = more urgent) ──────────────────────────────

    public static final class Priority {
        public static final int COMBAT   = 100;  // damage / kill feed
        public static final int SPELL    =  80;  // skill cast feedback
        public static final int ZONE     =  50;  // zone entry / encounter
        public static final int PROGRESS =  30;  // XP / WCOIN gain
        public static final int STATUS   =  10;  // passive status (mana regen, etc.)
        private Priority() {}
    }

    // ── Internal ───────────────────────────────────────────────────────────────

    private record Entry(int priority, long expiresAt, Component text) {}

    /** UUID → (priority → entry).  Multiple priorities can coexist; highest wins. */
    private final Map<UUID, Map<Integer, Entry>> slots = new ConcurrentHashMap<>();

    private final LegacyComponentSerializer legacy =
        LegacyComponentSerializer.legacySection();

    public ActionBarCoordinator(Plugin plugin) {
        // Send on every tick (1 tick = 50 ms; ActionBar stays visible for ~3 s between sends)
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    // ── Public API ─────────────────────────────────────────────────────────────

    /**
     * Post a message for a player. Overwrites any existing entry at the same priority bucket.
     *
     * @param uuid     target player UUID
     * @param priority one of {@link Priority} constants (or any int — higher wins)
     * @param message  legacy-color-code string (§-codes)
     * @param ttlTicks how many ticks before the entry expires
     */
    public void post(UUID uuid, int priority, String message, int ttlTicks) {
        post(uuid, priority, legacy.deserialize(message), ttlTicks);
    }

    /** Component overload. */
    public void post(UUID uuid, int priority, Component message, int ttlTicks) {
        long now = Bukkit.getCurrentTick();
        slots.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>())
             .put(priority, new Entry(priority, now + ttlTicks, message));
    }

    /** Remove all entries for a player (call on quit). */
    public void clear(UUID uuid) {
        slots.remove(uuid);
    }

    // ── Internal tick ──────────────────────────────────────────────────────────

    private void tick() {
        long now = Bukkit.getCurrentTick();

        for (Map.Entry<UUID, Map<Integer, Entry>> playerEntry : slots.entrySet()) {
            UUID uuid = playerEntry.getKey();
            Map<Integer, Entry> playerSlots = playerEntry.getValue();

            // Purge expired entries
            playerSlots.values().removeIf(e -> e.expiresAt() <= now);

            if (playerSlots.isEmpty()) {
                slots.remove(uuid);
                continue;
            }

            // Find highest-priority entry
            Entry best = null;
            for (Entry e : playerSlots.values()) {
                if (best == null || e.priority() > best.priority()) {
                    best = e;
                }
            }

            Player player = Bukkit.getPlayer(uuid);
            if (player != null && best != null) {
                player.sendActionBar(best.text());
            }
        }
    }
}
