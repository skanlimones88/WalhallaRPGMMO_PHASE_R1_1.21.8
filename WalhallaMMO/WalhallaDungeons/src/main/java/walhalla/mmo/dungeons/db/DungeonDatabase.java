package walhalla.mmo.dungeons.db;

import java.sql.*;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * SQLite persistence for dungeon tokens and weekly clear tracking.
 * Tables: dungeon_tokens, weekly_clears
 */
public class DungeonDatabase {

    private final Connection connection;
    private final Logger log;

    public DungeonDatabase(String dbPath, Logger log) throws SQLException {
        this.log = log;
        connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath);
        try (var _s = connection.createStatement()) { _s.execute("PRAGMA journal_mode=WAL"); }
        initSchema();
    }

    private void initSchema() throws SQLException {
        try (Statement st = connection.createStatement()) {
            // Accumulated dungeon tokens (spendable currency)
            st.execute("""
                CREATE TABLE IF NOT EXISTS dungeon_tokens (
                    uuid   TEXT    PRIMARY KEY,
                    tokens INTEGER NOT NULL DEFAULT 0
                )""");

            // Track first clear per dungeon_id per ISO week (YYYY-WW)
            st.execute("""
                CREATE TABLE IF NOT EXISTS weekly_clears (
                    uuid        TEXT NOT NULL,
                    dungeon_id  TEXT NOT NULL,
                    week_key    TEXT NOT NULL,
                    PRIMARY KEY (uuid, dungeon_id, week_key)
                )""");
        }
    }

    // ── Tokens ────────────────────────────────────────────────────────────────

    public long getTokens(UUID uuid) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT tokens FROM dungeon_tokens WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            ResultSet rs = ps.executeQuery();
            return rs.next() ? rs.getLong("tokens") : 0;
        } catch (SQLException e) {
            log.warning("DungeonDatabase getTokens: " + e.getMessage());
            return 0;
        }
    }

    public void addTokens(UUID uuid, long amount) {
        String sql = """
            INSERT INTO dungeon_tokens (uuid, tokens) VALUES (?, ?)
            ON CONFLICT(uuid) DO UPDATE SET tokens = tokens + excluded.tokens
            """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setLong(2, amount);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("DungeonDatabase addTokens: " + e.getMessage());
        }
    }

    public boolean spendTokens(UUID uuid, long amount) {
        long current = getTokens(uuid);
        if (current < amount) return false;
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE dungeon_tokens SET tokens = tokens - ? WHERE uuid = ?")) {
            ps.setLong(1, amount);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            log.warning("DungeonDatabase spendTokens: " + e.getMessage());
            return false;
        }
    }

    // ── Weekly clears ─────────────────────────────────────────────────────────

    /** Returns true if this is the first clear this week; records it. */
    public boolean recordWeeklyClear(UUID uuid, String dungeonId) {
        String weekKey = currentWeekKey();
        String check = "SELECT 1 FROM weekly_clears WHERE uuid=? AND dungeon_id=? AND week_key=?";
        try (PreparedStatement ps = connection.prepareStatement(check)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, dungeonId);
            ps.setString(3, weekKey);
            if (ps.executeQuery().next()) return false; // already cleared this week
        } catch (SQLException e) {
            log.warning("DungeonDatabase recordWeeklyClear check: " + e.getMessage());
            return false;
        }
        String insert = "INSERT OR IGNORE INTO weekly_clears (uuid, dungeon_id, week_key) VALUES (?,?,?)";
        try (PreparedStatement ps = connection.prepareStatement(insert)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, dungeonId);
            ps.setString(3, weekKey);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            log.warning("DungeonDatabase recordWeeklyClear insert: " + e.getMessage());
            return false;
        }
    }

    /** ISO week key: YYYY-WW */
    private String currentWeekKey() {
        java.time.LocalDate today = java.time.LocalDate.now();
        java.time.temporal.WeekFields wf = java.time.temporal.WeekFields.ISO;
        int year = today.get(wf.weekBasedYear());
        int week = today.get(wf.weekOfWeekBasedYear());
        return year + "-" + String.format("%02d", week);
    }

    public void close() {
        try { connection.close(); } catch (SQLException ignored) {}
    }
}
