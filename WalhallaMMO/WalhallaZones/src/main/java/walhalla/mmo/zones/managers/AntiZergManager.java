package walhalla.mmo.zones.managers;

import org.bukkit.entity.Player;

import java.util.Collection;

/**
 * Disarray debuff: large groups receive a damage penalty.
 *
 * 15-20 players within 32 blocks: -1% damage per extra player (above 14)
 * 21-30 players:                  -2% per extra player
 * 31+  players:                   -3% per extra player
 */
public class AntiZergManager {

    private static final double SCAN_RADIUS = 32.0;

    /**
     * Returns the outgoing damage multiplier for this player (0.0–1.0).
     * 1.0 = no penalty. Lower = less damage.
     */
    public double getDamageMultiplier(Player player) {
        Collection<Player> nearby = player.getLocation()
            .getNearbyPlayers(SCAN_RADIUS);
        // +1 for the player themselves
        int count = nearby.size() + 1;

        if (count < 15) return 1.0;

        double penalty = 0.0;
        for (int i = 15; i <= count; i++) {
            penalty += penaltyPerPlayer(i);
        }

        return Math.max(0.05, 1.0 - penalty); // floor at 5% of base damage
    }

    private double penaltyPerPlayer(int playerIndex) {
        if (playerIndex <= 20) return 0.01;
        if (playerIndex <= 30) return 0.02;
        return 0.03;
    }
}
