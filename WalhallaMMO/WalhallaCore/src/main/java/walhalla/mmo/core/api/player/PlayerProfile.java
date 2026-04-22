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

    // Branch system — chosen once, irreversible
    private final Set<Branch> branches = EnumSet.noneOf(Branch.class);
    private final Map<Branch, Long> branchXP = new EnumMap<>(Branch.class);

    // Economy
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

    public synchronized boolean hasBranchesSelected() {
        return !branches.isEmpty();
    }

    public synchronized boolean hasBranch(Branch branch) {
        return branches.contains(branch);
    }

    public synchronized Set<Branch> getBranches() {
        if (branches.isEmpty()) {
            return Collections.unmodifiableSet(EnumSet.noneOf(Branch.class));
        }
        return Collections.unmodifiableSet(EnumSet.copyOf(branches));
    }

    /** Select initial branches. Can only be called when no branches are set. */
    public synchronized boolean selectBranches(Set<Branch> selected) {
        if (!branches.isEmpty()) return false;
        if (selected == null) return false;
        if (selected.size() != 4) return false;
        branches.addAll(selected);
        for (Branch b : selected) branchXP.put(b, 0L);
        dirty = true;
        return true;
    }

    /** Admin-only: force-add a single branch (e.g. unlock 5th branch). */
    public synchronized void addBranch(Branch branch) {
        if (branch == null) return;
        branches.add(branch);
        branchXP.putIfAbsent(branch, 0L);
        dirty = true;
    }

    public synchronized long getBranchXP(Branch branch) {
        return branchXP.getOrDefault(branch, 0L);
    }

    public synchronized void addBranchXP(Branch branch, long amount) {
        if (amount <= 0L) return;
        if (!branches.contains(branch)) return;
        branchXP.merge(branch, amount, Long::sum);
        dirty = true;
    }

    // ── Economy ─────────────────────────────────────────────────────────────

    public synchronized long getWcoin() { return wcoin; }
    public synchronized long getWcraft() { return wcraft; }

    public synchronized void setWcoin(long amount) { wcoin = Math.max(0, amount); dirty = true; }
    public synchronized void setWcraft(long amount) { wcraft = Math.max(0, amount); dirty = true; }
    public synchronized int getCurrentMana() { return currentMana; }
    public synchronized long getManaUpdatedAt() { return manaUpdatedAt; }
    public synchronized boolean hasStoredMana() { return currentMana >= 0; }
    public synchronized void setCurrentMana(int amount) {
        currentMana = Math.max(-1, amount);
        dirty = true;
    }
    public synchronized void setManaUpdatedAt(long timestamp) {
        manaUpdatedAt = Math.max(0L, timestamp);
        dirty = true;
    }

    public synchronized boolean withdrawWcoin(long amount) {
        if (amount <= 0L) return false;
        if (wcoin < amount) return false;
        wcoin -= amount;
        dirty = true;
        return true;
    }

    public synchronized boolean withdrawWcraft(long amount) {
        if (amount <= 0L) return false;
        if (wcraft < amount) return false;
        wcraft -= amount;
        dirty = true;
        return true;
    }

    public synchronized void depositWcoin(long amount) {
        if (amount <= 0L) return;
        wcoin += amount;
        dirty = true;
    }

    public synchronized void depositWcraft(long amount) {
        if (amount <= 0L) return;
        wcraft += amount;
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

    public synchronized boolean isFirstJoin() { return firstJoin; }
    public synchronized void setFirstJoin(boolean firstJoin) { this.firstJoin = firstJoin; }

    public synchronized boolean isOnboardingComplete() { return onboardingComplete; }
    public synchronized void setOnboardingComplete(boolean onboardingComplete) {
        this.onboardingComplete = onboardingComplete;
        dirty = true;
    }

    public synchronized int getPrestigeLevel() { return prestigeLevel; }
    public synchronized void setPrestigeLevel(int prestigeLevel) {
        this.prestigeLevel = Math.max(0, prestigeLevel);
        dirty = true;
    }
    public synchronized void incrementPrestige() {
        this.prestigeLevel++;
        dirty = true;
    }

    // Used when loading from DB
    public synchronized void loadBranch(Branch branch, long xp) {
        if (branch == null) return;
        branches.add(branch);
        branchXP.put(branch, Math.max(0L, xp));
    }

    public synchronized void setBranchXP(Branch branch, long xp) {
        if (branch == null) return;
        if (!branches.contains(branch)) return;
        branchXP.put(branch, Math.max(0L, xp));
        dirty = true;
    }

    public void loadWeaponAffinity(String weaponKey, int points) {
        weaponAffinity.put(weaponKey, points);
    }

    public synchronized void loadManaSnapshot(int currentMana, long manaUpdatedAt) {
        this.currentMana = Math.max(-1, currentMana);
        this.manaUpdatedAt = Math.max(0L, manaUpdatedAt);
    }

    public void resetAllWeaponAffinity() {
        weaponAffinity.clear();
        dirty = true;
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
