package walhalla.mmo.core;

import walhalla.mmo.core.api.CombatStats;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;

/**
 * Derives combat stats from a player's branch XP.
 * Stateless — call compute() any time you need current stats.
 *
 * Scaling: every XP_PER_POINT branch XP = 1 stat point.
 * At 100 000 XP = 100 pts (reasonable end-game).
 */
public class CombatStatsProvider {

    private static final long XP_PER_POINT = 1_000L;

    public CombatStats compute(PlayerProfile profile) {
        int str  = pts(profile, Branch.GUERRERO);
        int intel = pts(profile, Branch.MAGO);
        int end  = pts(profile, Branch.TANQUE);
        int dex  = pts(profile, Branch.CAZADOR);
        return new CombatStats(str, intel, end, dex);
    }

    private static int pts(PlayerProfile profile, Branch branch) {
        return (int)(profile.getBranchXP(branch) / XP_PER_POINT);
    }
}
