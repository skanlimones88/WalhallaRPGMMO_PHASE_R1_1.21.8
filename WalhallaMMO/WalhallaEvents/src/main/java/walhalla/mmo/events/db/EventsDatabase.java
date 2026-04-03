package walhalla.mmo.events.db;

import java.sql.*;
import java.util.*;
import java.util.logging.Logger;

/**
 * SQLite persistence for gloria (fame) and daily objectives.
 * Tables: gloria, daily_objectives
 */
public class EventsDatabase {

    private final Connection connection;
    private final Logger log;
    private final Object dbLock = new Object();

    public EventsDatabase(String dbPath, Logger log) throws SQLException {
        this.log = log;
        connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath);
        try (var _s = connection.createStatement()) { _s.execute("PRAGMA journal_mode=WAL"); }
        initSchema();
    }

    private void initSchema() throws SQLException {
        try (Statement st = connection.createStatement()) {
            st.execute("""
                CREATE TABLE IF NOT EXISTS gloria (
                    uuid       TEXT    PRIMARY KEY,
                    amount     INTEGER NOT NULL DEFAULT 0,
                    is_walhalla INTEGER NOT NULL DEFAULT 0
                )""");

            // Daily objectives: one row per player per date
            st.execute("""
                CREATE TABLE IF NOT EXISTS daily_objectives (
                    uuid          TEXT NOT NULL,
                    date          TEXT NOT NULL,
                    objective_type TEXT NOT NULL,
                    target        INTEGER NOT NULL DEFAULT 1,
                    progress      INTEGER NOT NULL DEFAULT 0,
                    claimed       INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (uuid, date)
                )""");
        }
    }

    // ── Gloria ────────────────────────────────────────────────────────────────

    public long getGloria(UUID uuid) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT amount FROM gloria WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                ResultSet rs = ps.executeQuery();
                return rs.next() ? rs.getLong("amount") : 0;
            } catch (SQLException e) {
                log.warning("EventsDB getGloria: " + e.getMessage());
                return 0;
            }
        }
    }

    public void addGloria(UUID uuid, long amount) {
        String sql = """
            INSERT INTO gloria (uuid, amount) VALUES (?, ?)
            ON CONFLICT(uuid) DO UPDATE SET amount = amount + excluded.amount
            """;
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setLong(2, amount);
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("EventsDB addGloria: " + e.getMessage());
            }
        }
    }

    /** Returns top-N players ordered by gloria desc. Result: List of [uuid, amount] */
    public List<Map.Entry<UUID, Long>> getLeaderboard(int limit) {
        synchronized (dbLock) {
            List<Map.Entry<UUID, Long>> list = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT uuid, amount FROM gloria ORDER BY amount DESC LIMIT ?")) {
                ps.setInt(1, limit);
                ResultSet rs = ps.executeQuery();
                while (rs.next()) {
                    UUID uuid = UUID.fromString(rs.getString("uuid"));
                    list.add(Map.entry(uuid, rs.getLong("amount")));
                }
            } catch (SQLException e) {
                log.warning("EventsDB getLeaderboard: " + e.getMessage());
            }
            return list;
        }
    }

    public void setWalhalla(UUID uuid, boolean value) {
        String sql = """
            INSERT INTO gloria (uuid, amount, is_walhalla) VALUES (?, 0, ?)
            ON CONFLICT(uuid) DO UPDATE SET is_walhalla = excluded.is_walhalla
            """;
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setInt(2, value ? 1 : 0);
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("EventsDB setWalhalla: " + e.getMessage());
            }
        }
    }

    /** Zero out all gloria and walhalla flags (seasonal reset). */
    public void resetAllGloria() {
        synchronized (dbLock) {
            try (Statement st = connection.createStatement()) {
                st.execute("UPDATE gloria SET amount = 0, is_walhalla = 0");
            } catch (SQLException e) {
                log.warning("EventsDB resetAllGloria: " + e.getMessage());
            }
        }
    }

    // ── Daily Objectives ──────────────────────────────────────────────────────

    public record DailyRecord(String objectiveType, int target, int progress, boolean claimed) {}

    public DailyRecord getDailyRecord(UUID uuid, String dateKey) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT * FROM daily_objectives WHERE uuid = ? AND date = ?")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, dateKey);
                ResultSet rs = ps.executeQuery();
                if (rs.next()) {
                    return new DailyRecord(
                        rs.getString("objective_type"),
                        rs.getInt("target"),
                        rs.getInt("progress"),
                        rs.getInt("claimed") == 1
                    );
                }
            } catch (SQLException e) {
                log.warning("EventsDB getDailyRecord: " + e.getMessage());
            }
            return null;
        }
    }

    public void insertDailyRecord(UUID uuid, String dateKey, String type, int target) {
        String sql = "INSERT OR IGNORE INTO daily_objectives (uuid, date, objective_type, target) VALUES (?,?,?,?)";
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, dateKey);
                ps.setString(3, type);
                ps.setInt(4, target);
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("EventsDB insertDailyRecord: " + e.getMessage());
            }
        }
    }

    public void updateDailyProgress(UUID uuid, String dateKey, int progress) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                    "UPDATE daily_objectives SET progress = ? WHERE uuid = ? AND date = ?")) {
                ps.setInt(1, progress);
                ps.setString(2, uuid.toString());
                ps.setString(3, dateKey);
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("EventsDB updateDailyProgress: " + e.getMessage());
            }
        }
    }

    public void claimDaily(UUID uuid, String dateKey) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                    "UPDATE daily_objectives SET claimed = 1 WHERE uuid = ? AND date = ?")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, dateKey);
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("EventsDB claimDaily: " + e.getMessage());
            }
        }
    }

    public void close() {
        synchronized (dbLock) {
            try { connection.close(); } catch (SQLException ignored) {}
        }
    }
}
