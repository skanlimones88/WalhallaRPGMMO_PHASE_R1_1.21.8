package walhalla.mmo.quests.model;

import java.util.List;

public final class QuestDefinition {

    public final String             id;
    public final String             displayName;
    public final String             description;
    public final List<QuestObjective> objectives;
    /** true = can be started again after claiming reward. */
    public final boolean            repeatable;
    /** Minimum SWORD/AXE/etc. affinity tier to unlock this quest (0 = always available). */
    public final int                minAffinityTier;

    // Rewards
    public final long  rewardWcoin;
    public final int   rewardGloria;
    public final String rewardAffinityKey;  // null = no affinity reward
    public final int   rewardAffinityXp;

    public QuestDefinition(String id, String displayName, String description,
                           List<QuestObjective> objectives, boolean repeatable,
                           int minAffinityTier, long rewardWcoin, int rewardGloria,
                           String rewardAffinityKey, int rewardAffinityXp) {
        this.id                = id;
        this.displayName       = displayName;
        this.description       = description;
        this.objectives        = List.copyOf(objectives);
        this.repeatable        = repeatable;
        this.minAffinityTier   = minAffinityTier;
        this.rewardWcoin       = rewardWcoin;
        this.rewardGloria      = rewardGloria;
        this.rewardAffinityKey = rewardAffinityKey;
        this.rewardAffinityXp  = rewardAffinityXp;
    }
}
