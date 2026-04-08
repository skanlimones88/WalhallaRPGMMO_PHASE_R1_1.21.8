package walhalla.mmo.zones.listeners;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;
import walhalla.mmo.guilds.WalhallaGuildsPlugin;
import walhalla.mmo.guilds.model.GuildTerritory;
import walhalla.mmo.zones.api.Zone;
import walhalla.mmo.zones.api.ZoneType;
import walhalla.mmo.zones.managers.ZoneManager;

/**
 * Adds zone context + zone-based reward modifiers to cross-module mob-kill events.
 */
public class IntegrationMobKillListener implements Listener {

    private final ZoneManager zoneManager;
    private final double contestedMultiplier;
    private final double dangerousMultiplier;
    private final double blackMultiplier;
    private final WalhallaGuildsPlugin guildsPlugin;

    public IntegrationMobKillListener(ZoneManager zoneManager, JavaPlugin plugin) {
        this.zoneManager = zoneManager;
        var cfg = plugin.getConfig();
        this.contestedMultiplier = cfg.getDouble("integration.mob-kill.contested-zone-reward-multiplier", 1.2D);
        this.dangerousMultiplier = cfg.getDouble("integration.mob-kill.dangerous-zone-reward-multiplier", 1.5D);
        this.blackMultiplier     = cfg.getDouble("integration.mob-kill.black-zone-reward-multiplier",     2.0D);
        Plugin guildPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaGuilds");
        this.guildsPlugin = guildPlugin instanceof WalhallaGuildsPlugin g && g.isEnabled() ? g : null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMobKill(WalhallaMobKillEvent event) {
        Zone zone = zoneManager.getZone(event.getDeathLocation());
        ZoneType zoneType = zone.getType();
        event.setZoneContext(zone.getId(), zone.getName(), zoneType.name());

        double mult = switch (zoneType) {
            case CONTESTED -> contestedMultiplier;
            case DANGEROUS -> dangerousMultiplier;
            case BLACK     -> blackMultiplier;
            default        -> 1.0D;
        };

        if (mult > 1.0D) {
            event.setBranchXpReward(Math.round(event.getBranchXpReward() * mult));
            event.setWcoinReward(Math.round(event.getWcoinReward() * mult));
        }

        if (guildsPlugin != null) {
            GuildTerritory territory = guildsPlugin.getTerritoryManager()
                .getOwnedTerritoryForMemberInZone(event.getKiller().getUniqueId(), zone.getId())
                .orElse(null);
            if (territory != null) {
                if (territory.getXpBonus() > 0.0D) {
                    event.setBranchXpReward(Math.round(event.getBranchXpReward() * (1.0D + territory.getXpBonus())));
                }
                if (territory.getWcoinBonus() > 0.0D) {
                    event.setWcoinReward(Math.round(event.getWcoinReward() * (1.0D + territory.getWcoinBonus())));
                }
            }
        }
    }
}
