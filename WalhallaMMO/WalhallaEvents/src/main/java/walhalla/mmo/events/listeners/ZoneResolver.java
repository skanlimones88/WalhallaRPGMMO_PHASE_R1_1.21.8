package walhalla.mmo.events.listeners;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Soft-dep helper to get zone type name via WalhallaZones plugin.
 * Falls back to "UNKNOWN" if WalhallaZones is not loaded.
 */
public class ZoneResolver {

    private walhalla.mmo.zones.WalhallaZonesPlugin zonesPlugin = null;

    public ZoneResolver() {
        var plugin = Bukkit.getPluginManager().getPlugin("WalhallaZones");
        if (plugin instanceof walhalla.mmo.zones.WalhallaZonesPlugin wzp) {
            zonesPlugin = wzp;
        }
    }

    /**
     * Returns the zone type name (e.g. "DANGEROUS", "BLACK", "SAFE", "CONTESTED")
     * for the given player, or "UNKNOWN" if WalhallaZones is unavailable.
     */
    public String getZoneName(Player player) {
        if (zonesPlugin == null) return "UNKNOWN";
        try {
            var zone = zonesPlugin.getZoneManager().getPlayerZone(player);
            return zone == null ? "UNKNOWN" : zone.getType().name();
        } catch (Exception e) {
            return "UNKNOWN";
        }
    }
}
