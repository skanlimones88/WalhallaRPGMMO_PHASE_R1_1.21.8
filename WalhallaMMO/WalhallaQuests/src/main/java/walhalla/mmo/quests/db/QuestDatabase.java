package walhalla.mmo.quests.db;

import java.sql.*;
import java.util.*;
import java.util.logging.Logger;

/**
 * Stores quest progress per player.
 *
 * status: ACTIVE | COMPLETE | CLAIMED
 * progress: comma-separated integers, one per objective index
 */
public class QuestDatabase {

    public record QuestRow(String questId, String status, int[] progress, long startedAt) {}

    private final Connection conn;
    private final Logger log;

    public QuestDatabase(String path, Logger log) throws SQLException {
        this.log = log != null ? log : Logger.getLogger(QuestDatabase.class.getName());
        conn = DriverManager.getConnection("jdbc:sqlite:" + path);
        try (var _s = conn.createStatement()) { _s.execute("PRAGMA journal_mode=WAL"); }
        createTables();
    }

    private void createTables() throws SQLException {
        try (var _s = conn.createStatement()) {
            _s.execute("""
                CREATE TABLE IF NOT EXISTS player_quests (
                    uuid       TEXT NOT NULL,
                    quest_id   TEXT NOT NULL,
                    status     TEXT NOT NULL DEFAULT 'ACTIVE',
                    progress   TEXT NOT NULL DEFAULT '',
                    started_at INTEGER NOT NULL DEFAULT (strftime('%s','now')),
                    PRIMARY KEY (uuid, quest_id)
                )""");
        }
    }

    public Optional<QuestRow> getQuest(UUID uuid, String questId) {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT quest_id, status, progress, started_at FROM player_quests WHERE uuid=? AND quest_id=?")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, questId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return Optional.of(parseRow(rs));
            }
        } catch (SQLException e) { log.warning("[WalhallaQuests] getQuest: " + e.getMessage()); }
        return Optional.empty();
    }

    public List<QuestRow> getActiveQuests(UUID uuid) {
        List<QuestRow> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT quest_id, status, progress, started_at FROM player_quests WHERE uuid=? AND status='ACTIVE'")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(parseRow(rs));
            }
        } catch (SQLException e) { log.warning("[WalhallaQuests] getActiveQuests: " + e.getMessage()); }
        return list;
    }

    public List<QuestRow> getAllQuests(UUID uuid) {
        List<QuestRow> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT quest_id, status, progress, started_at FROM player_quests WHERE uuid=?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(parseRow(rs));
            }
        } catch (SQLException e) { log.warning("[WalhallaQuests] getAllQuests: " + e.getMessage()); }
        return list;
    }

    public void startQuest(UUID uuid, String questId, int objectiveCount) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < objectiveCount; i++) { if (i > 0) sb.append(","); sb.append("0"); }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT OR IGNORE INTO player_quests (uuid, quest_id, status, progress) VALUES (?,?,'ACTIVE',?)")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, questId);
            ps.setString(3, sb.toString());
            ps.executeUpdate();
        } catch (SQLException e) { log.warning("[WalhallaQuests] startQuest: " + e.getMessage()); }
    }

    public void updateProgress(UUID uuid, String questId, int[] progress) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < progress.length; i++) { if (i > 0) sb.append(","); sb.append(progress[i]); }
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE player_quests SET progress=? WHERE uuid=? AND quest_id=?")) {
            ps.setString(1, sb.toString());
            ps.setString(2, uuid.toString());
            ps.setString(3, questId);
            ps.executeUpdate();
        } catch (SQLException e) { log.warning("[WalhallaQuests] updateProgress: " + e.getMessage()); }
    }

    public void setStatus(UUID uuid, String questId, String status) {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE player_quests SET status=? WHERE uuid=? AND quest_id=?")) {
            ps.setString(1, status);
            ps.setString(2, uuid.toString());
            ps.setString(3, questId);
            ps.executeUpdate();
        } catch (SQLException e) { log.warning("[WalhallaQuests] setStatus: " + e.getMessage()); }
    }

    /**
     * Sets status to EXPIRED for all ACTIVE rows of {@code questId}
     * whose {@code started_at} is older than {@code cutoffEpochSeconds}.
     *
     * @return number of rows updated
     */
    public int expireTimedOut(String questId, long cutoffEpochSeconds) {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE player_quests SET status='EXPIRED' WHERE quest_id=? AND status='ACTIVE' AND started_at<?")) {
            ps.setString(1, questId);
            ps.setLong(2, cutoffEpochSeconds);
            return ps.executeUpdate();
        } catch (SQLException e) { log.warning("[WalhallaQuests] expireTimedOut: " + e.getMessage()); return 0; }
    }

    /** For repeatable quests: delete old row so the quest can be started again. */
    public void deleteQuest(UUID uuid, String questId) {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM player_quests WHERE uuid=? AND quest_id=?")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, questId);
            ps.executeUpdate();
        } catch (SQLException e) { log.warning("[WalhallaQuests] deleteQuest: " + e.getMessage()); }
    }

    /**
     * CAS transition COMPLETE -> CLAIMED. Returns true iff exactly one row updated,
     * meaning the caller won the claim. Closes the spam-click dupe window.
     */
    public boolean atomicClaim(UUID uuid, String questId) {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE player_quests SET status='CLAIMED' WHERE uuid=? AND quest_id=? AND status='COMPLETE'")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, questId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            log.warning("[WalhallaQuests] atomicClaim: " + e.getMessage());
            return false;
        }
    }

    /**
     * Insert a fresh ACTIVE row only if no row exists for (uuid, quest_id).
     * Returns true iff exactly one row was inserted.
     */
    public boolean atomicStart(UUID uuid, String questId, int objectiveCount) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < objectiveCount; i++) { if (i > 0) sb.append(","); sb.append("0"); }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT OR IGNORE INTO player_quests (uuid, quest_id, status, progress, started_at) "
                + "VALUES (?,?,'ACTIVE',?, strftime('%s','now'))")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, questId);
            ps.setString(3, sb.toString());
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            log.warning("[WalhallaQuests] atomicStart: " + e.getMessage());
            return false;
        }
    }

    private QuestRow parseRow(ResultSet rs) throws SQLException {
        String questId = rs.getString("quest_id");
        String status  = rs.getString("status");
        String progStr = rs.getString("progress");
        long startedAt = rs.getLong("started_at");
        String[] parts = progStr.split(",");
        int[] progress = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try { progress[i] = Integer.parseInt(parts[i].trim()); } catch (NumberFormatException e) { progress[i] = 0; }
        }
        return new QuestRow(questId, status, progress, startedAt);
    }

    public void close() {
        try { if (conn != null && !conn.isClosed()) conn.close(); } catch (SQLException ignored) {}
    }
}
