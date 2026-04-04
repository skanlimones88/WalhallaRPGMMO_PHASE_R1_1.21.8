package walhalla.mmo.zones.listeners;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import walhalla.mmo.zones.managers.DeathPenaltyManager;
import walhalla.mmo.zones.managers.PvPManager;
import walhalla.mmo.zones.managers.ZoneManager;

public class DeathListener implements Listener {

    private final DeathPenaltyManager penaltyManager;
    private final ZoneManager zoneManager;
    private final PvPManager pvpManager;

    public DeathListener(DeathPenaltyManager penaltyManager,
                         ZoneManager zoneManager, PvPManager pvpManager) {
        this.penaltyManager = penaltyManager;
        this.zoneManager = zoneManager;
        this.pvpManager = pvpManager;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        // keepInventory is handled by vanilla or other plugins — we override with zone logic
        event.setKeepInventory(true); // We handle drops manually
        event.getDrops().clear();     // Clear vanilla drops

        penaltyManager.applyPenalties(event.getEntity(), event.getEntity().getLocation());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        // Clear PvP flag on respawn (must re-flag if they want PvP again)
        pvpManager.clearFlag(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        zoneManager.invalidatePlayer(event.getPlayer().getUniqueId());
        pvpManager.clearFlag(event.getPlayer());
    }
}
