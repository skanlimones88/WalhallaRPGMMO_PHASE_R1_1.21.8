package walhalla.mmo.core.managers;

// ─────────────────────────────────────────────────────────────────────────────
// XPManager.java — WalhallaMMO Fase 1
//
// Centralizes ALL branch XP logic:
//   • XP curve:       xpToNextLevel(n) = n * 100 + n^2 * 10   (branch levels)
//   • Max branch lvl: 50
//   • Anti-grind:     3-second burst window per branch + player
//   • Global XP:      sum of all branch XP (calculated on demand)
//   • Level-up:       addBranchXP() returns LevelUpEvent or null
//   • Persistence:    profile.markDirty() → PlayerDataManager auto-flush handles DB write
//
// Integration:
//   BranchManager.grantXP()           → delegate to XPManager.addBranchXP()
//   ValhallaCorePlugin.onEnable()      → new XPManager(playerDataManager, logger)
//   PlayerDataManager.saveAndUnload()  → call xpManager.clearAntiGrindState(uuid)
//   WalhallaAPI                        → expose via getXP() accessor
// ─────────────────────────────────────────────────────────────────────────────

import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Centralized XP service for WalhallaMMO.
 *
 * <p>All branch XP additions must go through this manager so that:
 * <ul>
 *   <li>The XP curve ({@code level * 100 + level^2 * 10}) is enforced consistently.</li>
 *   <li>The 3-second anti-grind burst window is respected per branch/player combo.</li>
 *   <li>Level-up detection happens in one place and returns a rich event object.</li>
 *   <li>Global XP (sum of all branches) is computable at any time.</li>
 * </ul>
 */
public class XPManager {

    // ── Constants ─────────────────────────────────────────────────────────────

    /** Maximum level any branch can reach. */
    public static final int MAX_BRANCH_LEVEL = 50;

    /**
     * Anti-grind burst window: 3 000 ms (3 seconds).
     * A second XP grant for the same player + branch within this window is penalised.
     */
    private static final long BURST_WINDOW_MS = 3_000L;

    /**
     * Penalty factor applied to XP grants that land inside the burst window.
     * {@code 0.0} = fully blocked; {@code 0.5} = half XP; {@code 1.0} = no penalty.
     * WalhallaMMO canon uses 0.0 (block entirely within the 3-second window).
     */
    private static final double BURST_PENALTY_FACTOR = 0.0;

    // ── Dependencies ──────────────────────────────────────────────────────────

    private final PlayerDataManager playerDataManager;
    private final Logger logger;

    // ── Anti-grind state (in-memory only, never persisted) ────────────────────
    //
    // Key: UUID + ":" + branch.name()  →  timestamp of last XP grant (millis)
    //
    private final ConcurrentHashMap<String, Long> lastGrantTimestamp = new ConcurrentHashMap<>();

    // ── Constructor ───────────────────────────────────────────────────────────

    public XPManager(PlayerDataManager playerDataManager, Logger logger) {
        this.playerDataManager = playerDataManager;
        this.logger = logger;
    }

    // ═════════════════════════════════════════════════════════════════════════
    // PUBLIC API
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Add branch XP to a player's profile.
     *
     * <p>Enforces:
     * <ol>
     *   <li>Anti-grind 3-second burst window (blocks/reduces repeat grants).</li>
     *   <li>Hard XP cap at {@link #MAX_BRANCH_LEVEL} (level 50).</li>
     *   <li>Marks the profile dirty so {@code PlayerDataManager} flushes to SQLite.</li>
     * </ol>
     *
     * @param profile the loaded {@link PlayerProfile} (must not be null)
     * @param branch  the branch receiving XP (player must own it)
     * @param rawXp   raw XP amount before anti-grind filtering (must be &gt; 0)
     * @return a {@link LevelUpEvent} if the player levelled up, otherwise {@code null}
     */
    public LevelUpEvent addBranchXP(PlayerProfile profile, Branch branch, int rawXp) {
        if (profile == null || branch == null || rawXp <= 0) return null;
        if (!profile.hasBranch(branch)) return null;

        // ── Anti-grind burst window check ─────────────────────────────────────
        String burstKey = profile.getUuid() + ":" + branch.name();
        long now = System.currentTimeMillis();
        Long last = lastGrantTimestamp.get(burstKey);
        if (last != null && (now - last) < BURST_WINDOW_MS) {
            if (BURST_PENALTY_FACTOR == 0.0) {
                return null; // Fully blocked — too fast, no XP
            }
            rawXp = (int) Math.max(1, Math.floor(rawXp * BURST_PENALTY_FACTOR));
        }
        lastGrantTimestamp.put(burstKey, now);

        // ── Cap: never exceed max-level XP threshold ──────────────────────────
        int levelBefore = getBranchLevel(profile, branch);
        if (levelBefore >= MAX_BRANCH_LEVEL) return null;

        long maxXpAllowed = totalXPForBranchLevel(MAX_BRANCH_LEVEL);
        long currentXp    = profile.getBranchXP(branch);
        long grantable    = maxXpAllowed - currentXp;
        if (grantable <= 0) return null;

        int actualXp = (int) Math.min(rawXp, grantable);

        // ── Apply XP (profile.addBranchXP calls markDirty internally) ─────────
        profile.addBranchXP(branch, actualXp);

        // ── Level-up detection ────────────────────────────────────────────────
        int levelAfter = getBranchLevel(profile, branch);
        if (levelAfter > levelBefore) {
            LevelUpEvent event = new LevelUpEvent(
                    profile.getUuid(),
                    branch,
                    levelBefore,
                    levelAfter,
                    profile.getBranchXP(branch),
                    calculateGlobalXP(profile)
            );
            if (logger != null) {
                logger.info("[XPManager] Level-up: " + event);
            }
            return event;
        }
        return null;
    }

    /**
     * XP required to advance from {@code currentLevel} to {@code currentLevel + 1}.
     *
     * <p>Formula: {@code (currentLevel + 1) * 100 + (currentLevel + 1)^2 * 10}
     *
     * <p>Examples:
     * <pre>
     *   Level 0 → 1 :   1*100 + 1*10   =    110 XP
     *   Level 1 → 2 :   2*100 + 4*10   =    240 XP
     *   Level 9 → 10:  10*100 + 100*10 =  2 000 XP
     *   Level 49 → 50: 50*100 + 2500*10 = 30 000 XP
     * </pre>
     *
     * @param currentLevel the player's current branch level (0 = no levels yet)
     * @return XP needed to reach the next level, or 0 if already at {@link #MAX_BRANCH_LEVEL}
     */
    public int getXPToNextLevel(int currentLevel) {
        if (currentLevel >= MAX_BRANCH_LEVEL) return 0;
        int n = currentLevel + 1; // the level being unlocked
        return n * 100 + n * n * 10;
    }

    /**
     * Derive the current branch level from the profile's cumulative branch XP.
     *
     * @param profile the player profile
     * @param branch  the branch to query
     * @return level reached (0 = below level 1; max = {@link #MAX_BRANCH_LEVEL})
     */
    public int getBranchLevel(PlayerProfile profile, Branch branch) {
        if (profile == null || branch == null) return 0;
        return levelFromXP(profile.getBranchXP(branch));
    }

    /**
     * XP still needed to reach the next branch level.
     *
     * @param profile the player profile
     * @param branch  the branch to query
     * @return XP remaining, or 0 if at max level
     */
    public int getXPToNextBranchLevel(PlayerProfile profile, Branch branch) {
        if (profile == null || branch == null) return 0;
        int level = getBranchLevel(profile, branch);
        if (level >= MAX_BRANCH_LEVEL) return 0;
        long threshold = totalXPForBranchLevel(level + 1);
        long current   = profile.getBranchXP(branch);
        return (int) Math.max(0, threshold - current);
    }

    /**
     * Global XP for a player: sum of XP across all branches.
     * This is NOT persisted separately — it is computed on demand from branch data.
     *
     * @param profile the player profile
     * @return total XP across every branch
     */
    public long calculateGlobalXP(PlayerProfile profile) {
        if (profile == null) return 0L;
        long total = 0L;
        for (Branch b : Branch.values()) {
            total += profile.getBranchXP(b);
        }
        return total;
    }

    /**
     * Clear all anti-grind burst state for a player.
     * Must be called when the player disconnects to free memory and avoid stale state.
     *
     * @param uuid the player's UUID
     */
    public void clearAntiGrindState(UUID uuid) {
        if (uuid == null) return;
        String prefix = uuid + ":";
        lastGrantTimestamp.keySet().removeIf(k -> k.startsWith(prefix));
    }

    // ═════════════════════════════════════════════════════════════════════════
    // INTERNAL HELPERS
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Cumulative XP required to reach {@code targetLevel} from 0.
     * Sums {@link #getXPToNextLevel} for every level from 0 to targetLevel - 1.
     *
     * @param targetLevel desired level (1-based)
     * @return total cumulative XP threshold
     */
    long totalXPForBranchLevel(int targetLevel) {
        if (targetLevel <= 0) return 0L;
        long total = 0L;
        for (int i = 0; i < Math.min(targetLevel, MAX_BRANCH_LEVEL); i++) {
            total += getXPToNextLevel(i);
        }
        return total;
    }

    /**
     * Compute the highest level achieved from {@code cumulativeXP}.
     * Iterates at most {@link #MAX_BRANCH_LEVEL} (50) times.
     *
     * @param cumulativeXP total accumulated XP in a branch
     * @return derived level
     */
    private int levelFromXP(long cumulativeXP) {
        int  level       = 0;
        long accumulated = 0L;
        while (level < MAX_BRANCH_LEVEL) {
            long xpForNext = getXPToNextLevel(level);
            if (accumulated + xpForNext > cumulativeXP) break;
            accumulated += xpForNext;
            level++;
        }
        return level;
    }

    // ═════════════════════════════════════════════════════════════════════════
    // INNER CLASS — LevelUpEvent
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Immutable value object returned by {@link #addBranchXP} when a level-up occurs.
     *
     * <p>Callers (typically {@code BranchManager} or a Bukkit event listener) should
     * read this to show titles, play sounds, trigger rewards, etc.
     */
    public static final class LevelUpEvent {

        private final UUID   playerUuid;
        private final Branch branch;
        private final int    previousLevel;
        private final int    newLevel;
        private final long   branchXPTotal;
        private final long   globalXPTotal;

        LevelUpEvent(UUID playerUuid, Branch branch,
                     int previousLevel, int newLevel,
                     long branchXPTotal, long globalXPTotal) {
            this.playerUuid    = playerUuid;
            this.branch        = branch;
            this.previousLevel = previousLevel;
            this.newLevel      = newLevel;
            this.branchXPTotal = branchXPTotal;
            this.globalXPTotal = globalXPTotal;
        }

        /** UUID of the player who levelled up. */
        public UUID getPlayerUuid()    { return playerUuid; }

        /** Branch that triggered the level-up. */
        public Branch getBranch()      { return branch; }

        /** Level before this XP grant. */
        public int getPreviousLevel()  { return previousLevel; }

        /** New (higher) level after this XP grant. */
        public int getNewLevel()       { return newLevel; }

        /** Cumulative XP in this branch after the grant. */
        public long getBranchXPTotal() { return branchXPTotal; }

        /** Total XP across all branches after the grant (global XP). */
        public long getGlobalXPTotal() { return globalXPTotal; }

        /** {@code true} if the player jumped more than one level in a single grant. */
        public boolean isMultiLevelUp() { return (newLevel - previousLevel) > 1; }

        @Override
        public String toString() {
            return "LevelUpEvent{uuid=" + playerUuid
                    + ", branch=" + branch.name()
                    + ", " + previousLevel + " → " + newLevel
                    + ", branchXP=" + branchXPTotal
                    + ", globalXP=" + globalXPTotal + "}";
        }
    }
}
