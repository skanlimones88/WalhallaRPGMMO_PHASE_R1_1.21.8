package walhalla.mmo.dungeons.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.sqlite.SQLiteConfig;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * SQLite persistence for dungeon tokens and weekly clear tracking.
 * Tables: dungeon_tokens, weekly_clears
 */
public class DungeonDatabase {

    private static final int DEFAULT_POOL_SIZE = 4;

    private final Logger log;
    private final Object dbLock = new Object();
    private final HikariDataSource dataSource;

    public DungeonDatabase(String dbPath, Logger log) throws SQLException {
        this.log = log;

        SQLiteConfig sqlite = new SQLiteConfig();
        sqlite.setJournalMode(SQLiteConfig.JournalMode.WAL);
        sqlite.enforceForeignKeys(true);
        sqlite.setBusyTimeout(5_000);

        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("WalhallaDungeonsPool");
        hikari.setJdbcUrl("jdbc:sqlite:" + dbPath);
        hikari.setDataSourceProperties(sqlite.toProperties());
        hikari.setMaximumPoolSize(DEFAULT_POOL_SIZE);
        hikari.setMinimumIdle(1);
        hikari.setConnectionTimeout(10_000);
        hikari.setValidationTimeout(5_000);
        hikari.setConnectionTestQuery("SELECT 1");

        this.dataSource = new HikariDataSource(hikari);
        initSchema();
    }

    private Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    private void initSchema() throws SQLException {
        try (Connection connection = getConnection();
             Statement st = connection.createStatement()) {
            st.execute("""
                CREATE TABLE IF NOT EXISTS dungeon_tokens (
                    uuid   TEXT    PRIMARY KEY,
                    tokens INTEGER NOT NULL DEFAULT 0
                )""");

            st.execute("""
                CREATE TABLE IF NOT EXISTS weekly_clears (
                    uuid        TEXT NOT NULL,
                    dungeon_id  TEXT NOT NULL,
                    week_key    TEXT NOT NULL,
                    PRIMARY KEY (uuid, dungeon_id, week_key)
                )""");
        }
    }

    public long getTokens(UUID uuid) {
        synchronized (dbLock) {
            try (Connection connection = getConnection();
                 PreparedStatement ps = connection.prepareStatement(
                     "SELECT tokens FROM dungeon_tokens WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getLong("tokens") : 0;
                }
            } catch (SQLException e) {
                log.warning("DungeonDatabase getTokens: " + e.getMessage());
                return 0;
            }
        }
    }

    public void addTokens(UUID uuid, long amount) {
        synchronized (dbLock) {
            String sql = """
                INSERT INTO dungeon_tokens (uuid, tokens) VALUES (?, ?)
                ON CONFLICT(uuid) DO UPDATE SET tokens = tokens + excluded.tokens
                """;
            try (Connection connection = getConnection();
                 PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setLong(2, amount);
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("DungeonDatabase addTokens: " + e.getMessage());
            }
        }
    }

    public boolean spendTokens(UUID uuid, long amount) {
        synchronized (dbLock) {
            try (Connection connection = getConnection();
                 PreparedStatement ps = connection.prepareStatement(
                     "UPDATE dungeon_tokens SET tokens = tokens - ? WHERE uuid = ? AND tokens >= ?")) {
                ps.setLong(1, amount);
                ps.setString(2, uuid.toString());
                ps.setLong(3, amount);
                return ps.executeUpdate() > 0;
            } catch (SQLException e) {
                log.warning("DungeonDatabase spendTokens: " + e.getMessage());
                return false;
            }
        }
    }

    /** Returns true if this is the first clear this week; records it. */
    public boolean recordWeeklyClear(UUID uuid, String dungeonId) {
        synchronized (dbLock) {
            String weekKey = currentWeekKey();
            String check = "SELECT 1 FROM weekly_clears WHERE uuid=? AND dungeon_id=? AND week_key=?";
            try (Connection connection = getConnection();
                 PreparedStatement ps = connection.prepareStatement(check)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, dungeonId);
                ps.setString(3, weekKey);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return false;
                    }
                }
            } catch (SQLException e) {
                log.warning("DungeonDatabase recordWeeklyClear check: " + e.getMessage());
                return false;
            }

            String insert = "INSERT OR IGNORE INTO weekly_clears (uuid, dungeon_id, week_key) VALUES (?,?,?)";
            try (Connection connection = getConnection();
                 PreparedStatement ps = connection.prepareStatement(insert)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, dungeonId);
                ps.setString(3, weekKey);
                return ps.executeUpdate() > 0;
            } catch (SQLException e) {
                log.warning("DungeonDatabase recordWeeklyClear insert: " + e.getMessage());
                return false;
            }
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
        synchronized (dbLock) {
            try {
                dataSource.close();
            } catch (Exception ignored) {
            }
        }
    }
}
