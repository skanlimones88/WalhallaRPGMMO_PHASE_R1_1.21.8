package walhalla.mmo.zones.managers;

import org.bukkit.entity.Player;
import walhalla.mmo.zones.api.ZoneType;

import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Controls PvP eligibility per player.
 *
 * - SAFE:       PvP never allowed.
 * - CONTESTED:  Opt-in — player must toggle flag. Both parties must be flagged.
 * - DANGEROUS:  Always active.
 * - BLACK:      Always active.
 */
public class PvPManager {

    /** UUIDs of players who have enabled the PvP flag (for CONTESTED). */
    private final Set<UUID> pvpFlagged = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final ZoneManager zoneManager;

    public PvPManager(ZoneManager zoneManager) {
        this.zoneManager = zoneManager;
    }

    public boolean canAttack(Player attacker, Player victim) {
        ZoneType attackerZone = zoneManager.getZoneType(attacker);
        ZoneType victimZone   = zoneManager.getZoneType(victim);

        // Both must be in a PvP-capable zone
        if (!attackerZone.isPvpPossible() || !victimZone.isPvpPossible()) return false;

        // If either is in a forced-PvP zone, allow
        if (attackerZone.isPvpForced() || victimZone.isPvpForced()) return true;

        // Both are in CONTESTED — both must be flagged
        return pvpFlagged.contains(attacker.getUniqueId())
            && pvpFlagged.contains(victim.getUniqueId());
    }

    /** Toggle PvP flag. Only meaningful in CONTESTED. Returns new state. */
    public boolean togglePvP(Player player) {
        UUID uuid = player.getUniqueId();
        if (pvpFlagged.contains(uuid)) {
            pvpFlagged.remove(uuid);
            return false;
        }
        pvpFlagged.add(uuid);
        return true;
    }

    public boolean isPvpFlagged(Player player) {
        return pvpFlagged.contains(player.getUniqueId());
    }

    public void clearFlag(Player player) {
        pvpFlagged.remove(player.getUniqueId());
    }
}
