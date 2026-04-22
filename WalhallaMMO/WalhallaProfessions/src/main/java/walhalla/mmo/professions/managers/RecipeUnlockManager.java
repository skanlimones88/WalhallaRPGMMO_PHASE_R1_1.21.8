package walhalla.mmo.professions.managers;

import org.bukkit.plugin.Plugin;

import java.io.File;
import java.sql.*;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

/**
 * Tracks recipe unlocks per player via SQLite.
 * Cache is updated synchronously; DB writes are async.
 */
public final class RecipeUnlockManager {

    private final Plugin plugin;
    private final Logger log;
    private Connection connection;
    private final Object dbLock = new Object();
    /** "uuid:recipeId" → true (unlocked) */
    private final Map<String, Boolean> cache = new ConcurrentHashMap<>();
    private final Map<String, Boolean> dirty = new ConcurrentHashMap<>();
    private final AtomicBoolean flushScheduled = new AtomicBoolean(false);
    private volatile boolean closed = false;

    public RecipeUnlockManager(File dataFolder, Plugin plugin) throws SQLException {
        this.plugin = plugin;
        this.log = plugin.getLogger();
        dataFolder.mkdirs();
        connection = DriverManager.getConnection(
            "jdbc:sqlite:" + new File(dataFolder, "recipe_unlocks.db").getAbsolutePath());
        try (var st = connection.createStatement()) { st.execute("PRAGMA journal_mode=WAL"); }
        try (var st = connection.createStatement()) {
            st.execute("""
                CREATE TABLE IF NOT EXISTS recipe_unlocks (
                    uuid       TEXT NOT NULL,
                    recipe_id  TEXT NOT NULL,
                    unlocked   INTEGER NOT NULL DEFAULT 1,
                    PRIMARY KEY (uuid, recipe_id)
                )""");
        }
        loadAll();
    }

    private void loadAll() {
        try (ResultSet rs = connection.createStatement()
                .executeQuery("SELECT uuid, recipe_id FROM recipe_unlocks WHERE unlocked = 1")) {
            while (rs.next()) {
                cache.put(rs.getString("uuid") + ":" + rs.getString("recipe_id"), true);
            }
        } catch (SQLException e) {
            log.warning("RecipeUnlockManager loadAll: " + e.getMessage());
        }
    }

    /** Returns true if this player has unlocked the recipe. */
    public boolean hasUnlocked(UUID uuid, String recipeId) {
        return cache.getOrDefault(uuid + ":" + recipeId, false);
    }

    /** Marks a recipe as unlocked for a player. */
    public void unlock(UUID uuid, String recipeId) {
        String key = uuid + ":" + recipeId;
        cache.put(key, true);
        dirty.put(key, true);
        scheduleFlush();
    }

    private void scheduleFlush() {
        if (closed) return;
        if (dirty.isEmpty()) return;
        if (!flushScheduled.compareAndSet(false, true)) return;
        plugin.getServer().getScheduler().runTaskLaterAsynchronously(plugin, () -> {
            flushScheduled.set(false);
            flushNow();
        }, 100L);
    }

    private void flushNow() {
        if (closed) return;
        Map<String, Boolean> snapshot = new java.util.HashMap<>();
        for (Map.Entry<String, Boolean> entry : dirty.entrySet()) {
            snapshot.put(entry.getKey(), entry.getValue());
        }
        if (snapshot.isEmpty()) return;

        synchronized (dbLock) {
            if (closed || connection == null) return;
            String sql = "INSERT OR REPLACE INTO recipe_unlocks (uuid, recipe_id, unlocked) VALUES (?, ?, 1)";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                for (Map.Entry<String, Boolean> entry : snapshot.entrySet()) {
                    String[] parts = entry.getKey().split(":", 2);
                    if (parts.length < 2) continue;
                    ps.setString(1, parts[0]);
                    ps.setString(2, parts[1]);
                    ps.addBatch();
                }
                ps.executeBatch();
                for (Map.Entry<String, Boolean> entry : snapshot.entrySet()) {
                    dirty.remove(entry.getKey(), entry.getValue());
                }
            } catch (SQLException e) {
                log.warning("RecipeUnlockManager flush: " + e.getMessage());
            }
        }
    }

    public void close() {
        closed = true;
        synchronized (dbLock) {
            if (connection == null) return;
            Map<String, Boolean> snapshot = new java.util.HashMap<>(dirty);
            dirty.clear();
            if (!snapshot.isEmpty()) {
                String sql = "INSERT OR REPLACE INTO recipe_unlocks (uuid, recipe_id, unlocked) VALUES (?, ?, 1)";
                try (PreparedStatement ps = connection.prepareStatement(sql)) {
                    for (Map.Entry<String, Boolean> entry : snapshot.entrySet()) {
                        String[] parts = entry.getKey().split(":", 2);
                        if (parts.length < 2) continue;
                        ps.setString(1, parts[0]);
                        ps.setString(2, parts[1]);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                } catch (SQLException e) {
                    log.warning("RecipeUnlockManager close flush: " + e.getMessage());
                }
            }
            try { connection.close(); } catch (SQLException ignored) {}
            connection = null;
        }
    }
}
