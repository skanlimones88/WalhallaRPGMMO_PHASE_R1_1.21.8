package walhalla.mmo.weaponmods.db;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/**
 * Stores applied mods per weapon instance.
 * Key: weapon_instance_id (UUID stamped into weapon's PDC on first mod application).
 */
public class ModDatabase {

    public static final int MAX_MODS = 3;

    private final Connection conn;
    private final Logger log;

    public ModDatabase(String path, Logger log) throws SQLException {
        this.log = log != null ? log : Logger.getLogger(ModDatabase.class.getName());
        conn = DriverManager.getConnection("jdbc:sqlite:" + path);
        try (var _s = conn.createStatement()) { _s.execute("PRAGMA journal_mode=WAL"); }
        createTables();
    }

    private void createTables() throws SQLException {
        try (var _s = conn.createStatement()) {
            _s.execute("""
                CREATE TABLE IF NOT EXISTS weapon_mods (
                    weapon_uuid TEXT NOT NULL,
                    slot        INTEGER NOT NULL,
                    mod_id      TEXT NOT NULL,
                    PRIMARY KEY (weapon_uuid, slot)
                )""");
        }
    }

    public List<String> getAppliedMods(String weaponUuid) {
        List<String> mods = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT mod_id FROM weapon_mods WHERE weapon_uuid=? ORDER BY slot")) {
            ps.setString(1, weaponUuid);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) mods.add(rs.getString("mod_id"));
            }
        } catch (SQLException e) { log.warning("[WeaponMods] getAppliedMods: " + e.getMessage()); }
        return mods;
    }

    public int getModCount(String weaponUuid) {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM weapon_mods WHERE weapon_uuid=?")) {
            ps.setString(1, weaponUuid);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        } catch (SQLException e) { log.warning("[WeaponMods] getModCount: " + e.getMessage()); }
        return 0;
    }

    public boolean hasMod(String weaponUuid, String modId) {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT 1 FROM weapon_mods WHERE weapon_uuid=? AND mod_id=?")) {
            ps.setString(1, weaponUuid);
            ps.setString(2, modId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) { log.warning("[WeaponMods] hasMod: " + e.getMessage()); return false; }
    }

    /**
     * Inserts a new mod into the next available slot.
     * @return true if inserted, false if already full or duplicate.
     */
    public boolean addMod(String weaponUuid, String modId) {
        int count = getModCount(weaponUuid);
        if (count >= MAX_MODS) return false;
        if (hasMod(weaponUuid, modId)) return false;
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT OR IGNORE INTO weapon_mods (weapon_uuid, slot, mod_id) VALUES (?,?,?)")) {
            ps.setString(1, weaponUuid);
            ps.setInt(2, count);
            ps.setString(3, modId);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) { log.warning("[WeaponMods] addMod: " + e.getMessage()); return false; }
    }

    public void close() {
        try { if (conn != null && !conn.isClosed()) conn.close(); } catch (SQLException ignored) {}
    }
}
