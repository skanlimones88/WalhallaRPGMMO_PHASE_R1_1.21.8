package walhalla.mmo.skills;

import java.io.File;
import java.sql.*;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Persists the player's chosen subrama per weapon key.
 * A subrama choice is permanent (irreversible without admin reset).
 *
 * Subramas by weapon key:
 *   SWORD → DUELO | BERSERKER
 *   AXE   → DEVASTADOR | IRACUNDO
 *   HAMMER→ GUARDIAN | ROMPEMUROS
 *   BOW   → FRANCOTIRADOR | TRAMPA
 *   STAFF → FUEGO | HIELO | RAYO | VENENO
 */
public class SubramaManager {

    /** Known subramas per weapon key. */
    public static final Map<String, String[]> OPTIONS = Map.of(
        "SWORD",  new String[]{"DUELO",        "BERSERKER"},
        "AXE",    new String[]{"DEVASTADOR",   "IRACUNDO"},
        "HAMMER", new String[]{"GUARDIAN",     "ROMPEMUROS"},
        "BOW",    new String[]{"FRANCOTIRADOR","TRAMPA"},
        "STAFF",  new String[]{"FUEGO",        "HIELO", "RAYO", "VENENO"}
    );

    private final Connection connection;
    private final Logger log;
    /** uuid:weaponKey → subrama */
    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public SubramaManager(File dataFolder, Logger log) throws SQLException {
        this.log = log;
        dataFolder.mkdirs();
        connection = DriverManager.getConnection(
            "jdbc:sqlite:" + new File(dataFolder, "skills.db").getAbsolutePath());
        try (var _s = connection.createStatement()) { _s.execute("PRAGMA journal_mode=WAL"); }
        try (var _s = connection.createStatement()) { _s.execute("""
            CREATE TABLE IF NOT EXISTS player_subramas (
                uuid       TEXT NOT NULL,
                weapon_key TEXT NOT NULL,
                subrama    TEXT NOT NULL,
                PRIMARY KEY (uuid, weapon_key)
            )"""); }
        loadAll();
    }

    private void loadAll() {
        try (ResultSet rs = connection.createStatement()
                .executeQuery("SELECT uuid, weapon_key, subrama FROM player_subramas")) {
            while (rs.next())
                cache.put(rs.getString("uuid") + ":" + rs.getString("weapon_key"),
                    rs.getString("subrama"));
        } catch (SQLException e) {
            log.warning("SubramaManager loadAll: " + e.getMessage());
        }
    }

    /** Returns chosen subrama for this weapon key, or null if not chosen yet. */
    public String getSubrama(UUID uuid, String weaponKey) {
        return cache.get(uuid + ":" + weaponKey);
    }

    /** Returns true if a valid subrama was set (validates against OPTIONS). */
    public boolean setSubrama(UUID uuid, String weaponKey, String subrama) {
        String[] opts = OPTIONS.get(weaponKey);
        if (opts == null) return false;
        boolean valid = false;
        for (String o : opts) if (o.equalsIgnoreCase(subrama)) { subrama = o; valid = true; break; }
        if (!valid) return false;
        // Already chosen — irreversible
        if (cache.containsKey(uuid + ":" + weaponKey)) return false;

        cache.put(uuid + ":" + weaponKey, subrama);
        String sql = "INSERT OR IGNORE INTO player_subramas (uuid,weapon_key,subrama) VALUES(?,?,?)";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, weaponKey);
            ps.setString(3, subrama);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("SubramaManager setSubrama: " + e.getMessage());
        }
        return true;
    }

    /** Admin-only reset. */
    public void resetSubrama(UUID uuid, String weaponKey) {
        cache.remove(uuid + ":" + weaponKey);
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM player_subramas WHERE uuid=? AND weapon_key=?")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, weaponKey);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("SubramaManager resetSubrama: " + e.getMessage());
        }
    }

    public void close() {
        try { connection.close(); } catch (SQLException ignored) {}
    }
}
