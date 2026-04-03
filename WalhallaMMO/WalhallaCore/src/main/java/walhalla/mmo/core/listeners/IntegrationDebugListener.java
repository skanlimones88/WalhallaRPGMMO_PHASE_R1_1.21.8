package walhalla.mmo.core.listeners;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;

import java.util.logging.Logger;

/**
 * Lightweight integration tracing for cross-module kill pipelines.
 */
public class IntegrationDebugListener implements Listener {

    private final Logger log;

    public IntegrationDebugListener(Logger log) {
        this.log = log;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void onMobKill(WalhallaMobKillEvent event) {
        String killer = event.getKiller().getName();
        String victim = event.getVictimType().name();
        String branch = event.getBranch() != null ? event.getBranch().name() : "NONE";
        String zone = event.getZoneType() != null ? event.getZoneType() : "UNKNOWN";
        String zoneName = event.getZoneName() != null ? event.getZoneName() : "-";
        log.info("[IntegrationDebug] MobKill killer=" + killer
            + " victim=" + victim
            + " branch=" + branch
            + " zone=" + zone + "(" + zoneName + ")"
            + " xp=" + event.getBranchXpReward()
            + " wcoin=" + event.getWcoinReward()
            + " cancelled=" + event.isCancelled());
    }
}
