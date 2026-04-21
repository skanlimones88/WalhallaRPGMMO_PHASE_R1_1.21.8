package walhalla.mmo.bosses.model;

import org.bukkit.entity.EntityType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Immutable descriptor for a dungeon boss.
 *
 * lootTableKey : key used by BossLootTable to look up drops
 * wcoinReward  : base WCOIN split among top-3 damage dealers
 * gloriaReward : gloria awarded to all participants
 * affinityKey  : weapon key whose affinity xp is awarded on boss kill
 * enrageAfterSeconds : elapsed seconds before timed enrage triggers
 */
public final class BossDefinition {

    public final String       id;
    public final String       displayName;
    public final EntityType   entityType;
    public final double       maxHp;
    public final List<BossPhase> phases;   // ordered by hpThreshold descending
    public final String       lootTableKey;
    public final long         wcoinReward;
    public final int          gloriaReward;
    public final String       affinityKey;
    public final int          enrageAfterSeconds;

    public BossDefinition(String id, String displayName, EntityType entityType,
                          double maxHp, List<BossPhase> phases, String lootTableKey,
                          long wcoinReward, int gloriaReward, String affinityKey,
                          int enrageAfterSeconds) {
        this.id           = id;
        this.displayName  = displayName;
        this.entityType   = entityType;
        this.maxHp        = maxHp;
        // Sort descending by hpThreshold at construction so getActivePhase() and BossManager work correctly.
        // BUG-001: List.copyOf() produced an unmodifiable list; BossManager.spawnBoss() then crashed
        // calling sort() on it. Fix: sort a mutable copy first, then freeze.
        List<BossPhase> sorted = new ArrayList<>(phases);
        sorted.sort(Comparator.comparingDouble(BossPhase::hpThreshold).reversed());
        this.phases       = List.copyOf(sorted);
        this.lootTableKey = lootTableKey;
        this.wcoinReward  = wcoinReward;
        this.gloriaReward = gloriaReward;
        this.affinityKey  = affinityKey;
        this.enrageAfterSeconds = Math.max(0, enrageAfterSeconds);
    }

    /** Returns the phase that should be active at the given HP fraction. */
    public BossPhase getActivePhase(double hpFraction) {
        // Phases are stored ascending — find the lowest triggered
        BossPhase active = null;
        for (BossPhase p : phases) {
            if (hpFraction <= p.hpThreshold()) active = p;
        }
        return active; // null = phase 1 / no special phase yet
    }
}
