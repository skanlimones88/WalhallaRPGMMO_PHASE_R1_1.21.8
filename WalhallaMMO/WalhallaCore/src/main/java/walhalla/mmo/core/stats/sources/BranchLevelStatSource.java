package walhalla.mmo.core.stats.sources;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.managers.XPManager;
import walhalla.mmo.core.stats.Stat;
import walhalla.mmo.core.stats.StatSource;

import java.util.EnumMap;
import java.util.Map;

/**
 * A {@link StatSource} whose contribution is (branch level) × (per-level value) for a
 * single (branch, stat) pair.
 *
 * <p>Contributes 0 for non-players and for players whose profile does not include the
 * target branch. Reads the level via {@link XPManager#getBranchLevel} — same source of
 * truth the UI uses.</p>
 */
public final class BranchLevelStatSource implements StatSource {

    private final Branch branch;
    private final Stat stat;
    private final double perLevel;

    public BranchLevelStatSource(Branch branch, Stat stat, double perLevel) {
        this.branch = branch;
        this.stat = stat;
        this.perLevel = perLevel;
    }

    public Branch branch()   { return branch; }
    public Stat stat()       { return stat; }
    public double perLevel() { return perLevel; }

    @Override
    public double contribute(LivingEntity entity) {
        if (!(entity instanceof Player player)) return 0.0D;
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) return 0.0D;
        if (!profile.hasBranch(branch)) return 0.0D;
        XPManager xp = WalhallaAPI.get().getXP();
        int level = xp == null ? 0 : xp.getBranchLevel(profile, branch);
        if (level <= 0) return 0.0D;
        return level * perLevel;
    }

    /**
     * Utility: index a set of per-(branch,stat) contributions for bulk registration.
     *
     * @return map branch → stat → per-level value (empty maps pruned).
     */
    public static Map<Branch, Map<Stat, Double>> emptyTable() {
        return new EnumMap<>(Branch.class);
    }
}
