package walhalla.mmo.guilds.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.sqlite.SQLiteConfig;
import walhalla.mmo.guilds.model.Guild;
import walhalla.mmo.guilds.model.GuildRole;
import walhalla.mmo.guilds.model.GuildTerritory;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * SQLite persistence for guilds and territories.
 * Tables: guilds, guild_members, guild_territories
 */
public class GuildDatabase {

    private static final int DEFAULT_POOL_SIZE = 8;

    private final HikariDataSource dataSource;
    private final Logger log;
    private final Object dbLock = new Object();

    public GuildDatabase(String dbPath, Logger log) throws SQLException {
        this.log = log;
        this.dataSource = createDataSource(dbPath);
        initSchema();
    }

    private HikariDataSource createDataSource(String dbPath) {
        SQLiteConfig sqlite = new SQLiteConfig();
        sqlite.setJournalMode(SQLiteConfig.JournalMode.WAL);
        sqlite.enforceForeignKeys(true);
        sqlite.setBusyTimeout(5_000);

        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("WalhallaGuildsPool");
        hikari.setJdbcUrl("jdbc:sqlite:" + new File(dbPath).getAbsolutePath());
        hikari.setDataSourceProperties(sqlite.toProperties());
        hikari.setMaximumPoolSize(DEFAULT_POOL_SIZE);
        hikari.setMinimumIdle(1);
        hikari.setConnectionTimeout(10_000);
        hikari.setValidationTimeout(5_000);
        hikari.setConnectionTestQuery("SELECT 1");
        return new HikariDataSource(hikari);
    }

    private Connection getConnection() throws SQLException {
        if (dataSource == null || dataSource.isClosed()) {
            throw new SQLException("Guild database pool is not initialized.");
        }
        return dataSource.getConnection();
    }

    private void initSchema() throws SQLException {
        try (Connection connection = getConnection();
             Statement st = connection.createStatement()) {
            st.execute("""
                CREATE TABLE IF NOT EXISTS guilds (
                    id            INTEGER PRIMARY KEY AUTOINCREMENT,
                    name          TEXT    NOT NULL UNIQUE,
                    leader_uuid   TEXT    NOT NULL,
                    bank_wcoin    INTEGER NOT NULL DEFAULT 0,
                    territory_id  TEXT
                )""");

            st.execute("""
                CREATE TABLE IF NOT EXISTS guild_members (
                    guild_id   INTEGER NOT NULL,
                    uuid       TEXT    NOT NULL,
                    role       TEXT    NOT NULL,
                    PRIMARY KEY (guild_id, uuid)
                )""");

            st.execute("""
                CREATE TABLE IF NOT EXISTS guild_territories (
                    id                   TEXT    PRIMARY KEY,
                    display_name         TEXT    NOT NULL,
                    owner_guild_id       INTEGER NOT NULL DEFAULT -1,
                    prime_time_hour      INTEGER NOT NULL DEFAULT -1,
                    prime_time_duration  INTEGER NOT NULL DEFAULT 60,
                    xp_bonus             REAL    NOT NULL DEFAULT 0.0,
                    wcoin_bonus          REAL    NOT NULL DEFAULT 0.0,
                    market_tax_reduction_bps INTEGER NOT NULL DEFAULT 0
                )""");

            ensureColumn(connection, "guild_territories", "xp_bonus", "REAL NOT NULL DEFAULT 0.0");
            ensureColumn(connection, "guild_territories", "wcoin_bonus", "REAL NOT NULL DEFAULT 0.0");
            ensureColumn(connection, "guild_territories", "market_tax_reduction_bps", "INTEGER NOT NULL DEFAULT 0");

            // issue #164 — guild progression columns
            ensureColumn(connection, "guilds", "guild_xp", "INTEGER NOT NULL DEFAULT 0");
            ensureColumn(connection, "guilds", "level", "INTEGER NOT NULL DEFAULT 1");
            ensureColumn(connection, "guild_members", "joined_at_ms", "INTEGER NOT NULL DEFAULT 0");
        }
    }

    private void ensureColumn(Connection connection, String table, String column, String definition) throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        } catch (SQLException e) {
            String msg = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
            if (!msg.contains("duplicate column") && !msg.contains("already exists")) {
                throw e;
            }
        }
    }

    /** Insert a new guild; returns generated ID or -1 on failure. */
    public int insertGuild(String name, UUID leaderUuid) {
        synchronized (dbLock) {
            String sql = "INSERT INTO guilds (name, leader_uuid) VALUES (?, ?)";
            try (Connection connection = getConnection();
                 PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, name);
                ps.setString(2, leaderUuid.toString());
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) return rs.getInt(1);
                }
            } catch (SQLException e) {
                log.warning("GuildDatabase insertGuild: " + e.getMessage());
            }
            return -1;
        }
    }

    public void saveGuild(Guild guild) {
        synchronized (dbLock) {
            String sql = """
                INSERT INTO guilds (id, name, leader_uuid, bank_wcoin, territory_id, guild_xp, level)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    name = excluded.name,
                    leader_uuid = excluded.leader_uuid,
                    bank_wcoin = excluded.bank_wcoin,
                    territory_id = excluded.territory_id,
                    guild_xp = excluded.guild_xp,
                    level = excluded.level
                """;
            try (Connection connection = getConnection()) {
                boolean previousAutoCommit = connection.getAutoCommit();
                connection.setAutoCommit(false);
                try {
                    try (PreparedStatement ps = connection.prepareStatement(sql)) {
                        ps.setInt(1, guild.getId());
                        ps.setString(2, guild.getName());
                        ps.setString(3, guild.getLeaderUuid().toString());
                        ps.setLong(4, guild.getBankWcoin());
                        ps.setString(5, guild.getTerritoryId());
                        ps.setLong(6, guild.getGuildXp());
                        ps.setInt(7, guild.getLevel());
                        ps.executeUpdate();
                    }

                    deleteMembersFor(connection, guild.getId());
                    String msql = "INSERT INTO guild_members (guild_id, uuid, role, joined_at_ms) VALUES (?, ?, ?, ?)";
                    try (PreparedStatement mp = connection.prepareStatement(msql)) {
                        for (Map.Entry<UUID, GuildRole> e : guild.getMembers().entrySet()) {
                            mp.setInt(1, guild.getId());
                            mp.setString(2, e.getKey().toString());
                            mp.setString(3, e.getValue().canonical().name());
                            mp.setLong(4, guild.getJoinedAt(e.getKey()));
                            mp.addBatch();
                        }
                        mp.executeBatch();
                    }

                    connection.commit();
                } catch (SQLException e) {
                    try {
                        connection.rollback();
                    } catch (SQLException rollbackError) {
                        e.addSuppressed(rollbackError);
                    }
                    log.warning("GuildDatabase saveGuild: " + e.getMessage());
                } finally {
                    try {
                        connection.setAutoCommit(previousAutoCommit);
                    } catch (SQLException e) {
                        log.warning("GuildDatabase saveGuild (restore autocommit): " + e.getMessage());
                    }
                }
            } catch (SQLException e) {
                log.warning("GuildDatabase saveGuild connection: " + e.getMessage());
            }
        }
    }

    public void deleteGuild(int guildId) {
        synchronized (dbLock) {
            try (Connection connection = getConnection()) {
                deleteMembersFor(connection, guildId);
                try (PreparedStatement ps = connection.prepareStatement("DELETE FROM guilds WHERE id = ?")) {
                    ps.setInt(1, guildId);
                    ps.executeUpdate();
                }
            } catch (SQLException e) {
                log.warning("GuildDatabase deleteGuild: " + e.getMessage());
            }
        }
    }

    private void deleteMembersFor(Connection connection, int guildId) {
        try (PreparedStatement ps = connection.prepareStatement("DELETE FROM guild_members WHERE guild_id = ?")) {
            ps.setInt(1, guildId);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("GuildDatabase deleteMembersFor: " + e.getMessage());
        }
    }

    /** Load all guilds with their members. */
    public List<Guild> loadAllGuilds() {
        synchronized (dbLock) {
            List<Guild> result = new ArrayList<>();
            Map<Integer, Guild> map = new LinkedHashMap<>();

            try (Connection connection = getConnection()) {
                try (Statement st = connection.createStatement();
                     ResultSet rs = st.executeQuery("SELECT * FROM guilds")) {
                    while (rs.next()) {
                        int id = rs.getInt("id");
                        String name = rs.getString("name");
                        UUID leader = UUID.fromString(rs.getString("leader_uuid"));
                        long bank = rs.getLong("bank_wcoin");
                        String terrId = rs.getString("territory_id");
                        long guildXp = rs.getLong("guild_xp");
                        int level = rs.getInt("level");

                        Guild g = new Guild(id, name, leader);
                        g.setBankWcoin(bank);
                        g.setTerritoryId(terrId);
                        g.setGuildXp(guildXp);
                        g.setLevel(level);
                        map.put(id, g);
                    }
                } catch (SQLException e) {
                    log.warning("GuildDatabase loadAllGuilds (guilds): " + e.getMessage());
                }

                try (Statement st = connection.createStatement();
                     ResultSet rs = st.executeQuery("SELECT * FROM guild_members")) {
                    while (rs.next()) {
                        int guildId = rs.getInt("guild_id");
                        UUID uuid = UUID.fromString(rs.getString("uuid"));
                        GuildRole role = GuildRole.fromStorage(rs.getString("role"));
                        long joinedAt = rs.getLong("joined_at_ms");
                        Guild g = map.get(guildId);
                        if (g != null) g.hydrateMember(uuid, role, joinedAt);
                    }
                } catch (SQLException e) {
                    log.warning("GuildDatabase loadAllGuilds (members): " + e.getMessage());
                }
            } catch (SQLException e) {
                log.warning("GuildDatabase loadAllGuilds connection: " + e.getMessage());
            }

            result.addAll(map.values());
            return result;
        }
    }

    public void saveTerritory(GuildTerritory t) {
        synchronized (dbLock) {
            String sql = """
                INSERT INTO guild_territories (
                    id, display_name, owner_guild_id, prime_time_hour, prime_time_duration,
                    xp_bonus, wcoin_bonus, market_tax_reduction_bps
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    display_name = excluded.display_name,
                    owner_guild_id = excluded.owner_guild_id,
                    prime_time_hour = excluded.prime_time_hour,
                    prime_time_duration = excluded.prime_time_duration,
                    xp_bonus = excluded.xp_bonus,
                    wcoin_bonus = excluded.wcoin_bonus,
                    market_tax_reduction_bps = excluded.market_tax_reduction_bps
                """;
            try (Connection connection = getConnection();
                 PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, t.getId());
                ps.setString(2, t.getDisplayName());
                ps.setInt(3, t.getOwnerGuildId());
                ps.setInt(4, t.getPrimeTimeHour());
                ps.setInt(5, t.getPrimeTimeDurationMin());
                ps.setDouble(6, t.getXpBonus());
                ps.setDouble(7, t.getWcoinBonus());
                ps.setInt(8, t.getMarketTaxReductionBps());
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("GuildDatabase saveTerritory: " + e.getMessage());
            }
        }
    }

    public List<GuildTerritory> loadAllTerritories() {
        synchronized (dbLock) {
            List<GuildTerritory> result = new ArrayList<>();
            try (Connection connection = getConnection();
                 Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery("SELECT * FROM guild_territories")) {
                while (rs.next()) {
                    GuildTerritory t = new GuildTerritory(rs.getString("id"), rs.getString("display_name"));
                    t.setOwnerGuildId(rs.getInt("owner_guild_id"));
                    t.setPrimeTimeHour(rs.getInt("prime_time_hour"));
                    t.setPrimeTimeDurationMin(rs.getInt("prime_time_duration"));
                    t.setXpBonus(rs.getDouble("xp_bonus"));
                    t.setWcoinBonus(rs.getDouble("wcoin_bonus"));
                    t.setMarketTaxReductionBps(rs.getInt("market_tax_reduction_bps"));
                    result.add(t);
                }
            } catch (SQLException e) {
                log.warning("GuildDatabase loadAllTerritories: " + e.getMessage());
            }
            return result;
        }
    }

    public void close() {
        synchronized (dbLock) {
            if (dataSource == null) {
                return;
            }
            try {
                dataSource.close();
            } catch (Exception e) {
                log.warning("GuildDatabase close: " + e.getMessage());
            }
        }
    }
}
