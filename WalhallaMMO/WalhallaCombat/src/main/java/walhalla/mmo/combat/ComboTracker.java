package walhalla.mmo.combat;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks consecutive hit combos per player.
 * Resets on taking damage or after 5 seconds without a hit.
 */
public class ComboTracker implements Listener {

    private static final long   COMBO_TIMEOUT_MS = 5_000L;
    private static final int[]    COMBO_TIERS  = {5, 10, 20};
    private static final double[] COMBO_BONUS  = {0.08, 0.18, 0.30};

    private record ComboData(int count, long lastHitMs) {}

    private final Map<UUID, ComboData> combos = new ConcurrentHashMap<>();

    public ComboTracker(Plugin plugin) {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    /** Record a hit — returns the new combo count. */
    public int recordHit(UUID playerId) {
        long now = System.currentTimeMillis();
        ComboData updated = combos.compute(playerId, (_k, prev) -> {
            int newCount = (prev == null || now - prev.lastHitMs() > COMBO_TIMEOUT_MS)
                ? 1
                : prev.count() + 1;
            return new ComboData(newCount, now);
        });
        return updated.count();
    }

    public int getCombo(UUID playerId) {
        ComboData data = combos.get(playerId);
        if (data == null) return 0;
        return System.currentTimeMillis() - data.lastHitMs() > COMBO_TIMEOUT_MS ? 0 : data.count();
    }

    /** Returns the damage multiplier for the given combo count (e.g. 1.08 at x5). */
    public double getMultiplier(int combo) {
        for (int i = COMBO_TIERS.length - 1; i >= 0; i--)
            if (combo >= COMBO_TIERS[i]) return 1.0 + COMBO_BONUS[i];
        return 1.0;
    }

    /** Whether this combo count is a milestone that deserves a visual pop. */
    public boolean isMilestone(int combo) {
        for (int tier : COMBO_TIERS)
            if (combo == tier) return true;
        return false;
    }

    /** Reset the combo when the player takes a hit. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerHurt(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player p)
            combos.remove(p.getUniqueId());
    }

    /** Evict per-player state on disconnect so the map cannot grow unbounded. */
    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        combos.remove(event.getPlayer().getUniqueId());
    }
}
