package walhalla.mmo.core.managers;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.integration.IntegrationBus;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.persistence.DatabaseManager;

import java.sql.SQLException;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public class EconomyManager {

    private final PlayerDataManager dataManager;
    private final JavaPlugin plugin;
    private final DatabaseManager db;
    private final Map<UUID, Long> lastAwardByPlayer = new ConcurrentHashMap<>();
    private final long awardCooldownMs;

    public EconomyManager(PlayerDataManager dataManager, JavaPlugin plugin, DatabaseManager db) {
        this.dataManager = dataManager;
        this.plugin = plugin;
        this.db = db;
        this.awardCooldownMs = Math.max(0L, plugin.getConfig().getLong("economy.award.min-interval-ms", 50L));
    }

    // ── WCOIN ─────────────────────────────────────────────────────────────────

    public long getWcoin(Player player) {
        PlayerProfile p = dataManager.get(player);
        return p == null ? 0 : p.getWcoin();
    }

    public boolean withdrawWcoin(Player player, long amount) {
        if (amount <= 0) return false;
        PlayerProfile p = dataManager.get(player);
        if (p == null) return false;
        boolean ok = p.withdrawWcoin(amount);
        if (ok) {
            logWcoinTransactionAsync(player, -amount, "withdraw");
        }
        return ok;
    }

    public void depositWcoin(Player player, long amount) {
        if (amount <= 0) return;
        PlayerProfile p = dataManager.get(player);
        if (p != null) {
            p.depositWcoin(amount);
            logWcoinTransactionAsync(player, amount, "deposit");
        }
    }

    /**
     * Gameplay reward deposit that also feeds quest progression.
     * Use this for combat/dungeon/boss/daily rewards (not admin economy edits).
     */
    public void awardWcoin(Player player, long amount, String source) {
        if (amount <= 0) return;
        PlayerProfile p = dataManager.get(player);
        if (p == null) return;

        if (!allowAward(player.getUniqueId())) {
            plugin.getLogger().warning("[WalhallaCore] Blocked WCOIN award by rate-limit for "
                + player.getName() + " (" + amount + ", source=" + source + ")");
            return;
        }

        p.depositWcoin(amount);
        logWcoinTransactionAsync(player, amount, "award:" + sourceOrDefault(source));
        fireEarnWcoinProgress(player, amount, source);
    }

    /** Backward-compatible alias used by cross-module economy callers. */
    public void addCoins(Player player, long amount) {
        if (amount <= 0) return;
        PlayerProfile p = dataManager.get(player);
        if (p == null) return;
        p.depositWcoin(amount);
        logWcoinTransactionAsync(player, amount, "addCoins");
    }

    public boolean hasWcoin(Player player, long amount) {
        return getWcoin(player) >= amount;
    }

    // ── WCRAFT ────────────────────────────────────────────────────────────────

    public long getWcraft(Player player) {
        PlayerProfile p = dataManager.get(player);
        return p == null ? 0 : p.getWcraft();
    }

    public boolean withdrawWcraft(Player player, long amount) {
        PlayerProfile p = dataManager.get(player);
        return p != null && p.withdrawWcraft(amount);
    }

    public void depositWcraft(Player player, long amount) {
        PlayerProfile p = dataManager.get(player);
        if (p != null) p.depositWcraft(amount);
    }

    public boolean hasWcraft(Player player, long amount) {
        return getWcraft(player) >= amount;
    }

    private boolean allowAward(UUID uuid) {
        if (awardCooldownMs <= 0L) return true;
        long now = System.currentTimeMillis();
        AtomicBoolean allowed = new AtomicBoolean(false);
        lastAwardByPlayer.compute(uuid, (key, previous) -> {
            if (previous == null || now - previous >= awardCooldownMs) {
                allowed.set(true);
                return now;
            }
            return previous;
        });
        return allowed.get();
    }

    private void fireEarnWcoinProgress(Player player, long amount, String source) {
        int progress = (int) Math.min(Integer.MAX_VALUE, amount);
        String target = sourceOrDefault(source);

        Runnable fire = () -> {
            if (!player.isOnline()) return;
            IntegrationBus.fireQuestProgress(
                player.getUniqueId(),
                "EARN_WCOIN",
                target,
                progress
            );
        };

        if (Bukkit.isPrimaryThread()) {
            fire.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, fire);
        }
    }

    public void getRecentWcoinLedgerAsync(UUID playerUuid, int limit, Consumer<List<DatabaseManager.WcoinLedgerEntry>> callback) {
        if (callback == null) return;

        if (db == null) {
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(Collections.emptyList()));
            return;
        }

        int boundedLimit = Math.max(1, Math.min(limit, 100));
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            List<DatabaseManager.WcoinLedgerEntry> entries = Collections.emptyList();
            try {
                entries = db.getRecentWcoinLedger(playerUuid, boundedLimit);
            } catch (SQLException e) {
                plugin.getLogger().warning("[WalhallaCore] Failed to read WCOIN ledger for " + playerUuid + ": " + e.getMessage());
            }
            List<DatabaseManager.WcoinLedgerEntry> finalEntries = entries;
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(finalEntries));
        });
    }

    private void logWcoinTransactionAsync(Player player, long amount, String reason) {
        if (db == null || player == null || amount == 0L) return;

        UUID uuid = player.getUniqueId();
        String playerName = player.getName();
        String normalizedReason = (reason == null || reason.isBlank()) ? "unspecified" : reason;
        long timestamp = System.currentTimeMillis();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                db.appendWcoinLedger(uuid, playerName, amount, normalizedReason, timestamp);
            } catch (SQLException e) {
                plugin.getLogger().warning("[WalhallaCore] Failed to append WCOIN ledger entry for " + uuid + ": " + e.getMessage());
            }
        });
    }

    private String sourceOrDefault(String source) {
        return (source == null || source.isBlank()) ? "any" : source;
    }
}
