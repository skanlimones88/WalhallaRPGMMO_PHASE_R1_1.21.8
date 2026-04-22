package walhalla.mmo.zones.managers;

import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.UUID;

/**
 * Disarray debuff: large coordinated groups receive a damage penalty.
 *
 * <p>Albion-style semantics: the penalty is meant to discourage massing
 * allied players in the same area. The count therefore includes ALL nearby
 * living online players within {@link #SCAN_RADIUS} (including guildmates,
 * partymates and dungeon teammates) — which is exactly the group the debuff
 * is designed to punish.</p>
 *
 * 15-20 players within 32 blocks: -1% damage per extra player (above 14)
 * 21-30 players:                  -2% per extra player
 * 31+  players:                   -3% per extra player
 */
public class AntiZergManager {

    private static final double SCAN_RADIUS = 32.0;

    private final Object guildManager;
    private final Method guildGetGuildOf;
    private final Object partyManager;
    private final Method partyGetParty;
    private final Object dungeonManager;
    private final Method dungeonGetSessionOf;

    public AntiZergManager(JavaPlugin plugin) {
        Object gManager = null;
        Method gMethod = null;
        Object pManager = null;
        Method pMethod = null;
        Object dManager = null;
        Method dMethod = null;

        try {
            Plugin guilds = plugin.getServer().getPluginManager().getPlugin("WalhallaGuilds");
            if (guilds != null && guilds.isEnabled()) {
                gManager = guilds.getClass().getMethod("getGuildManager").invoke(guilds);
                if (gManager != null) {
                    gMethod = gManager.getClass().getMethod("getGuildOf", UUID.class);
                }
            }
        } catch (ReflectiveOperationException ignored) {}

        try {
            Plugin party = plugin.getServer().getPluginManager().getPlugin("WalhallaParty");
            if (party != null && party.isEnabled()) {
                pManager = party.getClass().getMethod("getPartyManager").invoke(party);
                if (pManager != null) {
                    pMethod = pManager.getClass().getMethod("getParty", UUID.class);
                }
            }
        } catch (ReflectiveOperationException ignored) {}

        try {
            Plugin dungeons = plugin.getServer().getPluginManager().getPlugin("WalhallaDungeons");
            if (dungeons != null && dungeons.isEnabled()) {
                dManager = dungeons.getClass().getMethod("getDungeonManager").invoke(dungeons);
                if (dManager != null) {
                    dMethod = dManager.getClass().getMethod("getSessionOf", UUID.class);
                }
            }
        } catch (ReflectiveOperationException ignored) {}

        this.guildManager = gManager;
        this.guildGetGuildOf = gMethod;
        this.partyManager = pManager;
        this.partyGetParty = pMethod;
        this.dungeonManager = dManager;
        this.dungeonGetSessionOf = dMethod;
    }

    /**
     * Returns the outgoing damage multiplier for this player (0.0-1.0).
     * 1.0 = no penalty. Lower = less damage.
     *
     * <p>Counts ALL nearby living online players (including allies) — this is
     * the whole point of the disarray debuff: punishing coordinated mass
     * stacking. Excluding guild/party/dungeon mates would neutralize the
     * mechanic entirely.</p>
     */
    public double getDamageMultiplier(Player player) {
        if (player == null) return 1.0;
        Collection<Player> nearby = player.getLocation().getNearbyPlayers(SCAN_RADIUS);
        int countedPlayers = 1; // include attacker

        for (Player other : nearby) {
            if (other == null || !other.isOnline()) continue;
            if (other.getUniqueId().equals(player.getUniqueId())) continue;
            countedPlayers++;
        }

        if (countedPlayers < 15) return 1.0;

        double penalty = 0.0;
        for (int i = 15; i <= countedPlayers; i++) {
            penalty += penaltyPerPlayer(i);
        }

        return Math.max(0.05, 1.0 - penalty); // floor at 5% of base damage
    }

    private boolean isSameGuild(UUID first, UUID second) {
        if (guildManager == null || guildGetGuildOf == null) return false;
        try {
            Object a = guildGetGuildOf.invoke(guildManager, first);
            Object b = guildGetGuildOf.invoke(guildManager, second);
            return a != null && (a == b || a.equals(b));
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    private boolean isSameParty(UUID first, UUID second) {
        if (partyManager == null || partyGetParty == null) return false;
        try {
            Object a = partyGetParty.invoke(partyManager, first);
            Object b = partyGetParty.invoke(partyManager, second);
            return a != null && a == b;
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    private boolean isSameDungeonSession(UUID first, UUID second) {
        if (dungeonManager == null || dungeonGetSessionOf == null) return false;
        try {
            Object a = dungeonGetSessionOf.invoke(dungeonManager, first);
            Object b = dungeonGetSessionOf.invoke(dungeonManager, second);
            return a != null && a == b;
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    private double penaltyPerPlayer(int playerIndex) {
        if (playerIndex <= 20) return 0.01;
        if (playerIndex <= 30) return 0.02;
        return 0.03;
    }
}