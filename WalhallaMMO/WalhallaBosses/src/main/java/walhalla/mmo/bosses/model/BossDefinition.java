package walhalla.mmo.bosses.model;

import org.bukkit.entity.EntityType;

import java.util.List;

/**
 * Immutable descriptor for a dungeon boss.
 *
 * lootTableKey : key used by BossLootTable to look up drops
 * wcoinReward  : base WCOIN split among top-3 damage dealers
 * gloriaReward : gloria awarded to all participants
 * affinityKey  : weapon key whose affinity xp is awarded on boss kill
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

    public BossDefinition(String id, String displayName, EntityType entityType,
                          double maxHp, List<BossPhase> phases, String lootTableKey,
                          long wcoinReward, int gloriaReward, String affinityKey) {
        this.id           = id;
        this.displayName  = displayName;
        this.entityType   = entityType;
        this.maxHp        = maxHp;
        this.phases       = List.copyOf(phases);
        this.lootTableKey = lootTableKey;
        this.wcoinReward  = wcoinReward;
        this.gloriaReward = gloriaReward;
        this.affinityKey  = affinityKey;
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
