package walhalla.mmo.zones.listeners;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;
import walhalla.mmo.zones.api.Zone;
import walhalla.mmo.zones.api.ZoneType;
import walhalla.mmo.zones.managers.ZoneManager;

/**
 * Adds zone context + zone-based reward modifiers to cross-module mob-kill events.
 */
public class IntegrationMobKillListener implements Listener {

    private final ZoneManager zoneManager;
    private final double blackZoneRewardMultiplier;

    public IntegrationMobKillListener(ZoneManager zoneManager, JavaPlugin plugin) {
        this.zoneManager = zoneManager;
        this.blackZoneRewardMultiplier = plugin.getConfig()
            .getDouble("integration.mob-kill.black-zone-reward-multiplier", 1.5D);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMobKill(WalhallaMobKillEvent event) {
        Zone zone = zoneManager.getZone(event.getDeathLocation());
        ZoneType zoneType = zone.getType();
        event.setZoneContext(zone.getId(), zone.getName(), zoneType.name());

        if (zoneType == ZoneType.BLACK && blackZoneRewardMultiplier > 1.0D) {
            long boostedXp = Math.round(event.getBranchXpReward() * blackZoneRewardMultiplier);
            long boostedWcoin = Math.round(event.getWcoinReward() * blackZoneRewardMultiplier);
            event.setBranchXpReward(boostedXp);
            event.setWcoinReward(boostedWcoin);
        }
    }
}
