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
    private long wcoin;
    private long wcraft;
    // Mana snapshot persisted across sessions (-1 means uninitialized/non-mage yet).
    private int currentMana = -1;
    private long manaUpdatedAt = 0L;

    // Weapon affinity: material name → affinity points
    private final Map<String, Integer> weaponAffinity = new ConcurrentHashMap<>();

    // Skill XP: skillId → XP acumulada (e.g., "sword_estocada" → 340)
    private final Map<String, Integer> skillXP = new ConcurrentHashMap<>();

    // Dirty flag — true means unsaved changes exist
    private volatile boolean dirty = false;

    // Set to true when profile was just created (first ever join)
    private boolean firstJoin = false;
    // Set to true once onboarding flow has been completed.
    private boolean onboardingComplete = false;
    // Endgame progression loop: prestige count (voluntary resets).
    private int prestigeLevel = 0;

    public PlayerProfile(UUID uuid, String playerName) {
        this.uuid = uuid;
        this.playerName = playerName;
        this.wcoin = 0;
        this.wcraft = 0;
    }

    // ── Branch ──────────────────────────────────────────────────────────────

    public boolean hasBranchesSelected() {
        return !branches.isEmpty();
    }

    public boolean hasBranch(Branch branch) {
        return branches.contains(branch);
    }

    public Set<Branch> getBranches() {
        return Collections.unmodifiableSet(branches);
    }

    /** Select initial branches. Can only be called when no branches are set. */
    public boolean selectBranches(Set<Branch> selected) {
        if (!branches.isEmpty()) return false;
        if (selected.size() != 4) return false;
        branches.addAll(selected);
        for (Branch b : selected) branchXP.put(b, 0L);
        dirty = true;
        return true;
    }

    /** Admin-only: force-add a single branch (e.g. unlock 5th branch). */
    public void addBranch(Branch branch) {
        branches.add(branch);
        branchXP.putIfAbsent(branch, 0L);
        dirty = true;
    }

    public long getBranchXP(Branch branch) {
        return branchXP.getOrDefault(branch, 0L);
    }

    public void addBranchXP(Branch branch, long amount) {
        if (!branches.contains(branch)) return;
        branchXP.merge(branch, amount, Long::sum);
        dirty = true;
    }

    // ── Economy ─────────────────────────────────────────────────────────────

    public long getWcoin() { return wcoin; }
    public long getWcraft() { return wcraft; }

    public void setWcoin(long amount) { wcoin = Math.max(0, amount); dirty = true; }
    public void setWcraft(long amount) { wcraft = Math.max(0, amount); dirty = true; }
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

    public boolean withdrawWcoin(long amount) {
        if (wcoin < amount) return false;
        wcoin -= amount;
        dirty = true;
        return true;
    }

    public boolean withdrawWcraft(long amount) {
        if (wcraft < amount) return false;
        wcraft -= amount;
        dirty = true;
        return true;
    }

    public void depositWcoin(long amount) { wcoin += Math.max(0, amount); dirty = true; }
    public void depositWcraft(long amount) { wcraft += Math.max(0, amount); dirty = true; }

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
        branches.add(branch);
        branchXP.put(branch, xp);
    }

    public void setBranchXP(Branch branch, long xp) {
        if (!branches.contains(branch)) return;
        branchXP.put(branch, Math.max(0L, xp));
        dirty = true;
    }

    public void loadWeaponAffinity(String weaponKey, int points) {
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
