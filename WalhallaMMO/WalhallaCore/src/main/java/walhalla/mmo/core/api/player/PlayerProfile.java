package walhalla.mmo.core.api.player;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PlayerProfile {

    private final UUID uuid;
    private final String playerName;

    // Branch system — chosen once, irreversible.
    // Guarded by `branchLock` — mutations and iterations both need the lock.
    private final Object branchLock = new Object();
    private final Set<Branch> branches = EnumSet.noneOf(Branch.class);
    private final Map<Branch, Long> branchXP = new EnumMap<>(Branch.class);

    // Economy — primitives are volatile so other threads see latest value;
    // atomic withdrawals are guarded by `economyLock`.
    private final Object economyLock = new Object();
    private volatile long wcoin;
    private volatile long wcraft;

    // Mana snapshot persisted across sessions (-1 means uninitialized/non-mage yet).
    private volatile int currentMana = -1;
    private volatile long manaUpdatedAt = 0L;

    // Weapon affinity: material name → affinity points
    private final Map<String, Integer> weaponAffinity = new ConcurrentHashMap<>();

    // Skill XP: skillId → XP acumulada (e.g., "sword_estocada" → 340)
    private final Map<String, Integer> skillXP = new ConcurrentHashMap<>();

    // Dirty flag — true means unsaved changes exist
    private volatile boolean dirty = false;

    // Set to true when profile was just created (first ever join)
    private volatile boolean firstJoin = false;
    // Set to true once onboarding flow has been completed.
    private volatile boolean onboardingComplete = false;
    // Endgame progression loop: prestige count (voluntary resets).
    private volatile int prestigeLevel = 0;

    public PlayerProfile(UUID uuid, String playerName) {
        this.uuid = uuid;
        this.playerName = playerName;
        this.wcoin = 0;
        this.wcraft = 0;
    }

    // ── Branch ──────────────────────────────────────────────────────────────

    public boolean hasBranchesSelected() {
        synchronized (branchLock) {
            return !branches.isEmpty();
        }
    }

    public boolean hasBranch(Branch branch) {
        synchronized (branchLock) {
            return branches.contains(branch);
        }
    }

    /** Returns a defensive snapshot — safe for async iteration during save. */
    public Set<Branch> getBranches() {
        synchronized (branchLock) {
            if (branches.isEmpty()) return Collections.emptySet();
            return Collections.unmodifiableSet(EnumSet.copyOf(branches));
        }
    }

    /** Select initial branches. Can only be called when no branches are set. */
    public boolean selectBranches(Set<Branch> selected) {
        if (selected == null || selected.size() != 4) return false;
        synchronized (branchLock) {
            if (!branches.isEmpty()) return false;
            branches.addAll(selected);
            for (Branch b : selected) branchXP.put(b, 0L);
        }
        dirty = true;
        return true;
    }

    /** Admin-only: force-add a single branch (e.g. unlock 5th branch). */
    public void addBranch(Branch branch) {
        if (branch == null) return;
        synchronized (branchLock) {
            branches.add(branch);
            branchXP.putIfAbsent(branch, 0L);
        }
        dirty = true;
    }

    public long getBranchXP(Branch branch) {
        if (branch == null) return 0L;
        synchronized (branchLock) {
            return branchXP.getOrDefault(branch, 0L);
        }
    }

    public void addBranchXP(Branch branch, long amount) {
        if (branch == null || amount == 0L) return;
        synchronized (branchLock) {
            if (!branches.contains(branch)) return;
            branchXP.merge(branch, amount, Long::sum);
        }
        dirty = true;
    }

    // ── Economy ─────────────────────────────────────────────────────────────

    public long getWcoin() { return wcoin; }
    public long getWcraft() { return wcraft; }

    public void setWcoin(long amount) {
        synchronized (economyLock) {
            wcoin = Math.max(0, amount);
        }
        dirty = true;
    }
    public void setWcraft(long amount) {
        synchronized (economyLock) {
            wcraft = Math.max(0, amount);
        }
        dirty = true;
    }
    public int getCurrentMana() { return currentMana; }
    public long getManaUpdatedAt() { return manaUpdatedAt; }
    public boolean hasStoredMana() { return currentMana >= 0; }
    public void setCurrentMana(int amount) {
        currentMana = Math.max(-1, amount);
        dirty = true;
    }
    public void setManaUpdatedAt(long timestamp) {
        manaUpdatedAt = Math.max(0L, timestamp);
        dirty = true;
    }

    /** Atomic: either fully withdraws or fails. Safe under concurrent calls. */
    public boolean withdrawWcoin(long amount) {
        if (amount <= 0) return amount == 0;
        synchronized (economyLock) {
            if (wcoin < amount) return false;
            wcoin -= amount;
        }
        dirty = true;
        return true;
    }

    /** Atomic: either fully withdraws or fails. Safe under concurrent calls. */
    public boolean withdrawWcraft(long amount) {
        if (amount <= 0) return amount == 0;
        synchronized (economyLock) {
            if (wcraft < amount) return false;
            wcraft -= amount;
        }
        dirty = true;
        return true;
    }

    public void depositWcoin(long amount) {
        if (amount <= 0) return;
        synchronized (economyLock) {
            wcoin += amount;
        }
        dirty = true;
    }
    public void depositWcraft(long amount) {
        if (amount <= 0) return;
        synchronized (economyLock) {
            wcraft += amount;
        }
        dirty = true;
    }

    // ── Weapon Affinity ──────────────────────────────────────────────────────

    public int getWeaponAffinity(String weaponKey) {
        return weaponAffinity.getOrDefault(weaponKey, 0);
    }

    public void addWeaponAffinity(String weaponKey, int amount) {
        weaponAffinity.merge(weaponKey, amount, Integer::sum);
        dirty = true;
    }

    public Map<String, Integer> getAllWeaponAffinity() {
        return Collections.unmodifiableMap(weaponAffinity);
    }

    // ── Internal ─────────────────────────────────────────────────────────────

    public UUID getUuid() { return uuid; }
    public String getPlayerName() { return playerName; }

    public boolean isDirty() { return dirty; }
    public void markClean() { dirty = false; }
    public void markDirty() { dirty = true; }

    public boolean isFirstJoin() { return firstJoin; }
    public void setFirstJoin(boolean firstJoin) { this.firstJoin = firstJoin; }

    public boolean isOnboardingComplete() { return onboardingComplete; }
    public void setOnboardingComplete(boolean onboardingComplete) {
        this.onboardingComplete = onboardingComplete;
        dirty = true;
    }

    public int getPrestigeLevel() { return prestigeLevel; }
    public void setPrestigeLevel(int prestigeLevel) {
        this.prestigeLevel = Math.max(0, prestigeLevel);
        dirty = true;
    }
    public void incrementPrestige() {
        this.prestigeLevel++;
        dirty = true;
    }

    // Used when loading from DB
    public void loadBranch(Branch branch, long xp) {
        if (branch == null) return;
        synchronized (branchLock) {
            branches.add(branch);
            branchXP.put(branch, xp);
        }
    }

    public void setBranchXP(Branch branch, long xp) {
        if (branch == null) return;
        synchronized (branchLock) {
            if (!branches.contains(branch)) return;
            branchXP.put(branch, Math.max(0L, xp));
        }
        dirty = true;
    }

    public void loadWeaponAffinity(String weaponKey, int points) {
        if (weaponKey == null) return;
        weaponAffinity.put(weaponKey, points);
    }

    public void loadManaSnapshot(int currentMana, long manaUpdatedAt) {
        this.currentMana = Math.max(-1, currentMana);
        this.manaUpdatedAt = Math.max(0L, manaUpdatedAt);
    }

    public void resetAllWeaponAffinity() {
        weaponAffinity.clear();
        dirty = true;
    }

    /**
     * Consistent snapshot of branch XP for persistence — returned map can be
     * iterated safely on any thread.
     */
    public Map<Branch, Long> snapshotBranchXP() {
        synchronized (branchLock) {
            if (branchXP.isEmpty()) return Collections.emptyMap();
            return Collections.unmodifiableMap(new EnumMap<>(branchXP));
        }
    }

    // ── Skill XP ─────────────────────────────────────────────────────────────

    public int getSkillXP(String skillId) {
        return skillXP.getOrDefault(skillId, 0);
    }

    public void addSkillXP(String skillId, int amount) {
        skillXP.merge(skillId, amount, Integer::sum);
        dirty = true;
    }

    public Map<String, Integer> getSkillXPMap() {
        return Collections.unmodifiableMap(skillXP);
    }

    /** Used only by DatabaseManager when loading. */
    public void loadSkillXP(Map<String, Integer> data) {
        skillXP.clear();
        skillXP.putAll(data);
    }

    public void resetAllSkillXP() {
        skillXP.clear();
        dirty = true;
    }
}