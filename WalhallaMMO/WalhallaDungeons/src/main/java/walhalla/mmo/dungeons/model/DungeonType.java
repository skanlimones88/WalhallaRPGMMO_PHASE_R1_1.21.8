package walhalla.mmo.dungeons.model;

/**
 * Dungeon tiers — aligned with zone types.
 * CONTESTED: solo-friendly, normal loot.
 * DANGEROUS: medium group, better loot.
 * BLACK: full group, best loot.
 * CORRUPTED: weekly special, max rewards.
 */
public enum DungeonType {
    CONTESTED (1, 4,  100, 15, false),
    DANGEROUS (2, 10, 300, 35, false),
    BLACK     (3, 20, 700, 75, false),
    CORRUPTED (4, 25, 1500,150, true);

    /** Minimum players required. */
    public final int minPlayers;
    /** Max players in instance. */
    public final int maxPlayers;
    /** Base WCOIN reward per clear. */
    public final int baseWcoin;
    /** Base dungeon tokens per clear. */
    public final int baseTokens;
    /** Weekly-bonus dungeon (first clear of the week gives double tokens). */
    public final boolean weeklyBonus;

    DungeonType(int minPlayers, int maxPlayers, int baseWcoin, int baseTokens, boolean weeklyBonus) {
        this.minPlayers  = minPlayers;
        this.maxPlayers  = maxPlayers;
        this.baseWcoin   = baseWcoin;
        this.baseTokens  = baseTokens;
        this.weeklyBonus = weeklyBonus;
    }
}
