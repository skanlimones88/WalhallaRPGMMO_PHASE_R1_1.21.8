package walhalla.mmo.guilds.listeners;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import walhalla.mmo.core.api.events.GuildContributionEvent;
import walhalla.mmo.guilds.managers.GuildXPManager;

/**
 * Listens for GuildContributionEvent (fired by Dungeons, Events, Professions modules)
 * and routes to GuildXPManager to award GEXP.
 */
public class GuildXPListener implements Listener {

    private final GuildXPManager xpManager;

    public GuildXPListener(GuildXPManager xpManager) {
        this.xpManager = xpManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onContribution(GuildContributionEvent event) {
        GuildXPManager.Source src = switch (event.getContributionKind()) {
            case "DUNGEON_DANGEROUS_CLEAR" -> GuildXPManager.Source.DUNGEON_DANGEROUS_CLEAR;
            case "WORLDBOSS_PARTICIPATE"   -> GuildXPManager.Source.WORLDBOSS_PARTICIPATE;
            case "TERRITORY_CONQUEST"      -> GuildXPManager.Source.TERRITORY_CONQUEST;
            case "CRAFT_T6_PLUS"           -> GuildXPManager.Source.CRAFT_T6_PLUS;
            default -> null;
        };
        if (src == null) return;
        xpManager.awardForMember(event.getContributorUuid(), src);
    }
}
