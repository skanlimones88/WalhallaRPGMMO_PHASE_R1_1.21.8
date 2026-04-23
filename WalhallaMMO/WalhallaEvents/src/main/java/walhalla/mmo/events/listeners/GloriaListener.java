package walhalla.mmo.events.listeners;

import walhalla.mmo.events.daily.DailyObjectiveManager;
import walhalla.mmo.events.daily.DailyObjectiveType;
import walhalla.mmo.events.gloria.GloriaManager;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Awards Gloria for PvP kills and hooks daily objective progress.
 * Uses soft-dep WalhallaZones to determine zone type for gloria amounts.
 */
public class GloriaListener implements Listener {

    private static final double NEARBY_RADIUS = 30.0;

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
        long baseGloria = switch (zone) {
            case "BLACK"     -> GloriaManager.GLORIA_KILL_BLACK;
            case "DANGEROUS" -> GloriaManager.GLORIA_KILL_DANGEROUS;
            case "CONTESTED" -> GloriaManager.GLORIA_KILL_CONTESTED;
            default          -> 0L; // No gloria for kills in SAFE zone
        };
        if (baseGloria == 0) return;

        // #170 — differential outnumbered bonus (guild + party aware, 30-block radius)
        double multiplier = computeOutnumberedMultiplier(killer, dead);
        long gloria = Math.round(baseGloria * multiplier);

        String reason;
        if (multiplier > 1.0) {
            // Allies = killerAllies (includes killer); Enemies = nearby non-allies + dead
            Set<UUID> killerAllies = buildAllySet(killer);
            int enemies = countNearbyEnemies(killer, dead, killerAllies);
            int allies  = killerAllies.size(); // includes killer
            reason = "PvP kill in " + zone;
            killer.sendMessage("§6+" + gloria + " gloria §7(outnumbered §e" + allies + "v" + enemies + "§7)");
        } else {
            reason = "PvP kill in " + zone;
        }

        gloriaManager.award(killer.getUniqueId(), gloria, reason);
    }

    // ── #170 helpers ──────────────────────────────────────────────────────────

    /**
     * Computes the gloria multiplier based on how outnumbered the killer is.
     * All calculation happens on the main thread inside the event handler.
     *
     * differential = enemies - allies  (victim always counted as 1 enemy)
     */
    private double computeOutnumberedMultiplier(Player killer, Player dead) {
        Set<UUID> killerAllies = buildAllySet(killer);
        int enemies = countNearbyEnemies(killer, dead, killerAllies);
        int allies  = killerAllies.size(); // includes killer himself

        int differential = enemies - allies;
        if (differential <= 0) return 1.0;
        return switch (differential) {
            case 1  -> 1.5;
            case 2  -> 2.0;
            default -> 2.5; // >= 3
        };
    }

    /**
     * Builds the set of UUIDs that are allies of the killer (same guild + same party),
     * including the killer himself. All lookups use already-loaded in-memory data — no DB.
     */
    private Set<UUID> buildAllySet(Player killer) {
        Set<UUID> allies = new HashSet<>();
        allies.add(killer.getUniqueId());

        // Guild allies
        var guildsPlugin = Bukkit.getPluginManager().getPlugin("WalhallaGuilds");
        if (guildsPlugin instanceof walhalla.mmo.guilds.WalhallaGuildsPlugin wgp) {
            var guild = wgp.getGuildManager().getGuildOf(killer.getUniqueId());
            if (guild != null) allies.addAll(guild.getMembers().keySet());
        }

        // Party allies
        var partyPlugin = Bukkit.getPluginManager().getPlugin("WalhallaParty");
        if (partyPlugin instanceof walhalla.mmo.party.WalhallaPartyPlugin wpp) {
            for (UUID member : wpp.getPartyManager().getPartyMembers(killer.getUniqueId())) {
                allies.add(member);
            }
        }

        return allies;
    }

    /**
     * Counts nearby players within NEARBY_RADIUS of killer that are NOT in killerAllies.
     * The dead player always counts as at least 1 enemy.
     */
    private int countNearbyEnemies(Player killer, Player dead, Set<UUID> killerAllies) {
        Set<UUID> enemies = new HashSet<>();
        // The victim is always an enemy
        enemies.add(dead.getUniqueId());

        for (Entity entity : killer.getNearbyEntities(NEARBY_RADIUS, NEARBY_RADIUS, NEARBY_RADIUS)) {
            if (entity instanceof Player nearby && !killerAllies.contains(nearby.getUniqueId())) {
                enemies.add(nearby.getUniqueId());
            }
        }
        return enemies.size();
    }
}
