package walhalla.mmo.core.persistence;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.sqlite.SQLiteConfig;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

public class DatabaseManager {

    private static final int DEFAULT_POOL_SIZE = 10;
    private static final long FIRST_JOIN_BONUS_WCOIN = 100L;

    private final Logger log;
    private final File dbFile;
    private HikariDataSource dataSource;

    public DatabaseManager(File dataFolder, Logger log) {
        this.log = log;
        this.dbFile = new File(dataFolder, "walhalla.db");
    }

    public synchronized void connect() throws SQLException {
        if (dataSource != null && !dataSource.isClosed()) {
            return;
        }

        SQLiteConfig sqlite = new SQLiteConfig();
        sqlite.setJournalMode(SQLiteConfig.JournalMode.WAL);
        sqlite.enforceForeignKeys(true);
        sqlite.setBusyTimeout(5_000);

        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("WalhallaCorePool");
        hikari.setJdbcUrl("jdbc:sqlite:" + dbFile.getAbsolutePath());
        hikari.setDataSourceProperties(sqlite.toProperties());
        hikari.setMaximumPoolSize(DEFAULT_POOL_SIZE);
        hikari.setMinimumIdle(1);
        hikari.setConnectionTimeout(10_000);
        hikari.setValidationTimeout(5_000);
        hikari.setConnectionTestQuery("SELECT 1");

        dataSource = new HikariDataSource(hikari);

        try (Connection connection = getConnection()) {
            createTables(connection);
        }

        log.info("[WalhallaCore] Database connected with pool: " + dbFile.getName());
    }

    public synchronized void disconnect() {
        if (dataSource == null) {
            return;
        }
        try {
            dataSource.close();
        } catch (Exception e) {
            log.warning("[WalhallaCore] Error closing database pool: " + e.getMessage());
        } finally {
            dataSource = null;
        }
    }

    private Connection getConnection() throws SQLException {
        if (dataSource == null || dataSource.isClosed()) {
            throw new SQLException("Database pool is not initialized.");
        }
        return dataSource.getConnection();
    }

    private void createTables(Connection connection) throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS players (
                    uuid TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    wcoin INTEGER NOT NULL DEFAULT 0,
                    wcraft INTEGER NOT NULL DEFAULT 0,
                    current_mana INTEGER NOT NULL DEFAULT -1,
                    mana_updated_at INTEGER NOT NULL DEFAULT 0,
                    onboarding_complete INTEGER NOT NULL DEFAULT 0,
                    prestige_level INTEGER NOT NULL DEFAULT 0
                )
            """);
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS player_branches (
                    uuid TEXT NOT NULL,
                    branch TEXT NOT NULL,
                    xp INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (uuid, branch),
                    FOREIGN KEY (uuid) REFERENCES players(uuid) ON DELETE CASCADE
                )
            """);
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS weapon_affinity (
                    uuid TEXT NOT NULL,
                    weapon_key TEXT NOT NULL,
                    points INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (uuid, weapon_key),
                    FOREIGN KEY (uuid) REFERENCES players(uuid) ON DELETE CASCADE
                )
            """);
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS player_skill_xp (
                    uuid TEXT NOT NULL,
                    skill_id TEXT NOT NULL,
                    xp INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (uuid, skill_id)
                )
            """);
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS wcoin_ledger (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    player_uuid TEXT NOT NULL,
                    player_name TEXT,
                    amount INTEGER NOT NULL,
                    reason TEXT NOT NULL,
                    timestamp INTEGER NOT NULL
                )
            """);
            stmt.execute("""
                CREATE INDEX IF NOT EXISTS idx_wcoin_ledger_uuid_ts
                ON wcoin_ledger(player_uuid, timestamp)
            """);
        }
        ensureColumn(connection, "players", "current_mana", "INTEGER NOT NULL DEFAULT -1");
        ensureColumn(connection, "players", "mana_updated_at", "INTEGER NOT NULL DEFAULT 0");
        ensureColumn(connection, "players", "onboarding_complete", "INTEGER NOT NULL DEFAULT 0");
        ensureColumn(connection, "players", "prestige_level", "INTEGER NOT NULL DEFAULT 0");
    }

    private void ensureColumn(Connection connection, String table, String column, String definition) throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        } catch (SQLException e) {
            String msg = e.getMessage() == null ? "" : e.getMessage().toLowerCase();
            if (!msg.contains("duplicate column") && !msg.contains("already exists")) {
                throw e;
            }
        }
    }

    public PlayerProfile loadProfile(UUID uuid, String name) throws SQLException {
        PlayerProfile profile = new PlayerProfile(uuid, name);

        try (Connection connection = getConnection()) {
            boolean previousAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT wcoin, wcraft, current_mana, mana_updated_at, onboarding_complete, prestige_level FROM players WHERE uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            profile.setWcoin(rs.getLong("wcoin"));
                            profile.setWcraft(rs.getLong("wcraft"));
                            profile.loadManaSnapshot(rs.getInt("current_mana"), rs.getLong("mana_updated_at"));
                            profile.setOnboardingComplete(rs.getInt("onboarding_complete") == 1);
                            profile.setPrestigeLevel(rs.getInt("prestige_level"));
                        } else {
                            insertPlayer(connection, uuid, name, FIRST_JOIN_BONUS_WCOIN);
                            profile.setWcoin(FIRST_JOIN_BONUS_WCOIN);
                            profile.setFirstJoin(true);
                        }
                    }
                }

                try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT branch, xp FROM player_branches WHERE uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            try {
                                Branch branch = Branch.valueOf(rs.getString("branch"));
                                profile.loadBranch(branch, rs.getLong("xp"));
                            } catch (IllegalArgumentException e) {
                                log.warning("[WalhallaCore] Unknown branch in DB for " + uuid + ": " + rs.getString("branch"));
                            }
                        }
                    }
                }

                try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT weapon_key, points FROM weapon_affinity WHERE uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            profile.loadWeaponAffinity(rs.getString("weapon_key"), rs.getInt("points"));
                        }
                    }
                }

                try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT skill_id, xp FROM player_skill_xp WHERE uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    Map<String, Integer> skillXPMap = new HashMap<>();
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            skillXPMap.put(rs.getString("skill_id"), rs.getInt("xp"));
                        }
                    }
                    if (!skillXPMap.isEmpty()) {
                        profile.loadSkillXP(skillXPMap);
                    }
                }

                connection.commit();
            } catch (SQLException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            } finally {
                connection.setAutoCommit(previousAutoCommit);
            }
        }

        profile.markClean();
        return profile;
    }

    private void insertPlayer(Connection connection, UUID uuid, String name, long initialWcoin) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
            "INSERT OR IGNORE INTO players (uuid, name, wcoin, wcraft, current_mana, mana_updated_at, onboarding_complete, prestige_level) VALUES (?, ?, ?, 0, -1, 0, 0, 0)")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.setLong(3, Math.max(0L, initialWcoin));
            ps.executeUpdate();
        }
        if (initialWcoin > 0L) {
            insertWcoinLedger(connection, uuid, name, initialWcoin, "first_join_bonus", System.currentTimeMillis());
        }
    }

    private void insertWcoinLedger(Connection connection, UUID uuid, String name, long amount, String reason, long timestamp)
            throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
            "INSERT INTO wcoin_ledger (player_uuid, player_name, amount, reason, timestamp) VALUES (?, ?, ?, ?, ?)")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.setLong(3, amount);
            ps.setString(4, reason);
            ps.setLong(5, timestamp);
            ps.executeUpdate();
        }
    }

    public void saveProfile(PlayerProfile profile) throws SQLException {
        String uuid = profile.getUuid().toString();

        try (Connection connection = getConnection()) {
            boolean previousAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO players (uuid, name, wcoin, wcraft, current_mana, mana_updated_at, onboarding_complete, prestige_level) VALUES (?, ?, ?, ?, ?, ?, ?, ?) " +
                    "ON CONFLICT(uuid) DO UPDATE SET name=excluded.name, wcoin=excluded.wcoin, wcraft=excluded.wcraft, current_mana=excluded.current_mana, mana_updated_at=excluded.mana_updated_at, onboarding_complete=excluded.onboarding_complete, prestige_level=excluded.prestige_level")) {
                    ps.setString(1, uuid);
                    ps.setString(2, profile.getPlayerName());
                    ps.setLong(3, profile.getWcoin());
                    ps.setLong(4, profile.getWcraft());
                    ps.setInt(5, profile.getCurrentMana());
                    ps.setLong(6, profile.getManaUpdatedAt());
                    ps.setInt(7, profile.isOnboardingComplete() ? 1 : 0);
                    ps.setInt(8, profile.getPrestigeLevel());
                    ps.executeUpdate();
                }

                for (Branch branch : profile.getBranches()) {
                    try (PreparedStatement ps = connection.prepareStatement(
                        "INSERT INTO player_branches (uuid, branch, xp) VALUES (?, ?, ?) " +
                        "ON CONFLICT(uuid, branch) DO UPDATE SET xp=excluded.xp")) {
                        ps.setString(1, uuid);
                        ps.setString(2, branch.name());
                        ps.setLong(3, profile.getBranchXP(branch));
                        ps.executeUpdate();
                    }
                }

                for (Map.Entry<String, Integer> entry : profile.getAllWeaponAffinity().entrySet()) {
                    try (PreparedStatement ps = connection.prepareStatement(
                        "INSERT INTO weapon_affinity (uuid, weapon_key, points) VALUES (?, ?, ?) " +
                        "ON CONFLICT(uuid, weapon_key) DO UPDATE SET points=excluded.points")) {
                        ps.setString(1, uuid);
                        ps.setString(2, entry.getKey());
                        ps.setInt(3, entry.getValue());
                        ps.executeUpdate();
                    }
                }

                for (Map.Entry<String, Integer> entry : profile.getSkillXPMap().entrySet()) {
                    try (PreparedStatement ps = connection.prepareStatement(
                        "INSERT INTO player_skill_xp (uuid, skill_id, xp) VALUES (?, ?, ?) " +
                        "ON CONFLICT(uuid, skill_id) DO UPDATE SET xp=excluded.xp")) {
                        ps.setString(1, uuid);
                        ps.setString(2, entry.getKey());
                        ps.setInt(3, entry.getValue());
                        ps.executeUpdate();
                    }
                }

                connection.commit();
                profile.markClean();
            } catch (SQLException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            } finally {
                connection.setAutoCommit(previousAutoCommit);
            }
        }
    }

    public void appendWcoinLedger(UUID playerUuid, String playerName, long amount, String reason, long timestamp) throws SQLException {
        try (Connection connection = getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "INSERT INTO wcoin_ledger (player_uuid, player_name, amount, reason, timestamp) VALUES (?, ?, ?, ?, ?)")) {
            ps.setString(1, playerUuid.toString());
            ps.setString(2, playerName);
            ps.setLong(3, amount);
            ps.setString(4, reason);
            ps.setLong(5, timestamp);
            ps.executeUpdate();
        }
    }

    public List<WcoinLedgerEntry> getRecentWcoinLedger(UUID playerUuid, int limit) throws SQLException {
        int boundedLimit = Math.max(1, Math.min(limit, 100));
        List<WcoinLedgerEntry> result = new ArrayList<>();
        try (Connection connection = getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "SELECT id, player_uuid, player_name, amount, reason, timestamp " +
                     "FROM wcoin_ledger WHERE player_uuid = ? ORDER BY id DESC LIMIT ?")) {
            ps.setString(1, playerUuid.toString());
            ps.setInt(2, boundedLimit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String uuidRaw = rs.getString("player_uuid");
                    UUID uuid;
                    try {
                        uuid = UUID.fromString(uuidRaw);
                    } catch (IllegalArgumentException e) {
                        continue;
                    }
                    result.add(new WcoinLedgerEntry(
                        rs.getLong("id"),
                        uuid,
                        rs.getString("player_name"),
                        rs.getLong("amount"),
                        rs.getString("reason"),
                        rs.getLong("timestamp")
                    ));
                }
            }
        }
        return result;
    }

    public record WcoinLedgerEntry(
        long id,
        UUID playerUuid,
        String playerName,
        long amount,
        String reason,
        long timestamp
    ) {}
}
