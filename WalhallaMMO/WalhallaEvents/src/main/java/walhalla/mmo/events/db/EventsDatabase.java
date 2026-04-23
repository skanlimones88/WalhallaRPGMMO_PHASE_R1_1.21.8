package walhalla.mmo.events.db;

import java.sql.*;
import java.util.*;
import java.util.logging.Logger;

/**
 * SQLite persistence for gloria (fame) and daily objectives.
 * Tables: gloria, daily_objectives, daily_objective_slots, daily_streak,
 * daily_rerolls, weekly_daily_rewards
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

            // #172 — season metadata: single-row config table
            st.execute("""
                CREATE TABLE IF NOT EXISTS gloria_meta (
                    key   TEXT PRIMARY KEY,
                    value TEXT NOT NULL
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

            st.execute("""
                CREATE TABLE IF NOT EXISTS daily_objective_slots (
                    uuid           TEXT NOT NULL,
                    date           TEXT NOT NULL,
                    slot           INTEGER NOT NULL,
                    objective_type TEXT NOT NULL,
                    target         INTEGER NOT NULL DEFAULT 1,
                    progress       INTEGER NOT NULL DEFAULT 0,
                    claimed        INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (uuid, date, slot)
                )""");

            st.execute("""
                CREATE TABLE IF NOT EXISTS daily_streak (
                    uuid            TEXT PRIMARY KEY,
                    last_claim_date TEXT,
                    streak          INTEGER NOT NULL DEFAULT 0
                )""");

            st.execute("""
                CREATE TABLE IF NOT EXISTS daily_rerolls (
                    uuid  TEXT NOT NULL,
                    date  TEXT NOT NULL,
                    used  INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (uuid, date)
                )""");

            st.execute("""
                CREATE TABLE IF NOT EXISTS weekly_daily_rewards (
                    uuid     TEXT NOT NULL,
                    week_key TEXT NOT NULL,
                    claimed  INTEGER NOT NULL DEFAULT 1,
                    PRIMARY KEY (uuid, week_key)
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

    // ── #172 Season meta ──────────────────────────────────────────────────────

    /**
     * Returns the season_start timestamp in milliseconds, or 0 if not set yet.
     * The first call after schema migration will return 0; callers treat that as
     * "initialize to now".
     */
    public long getSeasonStart() {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT value FROM gloria_meta WHERE key = 'season_start'")) {
                ResultSet rs = ps.executeQuery();
                if (rs.next()) return Long.parseLong(rs.getString("value"));
            } catch (SQLException | NumberFormatException e) {
                log.warning("EventsDB getSeasonStart: " + e.getMessage());
            }
            return 0L;
        }
    }

    /** Persists the season_start timestamp (ms epoch). */
    public void setSeasonStart(long epochMs) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO gloria_meta (key, value) VALUES ('season_start', ?) " +
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value")) {
                ps.setString(1, Long.toString(epochMs));
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("EventsDB setSeasonStart: " + e.getMessage());
            }
        }
    }

    // ── Daily Objectives ──────────────────────────────────────────────────────

    public record DailyRecord(String objectiveType, int target, int progress, boolean claimed) {}
    public record DailySlotRecord(int slot, String objectiveType, int target, int progress, boolean claimed) {}
    public record DailyStreakRecord(String lastClaimDate, int streak) {}

    public DailyRecord getDailyRecord(UUID uuid, String dateKey) {
        List<DailySlotRecord> slots = getDailySlots(uuid, dateKey);
        if (!slots.isEmpty()) {
            DailySlotRecord first = slots.get(0);
            return new DailyRecord(first.objectiveType(), first.target(), first.progress(), first.claimed());
        }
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
        insertDailySlot(uuid, dateKey, 1, type, target);
    }

    public void updateDailyProgress(UUID uuid, String dateKey, int progress) {
        updateDailySlotProgress(uuid, dateKey, 1, progress);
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
        claimDailySlot(uuid, dateKey, 1);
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

    public List<DailySlotRecord> getDailySlots(UUID uuid, String dateKey) {
        synchronized (dbLock) {
            List<DailySlotRecord> slots = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(
                "SELECT slot, objective_type, target, progress, claimed FROM daily_objective_slots " +
                "WHERE uuid = ? AND date = ? ORDER BY slot ASC")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, dateKey);
                ResultSet rs = ps.executeQuery();
                while (rs.next()) {
                    slots.add(new DailySlotRecord(
                        rs.getInt("slot"),
                        rs.getString("objective_type"),
                        rs.getInt("target"),
                        rs.getInt("progress"),
                        rs.getInt("claimed") == 1
                    ));
                }
            } catch (SQLException e) {
                log.warning("EventsDB getDailySlots: " + e.getMessage());
            }
            return slots;
        }
    }

    public void insertDailySlot(UUID uuid, String dateKey, int slot, String type, int target) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                "INSERT OR IGNORE INTO daily_objective_slots (uuid, date, slot, objective_type, target, progress, claimed) " +
                "VALUES (?,?,?,?,?,0,0)")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, dateKey);
                ps.setInt(3, slot);
                ps.setString(4, type);
                ps.setInt(5, target);
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("EventsDB insertDailySlot: " + e.getMessage());
            }
        }
    }

    public void updateDailySlotProgress(UUID uuid, String dateKey, int slot, int progress) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE daily_objective_slots SET progress = ? WHERE uuid = ? AND date = ? AND slot = ?")) {
                ps.setInt(1, progress);
                ps.setString(2, uuid.toString());
                ps.setString(3, dateKey);
                ps.setInt(4, slot);
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("EventsDB updateDailySlotProgress: " + e.getMessage());
            }
        }
    }

    public void replaceDailySlot(UUID uuid, String dateKey, int slot, String type, int target) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO daily_objective_slots (uuid, date, slot, objective_type, target, progress, claimed) " +
                "VALUES (?,?,?,?,?,0,0) " +
                "ON CONFLICT(uuid, date, slot) DO UPDATE SET objective_type=excluded.objective_type, target=excluded.target, progress=0, claimed=0")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, dateKey);
                ps.setInt(3, slot);
                ps.setString(4, type);
                ps.setInt(5, target);
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("EventsDB replaceDailySlot: " + e.getMessage());
            }
        }
    }

    public void claimDailySlot(UUID uuid, String dateKey, int slot) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE daily_objective_slots SET claimed = 1 WHERE uuid = ? AND date = ? AND slot = ?")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, dateKey);
                ps.setInt(3, slot);
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("EventsDB claimDailySlot: " + e.getMessage());
            }
        }
    }

    public boolean hasUsedDailyReroll(UUID uuid, String dateKey) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                "SELECT used FROM daily_rerolls WHERE uuid = ? AND date = ?")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, dateKey);
                ResultSet rs = ps.executeQuery();
                return rs.next() && rs.getInt("used") == 1;
            } catch (SQLException e) {
                log.warning("EventsDB hasUsedDailyReroll: " + e.getMessage());
                return false;
            }
        }
    }

    public void markDailyRerollUsed(UUID uuid, String dateKey) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO daily_rerolls (uuid, date, used) VALUES (?, ?, 1) " +
                "ON CONFLICT(uuid, date) DO UPDATE SET used = 1")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, dateKey);
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("EventsDB markDailyRerollUsed: " + e.getMessage());
            }
        }
    }

    public DailyStreakRecord getDailyStreak(UUID uuid) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                "SELECT last_claim_date, streak FROM daily_streak WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                ResultSet rs = ps.executeQuery();
                if (rs.next()) {
                    return new DailyStreakRecord(rs.getString("last_claim_date"), rs.getInt("streak"));
                }
            } catch (SQLException e) {
                log.warning("EventsDB getDailyStreak: " + e.getMessage());
            }
            return new DailyStreakRecord(null, 0);
        }
    }

    public void upsertDailyStreak(UUID uuid, String lastClaimDate, int streak) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO daily_streak (uuid, last_claim_date, streak) VALUES (?, ?, ?) " +
                "ON CONFLICT(uuid) DO UPDATE SET last_claim_date = excluded.last_claim_date, streak = excluded.streak")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, lastClaimDate);
                ps.setInt(3, streak);
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("EventsDB upsertDailyStreak: " + e.getMessage());
            }
        }
    }

    public int countClaimedSlotsInDateRange(UUID uuid, String startDateKey, String endDateKey) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                "SELECT COUNT(*) AS total FROM daily_objective_slots " +
                "WHERE uuid = ? AND date >= ? AND date <= ? AND claimed = 1")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, startDateKey);
                ps.setString(3, endDateKey);
                ResultSet rs = ps.executeQuery();
                return rs.next() ? rs.getInt("total") : 0;
            } catch (SQLException e) {
                log.warning("EventsDB countClaimedSlotsInDateRange: " + e.getMessage());
                return 0;
            }
        }
    }

    public boolean isWeeklyDailyRewardClaimed(UUID uuid, String weekKey) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                "SELECT claimed FROM weekly_daily_rewards WHERE uuid = ? AND week_key = ?")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, weekKey);
                ResultSet rs = ps.executeQuery();
                return rs.next() && rs.getInt("claimed") == 1;
            } catch (SQLException e) {
                log.warning("EventsDB isWeeklyDailyRewardClaimed: " + e.getMessage());
                return false;
            }
        }
    }

    public void markWeeklyDailyRewardClaimed(UUID uuid, String weekKey) {
        synchronized (dbLock) {
            try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO weekly_daily_rewards (uuid, week_key, claimed) VALUES (?, ?, 1) " +
                "ON CONFLICT(uuid, week_key) DO UPDATE SET claimed = 1")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, weekKey);
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("EventsDB markWeeklyDailyRewardClaimed: " + e.getMessage());
            }
        }
    }

    public void close() {
        synchronized (dbLock) {
            try { connection.close(); } catch (SQLException ignored) {}
        }
    }
}
