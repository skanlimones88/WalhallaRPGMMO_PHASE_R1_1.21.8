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

    /** Identifies which SQL dialect is in use for upsert/autoincrement differences. */
    public enum DbDialect { SQLITE, MYSQL }

    private final Logger log;
    private final File dbFile;
    private HikariDataSource dataSource;
    private DbDialect dialect = DbDialect.SQLITE;

    @FunctionalInterface
    private interface TransactionWork<T> {
        T execute(Connection connection) throws SQLException;
    }

    public DatabaseManager(File dataFolder, Logger log) {
        this.log = log;
        this.dbFile = new File(dataFolder, "walhalla.db");
    }

    /** Returns the active dialect (for testing or optional runtime queries). */
    public DbDialect getDialect() { return dialect; }

    // ── SQLite ────────────────────────────────────────────────────────────────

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
        dialect = DbDialect.SQLITE;

        try (Connection connection = getConnection()) {
            createTables(connection);
        }

        log.info("[WalhallaCore] Database connected (SQLite): " + dbFile.getName());
    }

    // ── MySQL ─────────────────────────────────────────────────────────────────

    /**
     * Connects to a MySQL/MariaDB server.
     *
     * @param host     hostname or IP (e.g. "127.0.0.1")
     * @param port     port (default 3306)
     * @param database schema name
     * @param user     database user
     * @param password database password
     */
    public synchronized void connectMySQL(String host, int port, String database,
                                          String user, String password) throws SQLException {
        if (dataSource != null && !dataSource.isClosed()) {
            return;
        }

        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("WalhallaCorePool");
        hikari.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + database
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
            + "&characterEncoding=UTF-8&autoReconnect=true");
        hikari.setUsername(user);
        hikari.setPassword(password);
        hikari.setMaximumPoolSize(DEFAULT_POOL_SIZE);
        hikari.setMinimumIdle(2);
        hikari.setConnectionTimeout(10_000);
        hikari.setValidationTimeout(5_000);
        hikari.setConnectionTestQuery("SELECT 1");
        hikari.addDataSourceProperty("cachePrepStmts", "true");
        hikari.addDataSourceProperty("prepStmtCacheSize", "250");
        hikari.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");

        dataSource = new HikariDataSource(hikari);
        dialect = DbDialect.MYSQL;

        try (Connection connection = getConnection()) {
            createTables(connection);
        }

        log.info("[WalhallaCore] Database connected (MySQL): " + host + ":" + port + "/" + database);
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
        // wcoin_ledger auto-increment differs between dialects
        String autoInc = dialect == DbDialect.MYSQL ? "BIGINT AUTO_INCREMENT PRIMARY KEY"
                                                     : "INTEGER PRIMARY KEY AUTOINCREMENT";
        // MySQL needs ENGINE=InnoDB for FK support
        String tblSuffix = dialect == DbDialect.MYSQL ? " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4" : "";

        try (Statement stmt = connection.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS players ("
                + "uuid TEXT NOT NULL,"
                + "name TEXT NOT NULL,"
                + "wcoin BIGINT NOT NULL DEFAULT 0,"
                + "wcraft BIGINT NOT NULL DEFAULT 0,"
                + "current_mana INTEGER NOT NULL DEFAULT -1,"
                + "mana_updated_at BIGINT NOT NULL DEFAULT 0,"
                + "onboarding_complete INTEGER NOT NULL DEFAULT 0,"
                + "prestige_level INTEGER NOT NULL DEFAULT 0,"
                + "PRIMARY KEY (uuid)"
                + ")" + tblSuffix);
            stmt.execute("CREATE TABLE IF NOT EXISTS player_branches ("
                + "uuid TEXT NOT NULL,"
                + "branch TEXT NOT NULL,"
                + "xp BIGINT NOT NULL DEFAULT 0,"
                + "PRIMARY KEY (uuid, branch),"
                + "FOREIGN KEY (uuid) REFERENCES players(uuid) ON DELETE CASCADE"
                + ")" + tblSuffix);
            stmt.execute("CREATE TABLE IF NOT EXISTS weapon_affinity ("
                + "uuid TEXT NOT NULL,"
                + "weapon_key TEXT NOT NULL,"
                + "points INTEGER NOT NULL DEFAULT 0,"
                + "PRIMARY KEY (uuid, weapon_key),"
                + "FOREIGN KEY (uuid) REFERENCES players(uuid) ON DELETE CASCADE"
                + ")" + tblSuffix);
            stmt.execute("CREATE TABLE IF NOT EXISTS player_skill_xp ("
                + "uuid TEXT NOT NULL,"
                + "skill_id TEXT NOT NULL,"
                + "xp INTEGER NOT NULL DEFAULT 0,"
                + "PRIMARY KEY (uuid, skill_id)"
                + ")" + tblSuffix);
            stmt.execute("CREATE TABLE IF NOT EXISTS wcoin_ledger ("
                + "id " + autoInc + ","
                + "player_uuid TEXT NOT NULL,"
                + "player_name TEXT,"
                + "amount BIGINT NOT NULL,"
                + "reason TEXT NOT NULL,"
                + "timestamp BIGINT NOT NULL"
                + ")" + tblSuffix);
            // CREATE INDEX IF NOT EXISTS is not standard MySQL syntax; use a no-op on dup
            try {
                stmt.execute("CREATE INDEX idx_wcoin_ledger_uuid_ts ON wcoin_ledger(player_uuid, timestamp)");
            } catch (SQLException ignored) {
                // Index already exists
            }
        }
        // Additive migrations — safe on both dialects
        ensureColumn(connection, "players", "current_mana", "INTEGER NOT NULL DEFAULT -1");
        ensureColumn(connection, "players", "mana_updated_at", "BIGINT NOT NULL DEFAULT 0");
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

    private <T> T runInTransaction(TransactionWork<T> work) throws SQLException {
        try (Connection connection = getConnection()) {
            boolean previousAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                T result = work.execute(connection);
                connection.commit();
                return result;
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

    public PlayerProfile loadProfile(UUID uuid, String name) throws SQLException {
        PlayerProfile profile = new PlayerProfile(uuid, name);

        runInTransaction(connection -> {
            boolean firstJoinCandidate;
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
                        firstJoinCandidate = false;
                    } else {
                        firstJoinCandidate = true;
                    }
                }
            }

            if (firstJoinCandidate) {
                boolean actuallyInserted = insertPlayer(connection, uuid, name, FIRST_JOIN_BONUS_WCOIN);
                if (actuallyInserted) {
                    profile.setWcoin(FIRST_JOIN_BONUS_WCOIN);
                    profile.setFirstJoin(true);
                } else {
                    // Row pre-existed (race with another source). Re-read to get canonical values.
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
                            }
                        }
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

            return null;
        });

        profile.markClean();
        return profile;
    }

    /**
     * Inserts the player row and first-join ledger entry only if the row was actually
     * created. Returns true when a new row was inserted (i.e. genuine first join).
     */
    private boolean insertPlayer(Connection connection, UUID uuid, String name, long initialWcoin) throws SQLException {
        String sql = (dialect == DbDialect.MYSQL)
            ? "INSERT IGNORE INTO players (uuid, name, wcoin, wcraft, current_mana, mana_updated_at, onboarding_complete, prestige_level) VALUES (?, ?, ?, 0, -1, 0, 0, 0)"
            : "INSERT OR IGNORE INTO players (uuid, name, wcoin, wcraft, current_mana, mana_updated_at, onboarding_complete, prestige_level) VALUES (?, ?, ?, 0, -1, 0, 0, 0)";
        int rows;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.setLong(3, Math.max(0L, initialWcoin));
            rows = ps.executeUpdate();
        }
        if (rows <= 0) {
            // Row pre-existed — do NOT credit welcome bonus again.
            return false;
        }
        if (initialWcoin > 0L) {
            insertWcoinLedger(connection, uuid, name, initialWcoin, "first_join_bonus", System.currentTimeMillis());
        }
        return true;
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

    /** Builds a dialect-appropriate upsert SQL from a shared base and two suffix options. */
    private String upsertSql(String base, String sqliteSuffix, String mysqlSuffix) {
        return base + (dialect == DbDialect.MYSQL ? mysqlSuffix : sqliteSuffix);
    }

    public void saveProfile(PlayerProfile profile) throws SQLException {
        String uuid = profile.getUuid().toString();

        // Consistent snapshot of branch XP — avoids CME / torn reads during async save.
        Map<Branch, Long> branchXpSnapshot = profile.snapshotBranchXP();

        runInTransaction(connection -> {
            String playersSql = upsertSql(
                "INSERT INTO players (uuid, name, wcoin, wcraft, current_mana, mana_updated_at, onboarding_complete, prestige_level) VALUES (?, ?, ?, ?, ?, ?, ?, ?) ",
                "ON CONFLICT(uuid) DO UPDATE SET name=excluded.name, wcoin=excluded.wcoin, wcraft=excluded.wcraft, current_mana=excluded.current_mana, mana_updated_at=excluded.mana_updated_at, onboarding_complete=excluded.onboarding_complete, prestige_level=excluded.prestige_level",
                "ON DUPLICATE KEY UPDATE name=VALUES(name), wcoin=VALUES(wcoin), wcraft=VALUES(wcraft), current_mana=VALUES(current_mana), mana_updated_at=VALUES(mana_updated_at), onboarding_complete=VALUES(onboarding_complete), prestige_level=VALUES(prestige_level)");
            try (PreparedStatement ps = connection.prepareStatement(playersSql)) {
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

            String branchesSql = upsertSql(
                "INSERT INTO player_branches (uuid, branch, xp) VALUES (?, ?, ?) ",
                "ON CONFLICT(uuid, branch) DO UPDATE SET xp=excluded.xp",
                "ON DUPLICATE KEY UPDATE xp=VALUES(xp)");
            for (Map.Entry<Branch, Long> entry : branchXpSnapshot.entrySet()) {
                try (PreparedStatement ps = connection.prepareStatement(branchesSql)) {
                    ps.setString(1, uuid);
                    ps.setString(2, entry.getKey().name());
                    ps.setLong(3, entry.getValue() == null ? 0L : entry.getValue());
                    ps.executeUpdate();
                }
            }

            String affinitySql = upsertSql(
                "INSERT INTO weapon_affinity (uuid, weapon_key, points) VALUES (?, ?, ?) ",
                "ON CONFLICT(uuid, weapon_key) DO UPDATE SET points=excluded.points",
                "ON DUPLICATE KEY UPDATE points=VALUES(points)");
            for (Map.Entry<String, Integer> entry : profile.getAllWeaponAffinity().entrySet()) {
                try (PreparedStatement ps = connection.prepareStatement(affinitySql)) {
                    ps.setString(1, uuid);
                    ps.setString(2, entry.getKey());
                    ps.setInt(3, entry.getValue());
                    ps.executeUpdate();
                }
            }

            String skillSql = upsertSql(
                "INSERT INTO player_skill_xp (uuid, skill_id, xp) VALUES (?, ?, ?) ",
                "ON CONFLICT(uuid, skill_id) DO UPDATE SET xp=excluded.xp",
                "ON DUPLICATE KEY UPDATE xp=VALUES(xp)");
            for (Map.Entry<String, Integer> entry : profile.getSkillXPMap().entrySet()) {
                try (PreparedStatement ps = connection.prepareStatement(skillSql)) {
                    ps.setString(1, uuid);
                    ps.setString(2, entry.getKey());
                    ps.setInt(3, entry.getValue());
                    ps.executeUpdate();
                }
            }
            return null;
        });
        profile.markClean();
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