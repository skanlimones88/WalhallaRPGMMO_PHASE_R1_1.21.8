package walhalla.mmo.combat;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks which players have combat debug mode enabled.
 *
 * <p>When debug mode is active for a player, DamageListener sends a full
 * DamageBreakdown to their chat on every hit they deal.</p>
 *
 * <p>Requires {@code walhalla.admin} permission to toggle via
 * {@code /wcombat debugcombat <player>}.</p>
 */
public final class CombatDebugManager {

    private final Set<UUID> debugPlayers = ConcurrentHashMap.newKeySet();

    /**
     * Toggles debug mode for the given player.
     *
     * @return {@code true} if debug is now ON, {@code false} if now OFF
     */
    public boolean toggle(UUID uuid) {
        if (debugPlayers.remove(uuid)) return false;
        debugPlayers.add(uuid);
        return true;
    }

    public boolean isDebug(UUID uuid) {
        return debugPlayers.contains(uuid);
    }

    /** Called on player quit to prevent stale state. */
    public void clear(UUID uuid) {
        debugPlayers.remove(uuid);
    }
}
