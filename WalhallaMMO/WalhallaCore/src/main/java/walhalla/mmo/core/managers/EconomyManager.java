package walhalla.mmo.core.managers;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.integration.IntegrationBus;
import walhalla.mmo.core.api.player.PlayerProfile;

public class EconomyManager {

    private final PlayerDataManager dataManager;
    private final JavaPlugin plugin;

    public EconomyManager(PlayerDataManager dataManager, JavaPlugin plugin) {
        this.dataManager = dataManager;
        this.plugin = plugin;
    }

    // ── WCOIN ─────────────────────────────────────────────────────────────────

    public long getWcoin(Player player) {
        PlayerProfile p = dataManager.get(player);
        return p == null ? 0 : p.getWcoin();
    }

    public boolean withdrawWcoin(Player player, long amount) {
        PlayerProfile p = dataManager.get(player);
        return p != null && p.withdrawWcoin(amount);
    }

    public void depositWcoin(Player player, long amount) {
        PlayerProfile p = dataManager.get(player);
        if (p != null) p.depositWcoin(amount);
    }

    /**
     * Gameplay reward deposit that also feeds quest progression.
     * Use this for combat/dungeon/boss/daily rewards (not admin economy edits).
     */
    public void awardWcoin(Player player, long amount, String source) {
        if (amount <= 0) return;
        PlayerProfile p = dataManager.get(player);
        if (p == null) return;

        p.depositWcoin(amount);
        fireEarnWcoinProgress(player, amount, source);
    }

    /** Backward-compatible alias used by cross-module economy callers. */
    public void addCoins(Player player, long amount) {
        depositWcoin(player, amount);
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

    private void fireEarnWcoinProgress(Player player, long amount, String source) {
        int progress = (int) Math.min(Integer.MAX_VALUE, amount);
        String target = (source == null || source.isBlank()) ? "any" : source;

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
}
