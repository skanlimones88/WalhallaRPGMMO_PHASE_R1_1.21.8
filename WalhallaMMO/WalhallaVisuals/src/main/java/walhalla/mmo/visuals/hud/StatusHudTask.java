package walhalla.mmo.visuals.hud;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import walhalla.mmo.core.api.ManaProvider;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.managers.XPManager;
import walhalla.mmo.visuals.config.VisualsConfig;

import java.util.Set;
import java.util.UUID;

/**
 * Persistent action-bar HUD refreshed every 10 ticks (0.5s) for all online players.
 *
 * <p>Format:
 * {@code §c❤ HP §f<hp>§7/§f<maxhp>  §9✦ MP §f<mp>§7/§f<maxmp>  §6⚡ Lv §f<lvl> §7[§e<xpbar>§7] §f<xpPct>%}
 *
 * <p>Posts to {@link ActionBarCoordinator} at {@link ActionBarCoordinator.Priority#IDLE},
 * so combat / spell / zone / XP / level-up action bars naturally override the HUD without
 * any custom suppression.</p>
 */
public final class StatusHudTask extends BukkitRunnable {

    private static final long DEFAULT_PERIOD_TICKS = VisualsConfig.DEFAULT_STATUS_HUD_TICK_INTERVAL;
    private static final int BAR_SEGMENTS = 10;
    private static final char DEFAULT_BAR_FILLED = VisualsConfig.DEFAULT_STATUS_HUD_BAR_FILLED;
    private static final char DEFAULT_BAR_EMPTY  = VisualsConfig.DEFAULT_STATUS_HUD_BAR_EMPTY;

    private final JavaPlugin plugin;
    private final ActionBarCoordinator coordinator;
    private final VisualsConfig config;
    private final LegacyComponentSerializer legacy = LegacyComponentSerializer.legacySection();

    private BukkitTask task;

    public StatusHudTask(JavaPlugin plugin, ActionBarCoordinator coordinator, VisualsConfig config) {
        this.plugin = plugin;
        this.coordinator = coordinator;
        this.config = config;
    }

    /** Start the repeating task on the main thread. Safe to call once. */
    public void start() {
        if (task != null) return;
        if (config != null && !config.statusHudEnabled()) return;
        long period = config != null ? config.statusHudTickInterval() : DEFAULT_PERIOD_TICKS;
        if (period <= 0L) period = DEFAULT_PERIOD_TICKS;
        task = runTaskTimer(plugin, period, period);
    }

    /** Cancel the repeating task. Safe to call multiple times. */
    public void stop() {
        if (task != null) {
            try { task.cancel(); } catch (IllegalStateException ignored) {}
            task = null;
        }
        try { cancel(); } catch (IllegalStateException ignored) {}
    }

    @Override
    public void run() {
        if (config != null && !config.statusHudEnabled()) return;
        WalhallaAPI api;
        try {
            api = WalhallaAPI.get();
        } catch (IllegalStateException notReady) {
            return; // Core still initialising — skip this tick.
        }

        ManaProvider manaProvider = api.getManaProvider();
        XPManager xpManager = api.getXP();

        long period = config != null ? config.statusHudTickInterval() : DEFAULT_PERIOD_TICKS;
        if (period <= 0L) period = DEFAULT_PERIOD_TICKS;
        int ttlTicks = (int) (period + 5L);

        for (Player player : Bukkit.getOnlinePlayers()) {
            String line = buildHudLine(player, api, xpManager, manaProvider);
            if (line == null) continue;

            Component message = legacy.deserialize(line);
            coordinator.post(player, ActionBarCoordinator.Priority.IDLE, message, ttlTicks);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Rendering
    // ─────────────────────────────────────────────────────────────────────────

    private String buildHudLine(Player player,
                                WalhallaAPI api,
                                XPManager xpManager,
                                ManaProvider manaProvider) {
        if (player == null || !player.isOnline()) return null;

        int hp = (int) Math.ceil(Math.max(0.0, player.getHealth()));
        int maxHp = (int) Math.ceil(Math.max(1.0, player.getMaxHealth()));

        StringBuilder sb = new StringBuilder();
        sb.append("§c❤ HP §f").append(hp)
          .append("§7/§f").append(maxHp);

        if (manaProvider != null) {
            UUID uuid = player.getUniqueId();
            int mp;
            int maxMp;
            try {
                mp = manaProvider.getMana(uuid);
                maxMp = manaProvider.getMaxMana(uuid);
            } catch (Throwable t) {
                mp = -1;
                maxMp = -1;
            }
            if (maxMp > 0) {
                sb.append("  §9✦ MP §f").append(Math.max(0, mp))
                  .append("§7/§f").append(maxMp);
            }
        }

        PlayerProfile profile = api.getPlayerData() != null
                ? api.getPlayerData().get(player)
                : null;

        if (profile != null && xpManager != null) {
            Branch branch = pickDisplayBranch(profile, xpManager);
            if (branch != null) {
                int level = xpManager.getBranchLevel(profile, branch);
                double pct = progressPctToNext(profile, branch, level, xpManager);
                String bar = renderBar(pct);
                int pctInt = (int) Math.floor(pct * 100.0 + 0.0001);
                if (pctInt > 100) pctInt = 100;

                sb.append("  §6⚡ Lv §f").append(level)
                  .append(" §7[").append(bar).append("§7] §f")
                  .append(pctInt).append('%');
            }
        }

        return sb.toString();
    }

    /** Pick the highest-level branch owned by the player; tie-break by enum order. */
    private Branch pickDisplayBranch(PlayerProfile profile, XPManager xpManager) {
        Set<Branch> owned = profile.getBranches();
        if (owned.isEmpty()) return null;

        Branch best = null;
        int bestLevel = -1;
        long bestXp = -1L;
        for (Branch b : Branch.values()) {
            if (!owned.contains(b)) continue;
            int lvl = xpManager.getBranchLevel(profile, b);
            long xp = profile.getBranchXP(b);
            if (lvl > bestLevel || (lvl == bestLevel && xp > bestXp)) {
                best = b;
                bestLevel = lvl;
                bestXp = xp;
            }
        }
        return best;
    }

    /**
     * Fraction [0.0, 1.0] of the way from the start of {@code level} to {@code level+1}.
     * Returns 1.0 when already at max level.
     */
    private double progressPctToNext(PlayerProfile profile,
                                     Branch branch,
                                     int level,
                                     XPManager xpManager) {
        if (level >= XPManager.MAX_BRANCH_LEVEL) return 1.0;
        long floorXp = cumulativeXpAt(level, xpManager);
        long spanToNext = xpManager.getXPToNextLevel(level);
        if (spanToNext <= 0L) return 1.0;
        long currentXp = profile.getBranchXP(branch);
        double pct = (double) (currentXp - floorXp) / (double) spanToNext;
        if (pct < 0.0) return 0.0;
        if (pct > 1.0) return 1.0;
        return pct;
    }

    /** Mirror of {@code XPManager.totalXPForBranchLevel} using the public curve. */
    private long cumulativeXpAt(int targetLevel, XPManager xpManager) {
        if (targetLevel <= 0) return 0L;
        long total = 0L;
        int cap = Math.min(targetLevel, XPManager.MAX_BRANCH_LEVEL);
        for (int i = 0; i < cap; i++) {
            total += xpManager.getXPToNextLevel(i);
        }
        return total;
    }

    /** 10-char filled/empty bar coloured by completion. */
    private String renderBar(double pct) {
        int filled = (int) Math.round(pct * BAR_SEGMENTS);
        if (filled < 0) filled = 0;
        if (filled > BAR_SEGMENTS) filled = BAR_SEGMENTS;

        char fillChar = config != null ? config.statusHudBarFilled() : DEFAULT_BAR_FILLED;
        char emptyChar = config != null ? config.statusHudBarEmpty()  : DEFAULT_BAR_EMPTY;

        String color = colorFor(pct);
        StringBuilder sb = new StringBuilder();
        sb.append(color);
        for (int i = 0; i < filled; i++) sb.append(fillChar);
        sb.append("§8");
        for (int i = filled; i < BAR_SEGMENTS; i++) sb.append(emptyChar);
        return sb.toString();
    }

    private String colorFor(double pct) {
        if (pct >= 0.85) return "§a"; // green — almost there
        if (pct >= 0.50) return "§e"; // yellow — mid
        if (pct >= 0.20) return "§6"; // gold — early
        return "§c";                    // red — just started
    }
}
