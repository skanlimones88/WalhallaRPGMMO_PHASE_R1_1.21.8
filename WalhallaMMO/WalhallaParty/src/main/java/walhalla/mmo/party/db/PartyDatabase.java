package walhalla.mmo.party.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.sqlite.SQLiteConfig;
import walhalla.mmo.party.model.Party;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * SQLite persistence for parties.
 * Tables: parties, party_members (with ON DELETE CASCADE)
 *
 * <p>Thread-safe: all public methods are guarded by {@code dbLock}.
 * Never calls Bukkit API — safe to invoke from async threads.
 */
public class PartyDatabase {

    private static final int DEFAULT_POOL_SIZE = 4;

    private final HikariDataSource dataSource;
    private final Logger log;
    private final Object dbLock = new Object();

    public record PartySnapshot(UUID partyId, UUID leader, Map<UUID, Boolean> members) {}

    public PartyDatabase(String dbPath, Logger log) throws SQLException {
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
        hikari.setPoolName("WalhallaPartyPool");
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
            throw new SQLException("Party database pool is not initialized.");
        }
        return dataSource.getConnection();
    }

    private void initSchema() throws SQLException {
        try (Connection connection = getConnection();
             Statement st = connection.createStatement()) {
            st.execute("""
                CREATE TABLE IF NOT EXISTS parties (
                    party_id     TEXT PRIMARY KEY,
                    leader_uuid  TEXT NOT NULL
                )""");

            st.execute("""
                CREATE TABLE IF NOT EXISTS party_members (
                    party_id     TEXT NOT NULL,
                    member_uuid  TEXT NOT NULL,
                    party_chat   INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (party_id, member_uuid),
                    FOREIGN KEY (party_id) REFERENCES parties(party_id) ON DELETE CASCADE
                )""");
        }
    }

    /**
     * Persist a party snapshot. Uses INSERT OR REPLACE on parties, then
     * rewrites all members in a single transaction.
     */
    public void saveParty(PartySnapshot snap) {
        synchronized (dbLock) {
            String partySql = """
                INSERT INTO parties (party_id, leader_uuid)
                VALUES (?, ?)
                ON CONFLICT(party_id) DO UPDATE SET leader_uuid = excluded.leader_uuid
                """;
            try (Connection connection = getConnection()) {
                boolean previousAutoCommit = connection.getAutoCommit();
                connection.setAutoCommit(false);
                try {
                    try (PreparedStatement ps = connection.prepareStatement(partySql)) {
                        ps.setString(1, snap.partyId().toString());
                        ps.setString(2, snap.leader().toString());
                        ps.executeUpdate();
                    }

                    try (PreparedStatement del = connection.prepareStatement(
                            "DELETE FROM party_members WHERE party_id = ?")) {
                        del.setString(1, snap.partyId().toString());
                        del.executeUpdate();
                    }

                    String memberSql = "INSERT INTO party_members (party_id, member_uuid, party_chat) VALUES (?, ?, ?)";
                    try (PreparedStatement mp = connection.prepareStatement(memberSql)) {
                        for (Map.Entry<UUID, Boolean> entry : snap.members().entrySet()) {
                            mp.setString(1, snap.partyId().toString());
                            mp.setString(2, entry.getKey().toString());
                            mp.setInt(3, Boolean.TRUE.equals(entry.getValue()) ? 1 : 0);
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
                    log.warning("PartyDatabase saveParty: " + e.getMessage());
                } finally {
                    try {
                        connection.setAutoCommit(previousAutoCommit);
                    } catch (SQLException e) {
                        log.warning("PartyDatabase saveParty (restore autocommit): " + e.getMessage());
                    }
                }
            } catch (SQLException e) {
                log.warning("PartyDatabase saveParty connection: " + e.getMessage());
            }
        }
    }

    /**
     * Delete a party row. ON DELETE CASCADE removes all party_members rows automatically.
     */
    public void deleteParty(UUID partyId) {
        synchronized (dbLock) {
            try (Connection connection = getConnection();
                 PreparedStatement ps = connection.prepareStatement(
                         "DELETE FROM parties WHERE party_id = ?")) {
                ps.setString(1, partyId.toString());
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("PartyDatabase deleteParty: " + e.getMessage());
            }
        }
    }

    /**
     * Load all persisted parties. Returns a list of snapshots; caller rehydrates Party objects.
     */
    public List<PartySnapshot> loadAllParties() {
        synchronized (dbLock) {
            Map<UUID, UUID> leaderMap = new LinkedHashMap<>();
            Map<UUID, Map<UUID, Boolean>> membersMap = new LinkedHashMap<>();

            try (Connection connection = getConnection()) {
                try (Statement st = connection.createStatement();
                     ResultSet rs = st.executeQuery("SELECT party_id, leader_uuid FROM parties")) {
                    while (rs.next()) {
                        UUID partyId = UUID.fromString(rs.getString("party_id"));
                        UUID leader  = UUID.fromString(rs.getString("leader_uuid"));
                        leaderMap.put(partyId, leader);
                        membersMap.put(partyId, new LinkedHashMap<>());
                    }
                } catch (SQLException e) {
                    log.warning("PartyDatabase loadAllParties (parties): " + e.getMessage());
                }

                try (Statement st = connection.createStatement();
                     ResultSet rs = st.executeQuery(
                             "SELECT party_id, member_uuid, party_chat FROM party_members")) {
                    while (rs.next()) {
                        UUID partyId    = UUID.fromString(rs.getString("party_id"));
                        UUID memberUuid = UUID.fromString(rs.getString("member_uuid"));
                        boolean chat    = rs.getInt("party_chat") == 1;
                        Map<UUID, Boolean> members = membersMap.get(partyId);
                        if (members != null) members.put(memberUuid, chat);
                    }
                } catch (SQLException e) {
                    log.warning("PartyDatabase loadAllParties (members): " + e.getMessage());
                }
            } catch (SQLException e) {
                log.warning("PartyDatabase loadAllParties connection: " + e.getMessage());
            }

            List<PartySnapshot> result = new ArrayList<>();
            for (Map.Entry<UUID, UUID> entry : leaderMap.entrySet()) {
                UUID partyId = entry.getKey();
                result.add(new PartySnapshot(partyId, entry.getValue(), membersMap.get(partyId)));
            }
            return result;
        }
    }

    public void close() {
        synchronized (dbLock) {
            if (dataSource == null) return;
            try {
                dataSource.close();
            } catch (Exception e) {
                log.warning("PartyDatabase close: " + e.getMessage());
            }
        }
    }
}
