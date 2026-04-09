package walhalla.mmo.guilds.db;

import walhalla.mmo.guilds.model.Guild;
import walhalla.mmo.guilds.model.GuildRole;
import walhalla.mmo.guilds.model.GuildTerritory;

import java.sql.*;
import java.util.*;
import java.util.logging.Logger;

/**
 * SQLite persistence for guilds and territories.
 * Tables: guilds, guild_members, guild_territories
 */
public class GuildDatabase {

    private final Connection connection;
    private final Logger log;

    public GuildDatabase(String dbPath, Logger log) throws SQLException {
        this.log = log;
        connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath);
        try (var _s = connection.createStatement()) { _s.execute("PRAGMA journal_mode=WAL"); }
        initSchema();
    }

    // ── Schema ────────────────────────────────────────────────────────────────

    private void initSchema() throws SQLException {
        try (Statement st = connection.createStatement()) {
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
        }
        ensureColumn("guild_territories", "xp_bonus", "REAL NOT NULL DEFAULT 0.0");
        ensureColumn("guild_territories", "wcoin_bonus", "REAL NOT NULL DEFAULT 0.0");
        ensureColumn("guild_territories", "market_tax_reduction_bps", "INTEGER NOT NULL DEFAULT 0");
    }

    private void ensureColumn(String table, String column, String definition) throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        } catch (SQLException e) {
            String msg = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
            if (!msg.contains("duplicate column") && !msg.contains("already exists")) {
                throw e;
            }
        }
    }

    // ── Guild CRUD ────────────────────────────────────────────────────────────

    /** Insert a new guild; returns generated ID or -1 on failure. */
    public int insertGuild(String name, UUID leaderUuid) {
        String sql = "INSERT INTO guilds (name, leader_uuid) VALUES (?, ?)";
        try (PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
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

    public void saveGuild(Guild guild) {
        String sql = """
            INSERT INTO guilds (id, name, leader_uuid, bank_wcoin, territory_id)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET
                name = excluded.name,
                leader_uuid = excluded.leader_uuid,
                bank_wcoin = excluded.bank_wcoin,
                territory_id = excluded.territory_id
            """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, guild.getId());
            ps.setString(2, guild.getName());
            ps.setString(3, guild.getLeaderUuid().toString());
            ps.setLong(4, guild.getBankWcoin());
            ps.setString(5, guild.getTerritoryId());
            ps.executeUpdate();

            // Rewrite members
            deleteMembersFor(guild.getId());
            String msql = "INSERT INTO guild_members (guild_id, uuid, role) VALUES (?, ?, ?)";
            try (PreparedStatement mp = connection.prepareStatement(msql)) {
                for (Map.Entry<UUID, GuildRole> e : guild.getMembers().entrySet()) {
                    mp.setInt(1, guild.getId());
                    mp.setString(2, e.getKey().toString());
                    mp.setString(3, e.getValue().name());
                    mp.addBatch();
                }
                mp.executeBatch();
            }
        } catch (SQLException e) {
            log.warning("GuildDatabase saveGuild: " + e.getMessage());
        }
    }

    public void deleteGuild(int guildId) {
        deleteMembersFor(guildId);
        try (PreparedStatement ps = connection.prepareStatement("DELETE FROM guilds WHERE id = ?")) {
            ps.setInt(1, guildId);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("GuildDatabase deleteGuild: " + e.getMessage());
        }
    }

    private void deleteMembersFor(int guildId) {
        try (PreparedStatement ps = connection.prepareStatement("DELETE FROM guild_members WHERE guild_id = ?")) {
            ps.setInt(1, guildId);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("GuildDatabase deleteMembersFor: " + e.getMessage());
        }
    }

    /** Load all guilds with their members. */
    public List<Guild> loadAllGuilds() {
        List<Guild> result = new ArrayList<>();
        // Load guilds
        Map<Integer, Guild> map = new LinkedHashMap<>();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM guilds")) {
            while (rs.next()) {
                int id = rs.getInt("id");
                String name = rs.getString("name");
                UUID leader = UUID.fromString(rs.getString("leader_uuid"));
                long bank = rs.getLong("bank_wcoin");
                String terrId = rs.getString("territory_id");

                Guild g = new Guild(id, name, leader);
                g.setBankWcoin(bank);
                g.setTerritoryId(terrId);
                map.put(id, g);
            }
        } catch (SQLException e) {
            log.warning("GuildDatabase loadAllGuilds (guilds): " + e.getMessage());
        }

        // Load members
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM guild_members")) {
            while (rs.next()) {
                int guildId = rs.getInt("guild_id");
                UUID uuid = UUID.fromString(rs.getString("uuid"));
                GuildRole role = GuildRole.valueOf(rs.getString("role"));
                Guild g = map.get(guildId);
                if (g != null) g.addMember(uuid, role);
            }
        } catch (SQLException e) {
            log.warning("GuildDatabase loadAllGuilds (members): " + e.getMessage());
        }

        result.addAll(map.values());
        return result;
    }

    // ── Territory CRUD ────────────────────────────────────────────────────────

    public void saveTerritory(GuildTerritory t) {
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
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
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

    public List<GuildTerritory> loadAllTerritories() {
        List<GuildTerritory> result = new ArrayList<>();
        try (Statement st = connection.createStatement();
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

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    public void close() {
        try { connection.close(); } catch (SQLException ignored) {}
    }
}
