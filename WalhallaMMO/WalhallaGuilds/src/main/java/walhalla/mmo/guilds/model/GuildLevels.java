package walhalla.mmo.guilds.model;

/**
 * Authoritative level table for the Guild progression system (CANON §10).
 * Source: BASE_CONCEPT_v1.md + CONCEPT_UPGRADE_v2.md §10.
 */
public final class GuildLevels {
    public static final int MAX_LEVEL = 10;

    // Index = level (1..10). Index 0 is unused placeholder.
    // TODO: reconcile with SKLAN_AI_WORKPLAN §4 — that document lists 800 GEXP to reach level 4;
    //       CANON table uses 1000. We follow the CANON.
    private static final long[] XP_THRESHOLD = {
        0,      // (unused)
        0,      // L1
        200,    // L2
        500,    // L3
        1000,   // L4
        1800,   // L5
        2800,   // L6
        4000,   // L7
        5500,   // L8
        7500,   // L9
        10000   // L10
    };

    private static final int[] MAX_MEMBERS = {
        0,      // (unused)
        5, 10, 15, 17, 20, 22, 25, 30, 40, 50
    };

    private GuildLevels() {}

    public static int maxMembersFor(int level) {
        int clamped = Math.max(1, Math.min(MAX_LEVEL, level));
        return MAX_MEMBERS[clamped];
    }

    public static long xpRequiredFor(int level) {
        int clamped = Math.max(1, Math.min(MAX_LEVEL, level));
        return XP_THRESHOLD[clamped];
    }

    /** Given current total GEXP, returns the highest level whose threshold it meets. */
    public static int levelForXp(long totalXp) {
        for (int lvl = MAX_LEVEL; lvl >= 1; lvl--) {
            if (totalXp >= XP_THRESHOLD[lvl]) return lvl;
        }
        return 1;
    }

    public static boolean hasBankAccess(int level)            { return level >= 2; }
    public static boolean hasCraftingStation(int level)        { return level >= 3; }
    public static boolean canConquerFirstTerritory(int level)  { return level >= 5; }
    public static boolean canConquerSecondTerritory(int level) { return level >= 8; }
    public static boolean hasWeeklyEvent(int level)            { return level >= 10; }
}
