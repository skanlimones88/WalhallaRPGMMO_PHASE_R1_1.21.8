package walhalla.mmo.events.listeners;

import walhalla.mmo.events.daily.DailyObjectiveManager;
import walhalla.mmo.events.daily.DailyObjectiveType;
import walhalla.mmo.events.gloria.GloriaManager;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;

/**
 * Awards Gloria for PvP kills and hooks daily objective progress.
 * Uses soft-dep WalhallaZones to determine zone type for gloria amounts.
 */
public class GloriaListener implements Listener {

    private final GloriaManager gloriaManager;
    private final DailyObjectiveManager dailyManager;
    private final ZoneResolver zoneResolver;

    public GloriaListener(GloriaManager gloriaManager,
                          DailyObjectiveManager dailyManager,
                          ZoneResolver zoneResolver) {
        this.gloriaManager = gloriaManager;
        this.dailyManager  = dailyManager;
        this.zoneResolver  = zoneResolver;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player dead   = event.getPlayer();
        Player killer = dead.getKiller();
        if (killer == null || killer == dead) return;

        String zone = zoneResolver.getZoneName(killer);
        long gloria = switch (zone) {
            case "BLACK"     -> GloriaManager.GLORIA_KILL_BLACK;
            case "DANGEROUS" -> GloriaManager.GLORIA_KILL_DANGEROUS;
            case "CONTESTED" -> GloriaManager.GLORIA_KILL_CONTESTED;
            default          -> 0; // No gloria for kills in SAFE zone
        };
        if (gloria == 0) return;

        // Outnumbered bonus: killer's party smaller than victim's nearby allies
        int killerNearby = countNearbyPlayers(killer, 32.0) - 1; // excluding self
        int victimNearby = countNearbyPlayers(dead, 32.0) - 1;   // excluding self
        if (killerNearby < victimNearby) gloria *= GloriaManager.GLORIA_OUTNUMBERED_MULT;

        gloriaManager.award(killer.getUniqueId(), gloria, "PvP kill in " + zone);
    }

    private int countNearbyPlayers(Player p, double radius) {
        int count = 0;
        for (var entity : p.getNearbyEntities(radius, radius, radius))
            if (entity instanceof Player) count++;
        return count + 1; // include self
    }
}
