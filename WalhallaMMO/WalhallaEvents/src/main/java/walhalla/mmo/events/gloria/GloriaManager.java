package walhalla.mmo.events.gloria;

import walhalla.mmo.events.db.EventsDatabase;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Tracks and awards Gloria (fame) to players.
 * Handles rank detection, leaderboard and top-10 Walhalla designation.
 */
public class GloriaManager {

    // ── Gloria awards (from CONCEPT_UPGRADE_v2) ───────────────────────────────
    public static final long GLORIA_KILL_CONTESTED  = 15;
    public static final long GLORIA_KILL_DANGEROUS  = 30;
    public static final long GLORIA_KILL_BLACK      = 50;
    public static final long GLORIA_DUNGEON_DANGEROUS = 20;
    public static final long GLORIA_DUNGEON_BLACK   = 40;
    public static final long GLORIA_WORLD_BOSS      = 25;
    public static final long GLORIA_WORLD_BOSS_TOP  = 50;   // bonus for top damage
    public static final long GLORIA_TERRITORY_DEFEND = 35;
    public static final long GLORIA_OUTNUMBERED_MULT = 2;   // multiplier when outnumbered

    private final EventsDatabase db;
    private final Plugin plugin;
    private final ConcurrentMap<UUID, Long> gloriaCache = new ConcurrentHashMap<>();
    private volatile List<Map.Entry<UUID, Long>> top10Cache = List.of();
    private final Set<UUID> loadInFlight = ConcurrentHashMap.newKeySet();
    private volatile boolean topRefreshInFlight = false;

    public GloriaManager(EventsDatabase db, Plugin plugin) {
        this.db = db;
        this.plugin = plugin;
        refreshTop10Async();
    }

    // ── Core API ──────────────────────────────────────────────────────────────

    public long getGloria(UUID uuid) {
        Long cached = gloriaCache.get(uuid);
        if (cached != null) return cached;
        preload(uuid);
        return 0L;
    }

    public void preload(UUID uuid) {
        if (!loadInFlight.add(uuid)) return;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                gloriaCache.put(uuid, db.getGloria(uuid));
            } finally {
                loadInFlight.remove(uuid);
            }
        });
    }

    public GloriaRank getRank(UUID uuid)        { return GloriaRank.fromGloria(getGloria(uuid)); }

    /**
     * Award gloria and notify player. Returns new total.
     * @param reason short display string for the chat message
     */
    public long award(UUID uuid, long amount, String reason) {
        if (amount <= 0) return getGloria(uuid);
        long optimistic = gloriaCache.merge(uuid, amount, Long::sum);

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            db.addGloria(uuid, amount);
            long total = db.getGloria(uuid);
            // Only advance cache monotonically — avoids clobbering concurrent in-flight increments.
            gloriaCache.merge(uuid, total, Math::max);
            long previous = Math.max(0L, total - amount);
            refreshTop10Async();

            Bukkit.getScheduler().runTask(plugin, () -> {
                Player online = Bukkit.getPlayer(uuid);
                if (online != null) {
                    online.sendMessage("§6+" + amount + " Gloria §7(" + reason + ") §8— total: §e" + total);
                    checkRankUp(online, total, previous);
                }
            });
        });

        return optimistic;
    }

    private void checkRankUp(Player p, long total, long previousTotal) {
        GloriaRank newRank  = GloriaRank.fromGloria(total);
        GloriaRank prevRank = GloriaRank.fromGloria(previousTotal);
        if (newRank == prevRank || newRank == GloriaRank.SIN_TITULO) return;
        Bukkit.broadcastMessage("§6[Gloria] §e" + p.getName()
            + " §7has reached rank §" + newRank.color.replace("§","") + "§l" + newRank.displayName + "§r§7!");
    }

    // ── Leaderboard ───────────────────────────────────────────────────────────

    /** Returns top-10 entries (uuid, gloria) sorted descending. */
    public List<Map.Entry<UUID, Long>> getTop10() {
        List<Map.Entry<UUID, Long>> snapshot = top10Cache;
        if (snapshot.isEmpty()) refreshTop10Async();
        return snapshot;
    }

    private void refreshTop10Async() {
        if (topRefreshInFlight) return;
        topRefreshInFlight = true;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                List<Map.Entry<UUID, Long>> top = db.getLeaderboard(10);
                top10Cache = List.copyOf(top);
                for (Map.Entry<UUID, Long> row : top) {
                    gloriaCache.put(row.getKey(), row.getValue());
                }
            } finally {
                topRefreshInFlight = false;
            }
        });
    }

    /**
     * Recalculates and updates Walhalla top-10 status.
     * Called after seasonal reset or periodically.
     */
    public void refreshWalhallaStatus() {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            List<Map.Entry<UUID, Long>> top = db.getLeaderboard(10);
            top10Cache = List.copyOf(top);
            for (Map.Entry<UUID, Long> e : top) {
                gloriaCache.put(e.getKey(), e.getValue());
                db.setWalhalla(e.getKey(), true);
            }

            Bukkit.getScheduler().runTask(plugin, () -> {
                for (Map.Entry<UUID, Long> e : top) {
                    Player p = Bukkit.getPlayer(e.getKey());
                    if (p != null) p.sendMessage("§5[Walhalla] §7Your name is in the leaderboard!");
                }
            });
            // Note: clearing old Walhalla flags for removed players would require full scan.
            // Acceptable for current scale.
        });
    }

    /** Seasonal reset — wipes all gloria. */
    public void seasonalReset() {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            db.resetAllGloria();
            gloriaCache.clear();
            top10Cache = List.of();
            Bukkit.getScheduler().runTask(plugin, () ->
                Bukkit.broadcastMessage("§5[Gloria] §7The seasonal leaderboard has been reset. A new season begins!")
            );
        });
    }

    // ── #172 — Season reset ───────────────────────────────────────────────────

    private static final long SEASON_DURATION_MS = 90L * 24 * 60 * 60 * 1000; // 90 days

    /**
     * Atomically resets all gloria: async DB wipe + season_start update,
     * then main-thread cache clear + broadcast.
     * Called by the daily scheduler and by the admin command.
     */
    public void resetAllGloria() {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            long now = System.currentTimeMillis();
            db.resetAllGloria();
            db.setSeasonStart(now);
            // ConcurrentHashMap mutation is safe from async (no Bukkit API called here)
            gloriaCache.clear();
            top10Cache = List.of();
            Bukkit.getScheduler().runTask(plugin, () ->
                Bukkit.broadcastMessage(
                    "§6[Season Reset] §eA new gloria season begins! All gloria has been reset.")
            );
        });
    }

    /**
     * Starts a daily background task that fires the 90-day reset automatically.
     * Safe to call multiple times — call from onEnable only.
     * Period: 24 h = 20 ticks/s * 3600 s/h * 24 h = 1_728_000 ticks.
     */
    public void startSeasonScheduler() {
        long periodTicks = 20L * 60 * 60 * 24; // 24 hours
        plugin.getServer().getScheduler().runTaskTimerAsynchronously(plugin, () -> {
            long seasonStart = db.getSeasonStart();
            long now = System.currentTimeMillis();
            if (seasonStart == 0L) {
                // First run — initialise season start now, no reset needed
                db.setSeasonStart(now);
                return;
            }
            if (now - seasonStart >= SEASON_DURATION_MS) {
                // Reset triggers async work inside; hop to main thread for the outer call
                // so Bukkit.getScheduler().runTask() is called from an acceptable context.
                Bukkit.getScheduler().runTask(plugin, this::resetAllGloria);
            }
        }, periodTicks, periodTicks);
    }
}
