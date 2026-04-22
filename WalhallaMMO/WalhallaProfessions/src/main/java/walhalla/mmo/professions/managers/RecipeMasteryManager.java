package walhalla.mmo.professions.managers;

import org.bukkit.plugin.Plugin;

import java.io.File;
import java.sql.*;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

/**
 * Tracks per-player, per-recipe mastery (0–100).
 *
 * <p>Each successful craft increments mastery by 1 (capped at 100).
 * Bonuses kick in at mastery ≥ 50 (+1 bonus output per craft) and
 * mastery ≥ 100 (+2 bonus output + -10 % WCRAFT cost).</p>
 *
 * <p>Cache is updated synchronously; DB writes are flushed asynchronously.</p>
 */
public final class RecipeMasteryManager {

    public static final int MAX_MASTERY = 100;

    /**
     * Returns the number of bonus outputs to award for this mastery level.
     * Every 50 mastery levels adds +1 bonus output.
     */
    public static int bonusOutput(int mastery) {
        return mastery / 50; // 0→0, 50-99→1, 100→2
    }

    /**
     * Returns the WCRAFT cost multiplier (0.0–1.0) for this mastery level.
     * At mastery 100 → 0.90 (10 % off).
     */
    public static double costMultiplier(int mastery) {
        return 1.0 - Math.min(mastery, MAX_MASTERY) * 0.001; // up to −10 %
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    private final Plugin plugin;
    private final Logger log;
    private Connection connection;
    /** Guards the connection against concurrent async writes. */
    private final Object dbLock = new Object();
    /** "uuid:recipeId" → mastery */
    private final Map<String, Integer> cache = new ConcurrentHashMap<>();
    /** "uuid:recipeId" → mastery — dirty values pending DB flush */
    private final Map<String, Integer> dirty = new ConcurrentHashMap<>();
    /** Coalesces multiple increments into one debounced async flush. */
    private final AtomicBoolean flushScheduled = new AtomicBoolean(false);
    private volatile boolean closed = false;

    public RecipeMasteryManager(File dataFolder, Plugin plugin) throws SQLException {
        this.plugin = plugin;
        this.log = plugin.getLogger();
        dataFolder.mkdirs();
        connection = DriverManager.getConnection(
            "jdbc:sqlite:" + new File(dataFolder, "recipe_mastery.db").getAbsolutePath());
        try (var st = connection.createStatement()) { st.execute("PRAGMA journal_mode=WAL"); }
        try (var st = connection.createStatement()) {
            st.execute("""
                CREATE TABLE IF NOT EXISTS recipe_mastery (
                    uuid       TEXT NOT NULL,
                    recipe_id  TEXT NOT NULL,
                    mastery    INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (uuid, recipe_id)
                )""");
        }
        loadAll();
    }

    private void loadAll() {
        try (ResultSet rs = connection.createStatement()
                .executeQuery("SELECT uuid, recipe_id, mastery FROM recipe_mastery")) {
            while (rs.next()) {
                cache.put(rs.getString("uuid") + ":" + rs.getString("recipe_id"),
                    rs.getInt("mastery"));
            }
        } catch (SQLException e) {
            log.warning("RecipeMasteryManager loadAll: " + e.getMessage());
        }
    }

    /** Returns the current mastery (0–100) for this player/recipe pair. */
    public int getMastery(UUID uuid, String recipeId) {
        return cache.getOrDefault(uuid + ":" + recipeId, 0);
    }

    /**
     * Increments mastery by 1 (capped at MAX_MASTERY).
     * Cache is updated immediately; DB write is async.
     *
     * @return the new mastery value
     */
    public int incrementMastery(UUID uuid, String recipeId) {
        String key = uuid + ":" + recipeId;
        int next = cache.merge(key, 1, (old, delta) -> Math.min(old + delta, MAX_MASTERY));
        dirty.put(key, next);
        scheduleFlush();
        return next;
    }

    /** Debounces async flushes — coalesces bursts of increments into a single batch every ~5s. */
    private void scheduleFlush() {
        if (closed) return;
        if (dirty.isEmpty()) return;
        if (!flushScheduled.compareAndSet(false, true)) return;
        plugin.getServer().getScheduler().runTaskLaterAsynchronously(plugin, () -> {
            flushScheduled.set(false);
            flushNow();
        }, 100L);
    }

    /** Writes dirty entries to SQLite under dbLock; keeps entries dirty on failure for retry. */
    private void flushNow() {
        if (closed) return;
        Map<String, Integer> snapshot = new java.util.HashMap<>();
        for (Map.Entry<String, Integer> entry : dirty.entrySet()) {
            snapshot.put(entry.getKey(), entry.getValue());
        }
        if (snapshot.isEmpty()) return;

        synchronized (dbLock) {
            if (closed || connection == null) return;
            String sql = "INSERT OR REPLACE INTO recipe_mastery (uuid, recipe_id, mastery) VALUES (?, ?, ?)";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                for (Map.Entry<String, Integer> entry : snapshot.entrySet()) {
                    String[] parts = entry.getKey().split(":", 2);
                    if (parts.length < 2) continue;
                    ps.setString(1, parts[0]);
                    ps.setString(2, parts[1]);
                    ps.setInt(3, entry.getValue());
                    ps.addBatch();
                }
                ps.executeBatch();
                // Only remove entries whose value hasn't been superseded by a newer increment.
                for (Map.Entry<String, Integer> entry : snapshot.entrySet()) {
                    dirty.remove(entry.getKey(), entry.getValue());
                }
            } catch (SQLException e) {
                log.warning("RecipeMasteryManager flush: " + e.getMessage());
                // Entries stay in `dirty`; next scheduleFlush() will retry.
            }
        }
    }

    public void close() {
        closed = true;
        synchronized (dbLock) {
            if (connection == null) return;
            Map<String, Integer> snapshot = new java.util.HashMap<>(dirty);
            dirty.clear();
            if (!snapshot.isEmpty()) {
                String sql = "INSERT OR REPLACE INTO recipe_mastery (uuid, recipe_id, mastery) VALUES (?, ?, ?)";
                try (PreparedStatement ps = connection.prepareStatement(sql)) {
                    for (Map.Entry<String, Integer> entry : snapshot.entrySet()) {
                        String[] parts = entry.getKey().split(":", 2);
                        if (parts.length < 2) continue;
                        ps.setString(1, parts[0]);
                        ps.setString(2, parts[1]);
                        ps.setInt(3, entry.getValue());
                        ps.addBatch();
                    }
                    ps.executeBatch();
                } catch (SQLException e) {
                    log.warning("RecipeMasteryManager close flush: " + e.getMessage());
                }
            }
            try { connection.close(); } catch (SQLException ignored) {}
            connection = null;
        }
    }
}
