package walhalla.mmo.events.boss;

import org.bukkit.entity.EntityType;

/**
 * Weekly world boss definitions.
 * DANGEROUS spawns Wednesday, BLACK spawns Friday.
 */
public enum WorldBossType {
    DANGEROUS(
        "Golem of the Iron Wastes",
        EntityType.RAVAGER,
        500,        // max HP (attribute)
        15 * 60,    // enrage seconds (15 min)
        3.0,        // enrage damage multiplier
        1_500,      // base WCOIN for top guild
        0.05        // min guild damage % for loot
    ),
    BLACK(
        "The Void Harbinger",
        EntityType.WITHER,
        800,
        0,          // no enrage — respawns next week if not killed
        1.0,
        3_000,
        0.05
    );

    public final String displayName;
    public final EntityType entityType;
    public final double maxHp;
    public final int enrageSeconds;       // 0 = no enrage
    public final double enrageDmgMult;
    public final int baseWcoinReward;
    public final double minContribPercent;

    WorldBossType(String displayName, EntityType entityType, double maxHp,
                  int enrageSeconds, double enrageDmgMult, int baseWcoinReward,
                  double minContribPercent) {
        this.displayName      = displayName;
        this.entityType       = entityType;
        this.maxHp            = maxHp;
        this.enrageSeconds    = enrageSeconds;
        this.enrageDmgMult    = enrageDmgMult;
        this.baseWcoinReward  = baseWcoinReward;
        this.minContribPercent = minContribPercent;
    }
}
