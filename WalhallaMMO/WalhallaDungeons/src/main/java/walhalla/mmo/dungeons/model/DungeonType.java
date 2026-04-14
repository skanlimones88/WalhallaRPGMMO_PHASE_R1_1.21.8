package walhalla.mmo.dungeons.model;

/**
 * Dungeon instance types.
 * CONTESTED: Type 1 open-world portal — same dungeon for all zones; zone determines loot/death rules.
 * DANGEROUS, BLACK: reserved for future static/tower dungeon tiers.
 * CORRUPTED: reserved for Type 4 "Las Nieblas" (Mists equivalent) — not yet implemented.
 */
public enum DungeonType {
    CONTESTED (1, 4,  100, 15, false),
    DANGEROUS (2, 10, 300, 35, false),
    BLACK     (3, 20, 700, 75, false),
    CORRUPTED (1, 1, 1500,150, true); // placeholder — solo invasion dungeon, not yet active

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
