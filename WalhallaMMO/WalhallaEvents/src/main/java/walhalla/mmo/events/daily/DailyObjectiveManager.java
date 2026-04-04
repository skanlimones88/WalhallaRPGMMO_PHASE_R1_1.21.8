package walhalla.mmo.events.daily;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.events.WalhallaDailyProgressEvent;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.events.db.EventsDatabase;
import walhalla.mmo.events.db.EventsDatabase.DailyRecord;

import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Assigns one random daily objective per player per calendar day.
 * Progress resets at midnight (date-key based).
 * Claim reward: WCOIN x2 of base amount + completion message.
 */
public class DailyObjectiveManager {

    private static final long REWARD_WCOIN = 500;

    private final EventsDatabase db;
    private final Plugin plugin;
    private final Random rng = new Random();
    private final Map<UUID, CacheEntry> cache = new ConcurrentHashMap<>();
    private final Set<String> loadInFlight = ConcurrentHashMap.newKeySet();
    private final Set<UUID> claimInFlight = ConcurrentHashMap.newKeySet();

    public DailyObjectiveManager(EventsDatabase db, Plugin plugin) {
        this.db = db;
        this.plugin = plugin;
    }

    private record CacheEntry(String dateKey, DailyRecord record) {}

    // ── API ───────────────────────────────────────────────────────────────────

    /**
     * Get today's objective from memory cache.
     *
     * <p>If missing, an async load/create is enqueued and a safe fallback record
     * is returned immediately so callers never block the main thread.
     */
    public DailyRecord getOrCreate(UUID uuid) {
        String today = todayKey();
        DailyRecord cached = getCached(uuid, today);
        if (cached != null) return cached;

        preload(uuid);
        return fallbackRecord();
    }

    /** Asynchronously get-or-create today's objective and return it on main thread. */
    public void getOrCreateAsync(UUID uuid, Consumer<DailyRecord> callback) {
        String today = todayKey();
        DailyRecord cached = getCached(uuid, today);
        if (cached != null) {
            if (Bukkit.isPrimaryThread()) callback.accept(cached);
            else Bukkit.getScheduler().runTask(plugin, () -> callback.accept(cached));
            return;
        }

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            DailyRecord record = loadOrCreateFromDb(uuid, today);
            cache.put(uuid, new CacheEntry(today, record));
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(record));
        });
    }

    /** Preloads today's objective asynchronously (safe to call frequently). */
    public void preload(UUID uuid) {
        String today = todayKey();
        if (getCached(uuid, today) != null) return;

        String key = loadKey(uuid, today);
        if (!loadInFlight.add(key)) return;

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                DailyRecord record = loadOrCreateFromDb(uuid, today);
                cache.put(uuid, new CacheEntry(today, record));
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
            DailyRecord rec = loadOrCreateFromDb(uuid, today);
            cache.put(uuid, new CacheEntry(today, rec));

            if (rec.claimed() || !rec.objectiveType().equals(type.name())) return;
            int newProgress = Math.min(rec.progress() + amount, rec.target());
            if (newProgress == rec.progress()) return;

            db.updateDailyProgress(uuid, today, newProgress);
            DailyRecord updated = new DailyRecord(rec.objectiveType(), rec.target(), newProgress, false);
            cache.put(uuid, new CacheEntry(today, updated));
            fireDailyProgress(uuid, type.name(), newProgress, rec.target(), false);
        });
    }

    /** Returns true if today's objective is complete but not yet claimed. */
    public boolean canClaim(UUID uuid) {
        String today = todayKey();
        DailyRecord rec = getCached(uuid, today);
        if (rec == null) {
            preload(uuid);
            return false;
        }
        return !rec.claimed() && rec.progress() >= rec.target();
    }

    /**
     * Claims the daily reward. Returns false if already claimed or not complete.
     */
    public boolean claim(Player player) {
        if (claimInFlight.contains(player.getUniqueId())) return false;
        DailyRecord cached = getOrCreate(player.getUniqueId());
        if (cached.claimed() || cached.progress() < cached.target()) return false;
        claimAsync(player, ignored -> {});
        return true;
    }

    /**
     * Claims the daily reward asynchronously and resolves on the main thread.
     */
    public void claimAsync(Player player, Consumer<Boolean> callback) {
        UUID uuid = player.getUniqueId();
        if (!claimInFlight.add(uuid)) {
            if (Bukkit.isPrimaryThread()) callback.accept(false);
            else Bukkit.getScheduler().runTask(plugin, () -> callback.accept(false));
            return;
        }

        String today = todayKey();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                DailyRecord rec = loadOrCreateFromDb(uuid, today);
                boolean success = !rec.claimed() && rec.progress() >= rec.target();
                DailyRecord resolved = rec;
                if (success) {
                    db.claimDaily(uuid, today);
                    resolved = new DailyRecord(rec.objectiveType(), rec.target(), rec.progress(), true);
                    cache.put(uuid, new CacheEntry(today, resolved));
                } else {
                    cache.put(uuid, new CacheEntry(today, rec));
                }

                DailyRecord finalRecord = resolved;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    try {
                        if (success) {
                            WalhallaAPI.get().getEconomy().awardWcoin(player, REWARD_WCOIN, "daily_claim");
                            player.sendMessage("§a[Daily] Objective complete! §e+" + REWARD_WCOIN + " WCOIN §a(x2 bonus)!");
                            fireDailyProgress(uuid, finalRecord.objectiveType(), finalRecord.progress(), finalRecord.target(), true);
                        }
                    } finally {
                        claimInFlight.remove(uuid);
                        callback.accept(success);
                    }
                });
            } catch (Exception ex) {
                plugin.getLogger().warning("[WalhallaEvents] daily claim failed for " + uuid + ": " + ex.getMessage());
                Bukkit.getScheduler().runTask(plugin, () -> {
                    claimInFlight.remove(uuid);
                    callback.accept(false);
                });
            }
        });
    }

    // ── Display ───────────────────────────────────────────────────────────────

    public void showObjective(Player player) {
        getOrCreateAsync(player.getUniqueId(), rec -> {
            DailyObjectiveType type;
            try {
                type = DailyObjectiveType.valueOf(rec.objectiveType());
            } catch (IllegalArgumentException ex) {
                type = DailyObjectiveType.KILL_MOBS;
            }
            String status = rec.claimed() ? "§a[CLAIMED]"
                : rec.progress() >= rec.target() ? "§e[COMPLETE — /daily claim]"
                : "§7[" + rec.progress() + "/" + rec.target() + "]";
            player.sendMessage("§6[Daily Objective] " + type.describe(rec.target()) + " " + status);
        });
    }

    // ── Util ──────────────────────────────────────────────────────────────────

    private String todayKey() {
        return LocalDate.now().toString(); // YYYY-MM-DD
    }

    private DailyRecord getCached(UUID uuid, String dateKey) {
        CacheEntry entry = cache.get(uuid);
        if (entry == null) return null;
        if (!entry.dateKey().equals(dateKey)) return null;
        return entry.record();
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

    private DailyRecord loadOrCreateFromDb(UUID uuid, String dateKey) {
        DailyRecord rec = db.getDailyRecord(uuid, dateKey);
        if (rec != null) return rec;

        DailyObjectiveType type = DailyObjectiveType.randomWired(rng);
        db.insertDailyRecord(uuid, dateKey, type.name(), type.defaultTarget);
        rec = db.getDailyRecord(uuid, dateKey);
        if (rec != null) return rec;

        return new DailyRecord(type.name(), type.defaultTarget, 0, false);
    }

    private void fireDailyProgress(UUID uuid, String objectiveType, int progress, int target, boolean claimed) {
        Runnable fire = () -> Bukkit.getPluginManager().callEvent(
            new WalhallaDailyProgressEvent(uuid, objectiveType, progress, target, claimed)
        );
        if (Bukkit.isPrimaryThread()) {
            fire.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, fire);
        }
    }
}
