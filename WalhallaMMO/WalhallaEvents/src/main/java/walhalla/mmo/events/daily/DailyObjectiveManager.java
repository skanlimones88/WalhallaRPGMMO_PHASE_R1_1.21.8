package walhalla.mmo.events.daily;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.events.WalhallaDailyProgressEvent;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.events.db.EventsDatabase;
import walhalla.mmo.events.db.EventsDatabase.DailyRecord;
import walhalla.mmo.events.db.EventsDatabase.DailySlotRecord;
import walhalla.mmo.events.db.EventsDatabase.DailyStreakRecord;

import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Multi-objective daily manager.
 *
 * Features:
 * - 3 concurrent daily objectives (configurable)
 * - one reroll per day (sink)
 * - streak multiplier
 * - weekly meta reward after N claimed daily objectives
 */
public class DailyObjectiveManager {

    public enum RerollResult {
        SUCCESS,
        SLOT_INVALID,
        SLOT_NOT_FOUND,
        SLOT_ALREADY_CLAIMED,
        ALREADY_USED_TODAY,
        INSUFFICIENT_FUNDS,
        ERROR
    }

    private final EventsDatabase db;
    private final Plugin plugin;
    private final Random rng = new Random();
    private final Map<UUID, CacheEntry> cache = new ConcurrentHashMap<>();
    private final Set<String> loadInFlight = ConcurrentHashMap.newKeySet();
    private final Set<UUID> claimInFlight = ConcurrentHashMap.newKeySet();
    private final Set<UUID> rerollInFlight = ConcurrentHashMap.newKeySet();

    private final int objectivesPerDay;
    private final long rewardWcoinMin;
    private final long rewardWcoinMax;
    private final long weeklyMetaRewardWcoin;
    private final int weeklyMetaClaimedTarget;
    private final long rerollCostWcoin;
    private final double streakBonusPerDay;
    private final double streakMultiplierCap;

    private record CacheEntry(String dateKey, List<DailySlotRecord> records) {}

    public DailyObjectiveManager(EventsDatabase db, Plugin plugin) {
        this.db = db;
        this.plugin = plugin;
        var cfg = plugin.getConfig();
        this.objectivesPerDay = Math.max(1, cfg.getInt("daily.objectives-per-day", 3));
        this.rewardWcoinMin = Math.max(1L, cfg.getLong("daily.rewards.wcoin-min", 200L));
        this.rewardWcoinMax = Math.max(rewardWcoinMin, cfg.getLong("daily.rewards.wcoin-max", 2_000L));
        this.weeklyMetaRewardWcoin = Math.max(0L, cfg.getLong("daily.weekly.reward-wcoin", 5_000L));
        this.weeklyMetaClaimedTarget = Math.max(1, cfg.getInt("daily.weekly.claimed-objectives-target", 5));
        this.rerollCostWcoin = Math.max(0L, cfg.getLong("daily.reroll.cost-wcoin", 10L));
        this.streakBonusPerDay = clamp(cfg.getDouble("daily.streak.bonus-per-day", 0.20D), 0.0D, 2.0D);
        this.streakMultiplierCap = Math.max(1.0D, cfg.getDouble("daily.streak.cap-multiplier", 5.0D));
    }

    // ── API ───────────────────────────────────────────────────────────────────

    /**
     * Legacy-compatible accessor: returns slot #1.
     */
    public DailyRecord getOrCreate(UUID uuid) {
        List<DailySlotRecord> records = getOrCreateAll(uuid);
        if (records.isEmpty()) return fallbackRecord();
        DailySlotRecord first = records.get(0);
        return new DailyRecord(first.objectiveType(), first.target(), first.progress(), first.claimed());
    }

    /**
     * Legacy-compatible async accessor: returns slot #1.
     */
    public void getOrCreateAsync(UUID uuid, Consumer<DailyRecord> callback) {
        getOrCreateAllAsync(uuid, records -> {
            DailyRecord record;
            if (records.isEmpty()) {
                record = fallbackRecord();
            } else {
                DailySlotRecord first = records.get(0);
                record = new DailyRecord(first.objectiveType(), first.target(), first.progress(), first.claimed());
            }
            callback.accept(record);
        });
    }

    public List<DailySlotRecord> getOrCreateAll(UUID uuid) {
        String today = todayKey();
        List<DailySlotRecord> cached = getCached(uuid, today);
        if (!cached.isEmpty()) return cached;

        preload(uuid);
        return fallbackRecords();
    }

    public void getOrCreateAllAsync(UUID uuid, Consumer<List<DailySlotRecord>> callback) {
        String today = todayKey();
        List<DailySlotRecord> cached = getCached(uuid, today);
        if (!cached.isEmpty()) {
            runOnMain(() -> callback.accept(cached));
            return;
        }

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            List<DailySlotRecord> records = loadOrCreateFromDb(uuid, today);
            cache.put(uuid, new CacheEntry(today, records));
            runOnMain(() -> callback.accept(records));
        });
    }

    /** Preloads today's objective bundle asynchronously (safe to call frequently). */
    public void preload(UUID uuid) {
        String today = todayKey();
        if (!getCached(uuid, today).isEmpty()) return;

        String key = loadKey(uuid, today);
        if (!loadInFlight.add(key)) return;

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                List<DailySlotRecord> records = loadOrCreateFromDb(uuid, today);
                cache.put(uuid, new CacheEntry(today, records));
            } finally {
                loadInFlight.remove(key);
            }
        });
    }

    /**
     * Advance progress for an objective type.
     * @param amount how much to add (e.g. 1 mob kill = 1)
     */
    public void progress(UUID uuid, DailyObjectiveType type, int amount) {
        if (amount <= 0) return;
        String today = todayKey();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            List<DailySlotRecord> records = loadOrCreateFromDb(uuid, today);
            List<DailySlotRecord> updated = new ArrayList<>(records.size());
            boolean changed = false;

            for (DailySlotRecord rec : records) {
                int progress = rec.progress();
                if (!rec.claimed() && rec.objectiveType().equals(type.name())) {
                    int newProgress = Math.min(rec.progress() + amount, rec.target());
                    if (newProgress != rec.progress()) {
                        db.updateDailySlotProgress(uuid, today, rec.slot(), newProgress);
                        progress = newProgress;
                        changed = true;
                        fireDailyProgress(uuid, type.name(), newProgress, rec.target(), false);
                    }
                }
                updated.add(new DailySlotRecord(rec.slot(), rec.objectiveType(), rec.target(), progress, rec.claimed()));
            }

            if (changed) {
                cache.put(uuid, new CacheEntry(today, sortSlots(updated)));
            } else {
                cache.put(uuid, new CacheEntry(today, records));
            }
        });
    }

    /** Returns true if at least one daily objective is complete but not yet claimed. */
    public boolean canClaim(UUID uuid) {
        String today = todayKey();
        List<DailySlotRecord> records = getCached(uuid, today);
        if (records.isEmpty()) {
            preload(uuid);
            return false;
        }
        return records.stream().anyMatch(rec -> !rec.claimed() && rec.progress() >= rec.target());
    }

    public boolean claim(Player player) {
        if (claimInFlight.contains(player.getUniqueId())) return false;
        List<DailySlotRecord> records = getOrCreateAll(player.getUniqueId());
        boolean claimable = records.stream().anyMatch(rec -> !rec.claimed() && rec.progress() >= rec.target());
        if (!claimable) return false;
        claimAsync(player, ignored -> {});
        return true;
    }

    /**
     * Claims all completed slots for today.
     */
    public void claimAsync(Player player, Consumer<Boolean> callback) {
        UUID uuid = player.getUniqueId();
        if (!claimInFlight.add(uuid)) {
            runOnMain(() -> callback.accept(false));
            return;
        }

        String today = todayKey();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                List<DailySlotRecord> records = loadOrCreateFromDb(uuid, today);
                List<DailySlotRecord> updated = new ArrayList<>(records.size());
                int claimedNow = 0;
                for (DailySlotRecord rec : records) {
                    boolean claimed = rec.claimed();
                    if (!claimed && rec.progress() >= rec.target()) {
                        db.claimDailySlot(uuid, today, rec.slot());
                        claimed = true;
                        claimedNow++;
                    }
                    updated.add(new DailySlotRecord(rec.slot(), rec.objectiveType(), rec.target(), rec.progress(), claimed));
                }

                if (claimedNow <= 0) {
                    cache.put(uuid, new CacheEntry(today, records));
                    runOnMain(() -> callback.accept(false));
                    return;
                }

                cache.put(uuid, new CacheEntry(today, sortSlots(updated)));
                int streak = updateStreak(uuid, today);
                double streakMultiplier = Math.min(
                    streakMultiplierCap,
                    1.0D + Math.max(0, streak - 1) * streakBonusPerDay
                );

                int combatLevel = estimateCombatLevel(player);
                long perObjectiveReward = scaledDailyReward(combatLevel);
                long dailyReward = Math.max(1L, Math.round(perObjectiveReward * claimedNow * streakMultiplier));

                WeeklyWindow weekly = weeklyWindow(LocalDate.now());
                int claimedThisWeek = db.countClaimedSlotsInDateRange(
                    uuid,
                    weekly.startDate().toString(),
                    weekly.endDate().toString()
                );
                boolean weeklyJustClaimed = false;
                if (claimedThisWeek >= weeklyMetaClaimedTarget
                    && !db.isWeeklyDailyRewardClaimed(uuid, weekly.weekKey())) {
                    db.markWeeklyDailyRewardClaimed(uuid, weekly.weekKey());
                    weeklyJustClaimed = true;
                }
                long weeklyReward = weeklyJustClaimed ? weeklyMetaRewardWcoin : 0L;

                List<DailySlotRecord> finalUpdated = updated;
                boolean finalWeeklyJustClaimed = weeklyJustClaimed;
                int finalClaimedNow = claimedNow;
                int finalStreak = streak;
                double finalStreakMultiplier = streakMultiplier;
                long finalDailyReward = dailyReward;
                long finalWeeklyReward = weeklyReward;
                runOnMain(() -> {
                    try {
                        WalhallaAPI.get().getEconomy().awardWcoin(player, finalDailyReward, "daily_claim");
                        player.sendMessage("§a[Daily] Claimed §e" + finalClaimedNow + " objective(s)§a.");
                        player.sendMessage("§a[Daily] Reward: §e+" + finalDailyReward + " WCOIN §8(streak x"
                            + String.format(Locale.US, "%.2f", finalStreakMultiplier) + ", día " + finalStreak + ")");
                        if (finalWeeklyJustClaimed && finalWeeklyReward > 0) {
                            WalhallaAPI.get().getEconomy().awardWcoin(player, finalWeeklyReward, "weekly_daily_meta");
                            player.sendMessage("§6[Weekly] Meta objective complete! §e+" + finalWeeklyReward + " WCOIN");
                        }
                        for (DailySlotRecord rec : finalUpdated) {
                            if (rec.claimed()) {
                                fireDailyProgress(uuid, rec.objectiveType(), rec.progress(), rec.target(), true);
                            }
                        }
                    } finally {
                        callback.accept(true);
                    }
                });
            } catch (Exception ex) {
                plugin.getLogger().warning("[WalhallaEvents] daily claim failed for " + uuid + ": " + ex.getMessage());
                runOnMain(() -> callback.accept(false));
            } finally {
                claimInFlight.remove(uuid);
            }
        });
    }

    public void rerollAsync(Player player, int slot, Consumer<RerollResult> callback) {
        UUID uuid = player.getUniqueId();
        if (slot < 1 || slot > objectivesPerDay) {
            callback.accept(RerollResult.SLOT_INVALID);
            return;
        }
        if (!rerollInFlight.add(uuid)) {
            callback.accept(RerollResult.ERROR);
            return;
        }

        // Charge only after slot validation + in-flight guard are acquired; prevents dupe-charge spam.
        if (rerollCostWcoin > 0 && !WalhallaAPI.get().getEconomy().withdrawWcoin(player, rerollCostWcoin)) {
            rerollInFlight.remove(uuid);
            callback.accept(RerollResult.INSUFFICIENT_FUNDS);
            return;
        }

        String today = todayKey();
        // If the plugin is disabling, the scheduler will refuse the task and the player keeps losing wcoin.
        if (!plugin.isEnabled()) {
            refundReroll(player);
            rerollInFlight.remove(uuid);
            callback.accept(RerollResult.ERROR);
            return;
        }
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                if (db.hasUsedDailyReroll(uuid, today)) {
                    refundReroll(player);
                    runOnMain(() -> callback.accept(RerollResult.ALREADY_USED_TODAY));
                    return;
                }

                List<DailySlotRecord> records = loadOrCreateFromDb(uuid, today);
                DailySlotRecord target = records.stream()
                    .filter(rec -> rec.slot() == slot)
                    .findFirst()
                    .orElse(null);
                if (target == null) {
                    refundReroll(player);
                    runOnMain(() -> callback.accept(RerollResult.SLOT_NOT_FOUND));
                    return;
                }
                if (target.claimed()) {
                    refundReroll(player);
                    runOnMain(() -> callback.accept(RerollResult.SLOT_ALREADY_CLAIMED));
                    return;
                }

                DailyObjectiveType replacement = randomDifferentType(target.objectiveType());
                db.replaceDailySlot(uuid, today, slot, replacement.name(), replacement.defaultTarget);
                db.markDailyRerollUsed(uuid, today);
                List<DailySlotRecord> updated = loadOrCreateFromDb(uuid, today);
                cache.put(uuid, new CacheEntry(today, updated));
                runOnMain(() -> callback.accept(RerollResult.SUCCESS));
            } catch (Exception ex) {
                refundReroll(player);
                plugin.getLogger().warning("[WalhallaEvents] daily reroll failed for " + uuid + ": " + ex.getMessage());
                runOnMain(() -> callback.accept(RerollResult.ERROR));
            } finally {
                rerollInFlight.remove(uuid);
            }
        });
    }

    // ── Display ───────────────────────────────────────────────────────────────

    public void showObjective(Player player) {
        getOrCreateAllAsync(player.getUniqueId(), records -> {
            player.sendMessage("§6[Daily Objectives]");
            for (DailySlotRecord rec : records) {
                DailyObjectiveType type = parseType(rec.objectiveType());
                String status = rec.claimed() ? "§a[CLAIMED]"
                    : rec.progress() >= rec.target() ? "§e[COMPLETE — /daily claim]"
                    : "§7[" + rec.progress() + "/" + rec.target() + "]";
                player.sendMessage(" §8#" + rec.slot() + " §f" + type.describe(rec.target()) + " " + status);
            }
            DailyStreakRecord streak = db.getDailyStreak(player.getUniqueId());
            int currentStreak = Math.max(0, streak.streak());
            WeeklyWindow weekly = weeklyWindow(LocalDate.now());
            int claimedThisWeek = db.countClaimedSlotsInDateRange(
                player.getUniqueId(),
                weekly.startDate().toString(),
                weekly.endDate().toString()
            );
            player.sendMessage("§7Streak: §e" + currentStreak + " días");
            player.sendMessage("§7Weekly meta: §e" + claimedThisWeek + "§8/§e" + weeklyMetaClaimedTarget
                + " §7claimed slots this week.");
        });
    }

    // ── Util ──────────────────────────────────────────────────────────────────

    private String todayKey() {
        return LocalDate.now().toString(); // YYYY-MM-DD
    }

    private List<DailySlotRecord> getCached(UUID uuid, String dateKey) {
        CacheEntry entry = cache.get(uuid);
        if (entry == null) return List.of();
        if (!entry.dateKey().equals(dateKey)) return List.of();
        return entry.records();
    }

    private String loadKey(UUID uuid, String dateKey) {
        return uuid + "|" + dateKey;
    }

    private DailyRecord fallbackRecord() {
        return new DailyRecord(
            DailyObjectiveType.KILL_MOBS.name(),
            DailyObjectiveType.KILL_MOBS.defaultTarget,
            0,
            false
        );
    }

    private List<DailySlotRecord> fallbackRecords() {
        List<DailySlotRecord> records = new ArrayList<>();
        for (int slot = 1; slot <= objectivesPerDay; slot++) {
            DailyObjectiveType type = slot == 1 ? DailyObjectiveType.KILL_MOBS : DailyObjectiveType.GATHER;
            records.add(new DailySlotRecord(slot, type.name(), type.defaultTarget, 0, false));
        }
        return records;
    }

    private List<DailySlotRecord> loadOrCreateFromDb(UUID uuid, String dateKey) {
        List<DailySlotRecord> records = db.getDailySlots(uuid, dateKey);
        if (!records.isEmpty()) return sortSlots(records);

        List<DailyObjectiveType> assigned = new ArrayList<>();
        for (int slot = 1; slot <= objectivesPerDay; slot++) {
            DailyObjectiveType type = randomDistinctType(assigned);
            assigned.add(type);
            db.insertDailySlot(uuid, dateKey, slot, type.name(), type.defaultTarget);
        }
        records = db.getDailySlots(uuid, dateKey);
        if (!records.isEmpty()) return sortSlots(records);
        return fallbackRecords();
    }

    private DailyObjectiveType randomDistinctType(List<DailyObjectiveType> existing) {
        List<DailyObjectiveType> wired = new ArrayList<>();
        for (DailyObjectiveType type : DailyObjectiveType.values()) {
            if (!type.wired) continue;
            if (existing.contains(type)) continue;
            wired.add(type);
        }
        if (wired.isEmpty()) {
            return DailyObjectiveType.randomWired(rng);
        }
        return wired.get(rng.nextInt(wired.size()));
    }

    private DailyObjectiveType randomDifferentType(String currentTypeName) {
        DailyObjectiveType current = parseType(currentTypeName);
        List<DailyObjectiveType> options = new ArrayList<>();
        for (DailyObjectiveType type : DailyObjectiveType.values()) {
            if (!type.wired) continue;
            if (type == current) continue;
            options.add(type);
        }
        if (options.isEmpty()) return current;
        return options.get(rng.nextInt(options.size()));
    }

    private DailyObjectiveType parseType(String name) {
        try {
            return DailyObjectiveType.valueOf(name);
        } catch (IllegalArgumentException ex) {
            return DailyObjectiveType.KILL_MOBS;
        }
    }

    private int updateStreak(UUID uuid, String todayKey) {
        DailyStreakRecord streakRecord = db.getDailyStreak(uuid);
        String previous = streakRecord.lastClaimDate();
        int streak = Math.max(0, streakRecord.streak());
        LocalDate today = LocalDate.parse(todayKey);
        if (previous != null && !previous.isBlank()) {
            LocalDate last = LocalDate.parse(previous);
            if (last.equals(today)) {
                return Math.max(1, streak);
            }
            if (last.plusDays(1).equals(today)) {
                streak = streak + 1;
            } else {
                streak = 1;
            }
        } else {
            streak = 1;
        }
        db.upsertDailyStreak(uuid, todayKey, streak);
        return streak;
    }

    private long scaledDailyReward(int combatLevel) {
        int clamped = Math.max(1, Math.min(50, combatLevel));
        double ratio = (clamped - 1) / 49.0D;
        return Math.round(rewardWcoinMin + ((rewardWcoinMax - rewardWcoinMin) * ratio));
    }

    private int estimateCombatLevel(Player player) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) return 1;
        int max = 1;
        for (Branch branch : Branch.values()) {
            if (!branch.isCombat()) continue;
            if (!profile.hasBranch(branch)) continue;
            max = Math.max(max, WalhallaAPI.get().getXP().getBranchLevel(profile, branch));
        }
        return max;
    }

    private WeeklyWindow weeklyWindow(LocalDate today) {
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
        LocalDate weekEnd = weekStart.plusDays(6);
        int week = today.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        int year = today.get(java.time.temporal.IsoFields.WEEK_BASED_YEAR);
        String weekKey = year + "-W" + String.format(Locale.ROOT, "%02d", week);
        return new WeeklyWindow(weekKey, weekStart, weekEnd);
    }

    private void refundReroll(Player player) {
        if (rerollCostWcoin <= 0) return;
        runOnMain(() -> {
            if (!player.isOnline()) return;
            WalhallaAPI.get().getEconomy().depositWcoin(player, rerollCostWcoin);
        });
    }

    private void fireDailyProgress(UUID uuid, String objectiveType, int progress, int target, boolean claimed) {
        Runnable fire = () -> Bukkit.getPluginManager().callEvent(
            new WalhallaDailyProgressEvent(uuid, objectiveType, progress, target, claimed)
        );
        runOnMain(fire);
    }

    private List<DailySlotRecord> sortSlots(List<DailySlotRecord> records) {
        return records.stream().sorted(Comparator.comparingInt(DailySlotRecord::slot)).toList();
    }

    private void runOnMain(Runnable runnable) {
        if (Bukkit.isPrimaryThread()) {
            runnable.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, runnable);
        }
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private record WeeklyWindow(String weekKey, LocalDate startDate, LocalDate endDate) {}
}
