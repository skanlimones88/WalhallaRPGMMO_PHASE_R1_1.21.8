package walhalla.mmo.visuals.hud;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;
import walhalla.mmo.core.api.ManaProvider;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.managers.XPManager;
import walhalla.mmo.visuals.config.VisualsConfig;
import walhalla.mmo.visuals.identity.BranchStyle;
import walhalla.mmo.zones.api.Zone;
import walhalla.mmo.zones.managers.ZoneManager;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Per-player sidebar HUD refreshed every 20 ticks (1 s). Displays zone, HP/MP
 * bars, active branch + XP bar, and WCOIN on the right-hand edge of the screen.
 *
 * <p>Implementation: each player gets a private {@link Scoreboard} (not the
 * main one) with a single sidebar {@link Objective}. Lines are stable
 * {@link Team} entries so updates only rewrite the team prefix/suffix — no
 * flickering and no churn of the score-number ladder.</p>
 *
 * <p>Config key: {@code sidebar.*} in {@code visuals.yml}.</p>
 */
public final class SidebarHudTask extends BukkitRunnable implements Listener {

    private static final String OBJECTIVE_NAME = "whsidebar";
    private static final String HEADER_DEFAULT = "§6§l≡ §f§lWALHALLA §6§l≡";
    private static final String FOOTER_DEFAULT = "§7§owalhalla mmo";

    // Invisible per-line anchors — each char slot guarantees unique Team entries.
    private static final String[] LINE_ANCHORS = {
            "§0", "§1", "§2", "§3", "§4", "§5", "§6", "§7",
            "§8", "§9", "§a", "§b", "§c", "§d", "§e", "§f"
    };

    private static final int BAR_SEGMENTS = 10;

    private final JavaPlugin plugin;
    private final VisualsConfig config;

    // uuid -> per-player scoreboard
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    // uuid -> true if the player has disabled the sidebar
    private final Map<UUID, Boolean> hidden = new HashMap<>();

    /** Optional — only wired if WalhallaQuests is present on enable. */
    private QuestTrackerProvider questTracker;

    private BukkitTask task;

    public SidebarHudTask(JavaPlugin plugin, VisualsConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    /** Called from the plugin wire-up once WalhallaQuests has been detected. */
    public void setQuestTracker(QuestTrackerProvider provider) {
        this.questTracker = provider;
    }

    public void start() {
        if (task != null) return;
        if (config != null && !config.sidebarEnabled()) return;
        long period = config != null ? config.sidebarTickInterval() : 20L;
        if (period <= 0L) period = 20L;

        // Attach to any players already online (e.g. on /reload).
        for (Player p : Bukkit.getOnlinePlayers()) attach(p);

        task = runTaskTimer(plugin, period, period);
    }

    public void stop() {
        if (task != null) {
            try { task.cancel(); } catch (IllegalStateException ignored) {}
            task = null;
        }
        try { cancel(); } catch (IllegalStateException ignored) {}

        // Reset every player to the main scoreboard so we don't leak.
        ScoreboardManager sm = Bukkit.getScoreboardManager();
        if (sm != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.setScoreboard(sm.getMainScoreboard());
            }
        }
        boards.clear();
    }

    // Toggle — called from /walhallahud.
    public boolean toggle(Player player) {
        UUID uuid = player.getUniqueId();
        boolean currentlyHidden = hidden.getOrDefault(uuid, false);
        if (currentlyHidden) {
            hidden.remove(uuid);
            attach(player);
            return true; // now visible
        } else {
            hidden.put(uuid, true);
            detach(player);
            return false; // now hidden
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Listener
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (config != null && !config.sidebarEnabled()) return;
        if (hidden.getOrDefault(event.getPlayer().getUniqueId(), false)) return;
        // Defer one tick so Core has finished wiring the profile.
        plugin.getServer().getScheduler().runTaskLater(plugin,
                () -> attach(event.getPlayer()), 10L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        boards.remove(event.getPlayer().getUniqueId());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Per-player board lifecycle
    // ─────────────────────────────────────────────────────────────────────────

    private void attach(Player player) {
        if (!player.isOnline()) return;
        ScoreboardManager sm = Bukkit.getScoreboardManager();
        if (sm == null) return;

        Scoreboard board = sm.getNewScoreboard();
        boards.put(player.getUniqueId(), board);

        String title = config != null && config.sidebarTitle() != null
                ? config.sidebarTitle()
                : HEADER_DEFAULT;

        Objective objective = board.registerNewObjective(
                OBJECTIVE_NAME, "dummy",
                net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
                        .legacySection().deserialize(title));
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);

        player.setScoreboard(board);
    }

    private void detach(Player player) {
        ScoreboardManager sm = Bukkit.getScoreboardManager();
        if (sm == null) return;
        player.setScoreboard(sm.getMainScoreboard());
        boards.remove(player.getUniqueId());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Tick
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    public void run() {
        if (config != null && !config.sidebarEnabled()) return;
        WalhallaAPI api;
        try {
            api = WalhallaAPI.get();
        } catch (IllegalStateException notReady) {
            return;
        }

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (hidden.getOrDefault(player.getUniqueId(), false)) continue;
            Scoreboard board = boards.get(player.getUniqueId());
            if (board == null) {
                attach(player);
                board = boards.get(player.getUniqueId());
                if (board == null) continue;
            }
            Objective obj = board.getObjective(OBJECTIVE_NAME);
            if (obj == null) {
                detach(player);
                attach(player);
                board = boards.get(player.getUniqueId());
                if (board == null) continue;
                obj = board.getObjective(OBJECTIVE_NAME);
                if (obj == null) continue;
            }
            paint(player, board, obj, api);
        }
    }

    private void paint(Player player, Scoreboard board, Objective objective, WalhallaAPI api) {
        // Build the line list top-down; we'll emit them bottom-up on the
        // sidebar so the first line in the list is at the top of the screen.
        java.util.List<String> lines = new java.util.ArrayList<>(14);

        // Zone
        String zoneLine = buildZoneLine(player);
        if (zoneLine != null) lines.add(zoneLine);

        // HP
        int hp = (int) Math.ceil(Math.max(0.0, player.getHealth()));
        int maxHp = (int) Math.ceil(Math.max(1.0, player.getMaxHealth()));
        double hpPct = (double) hp / (double) maxHp;
        lines.add("§c❤ §f" + hp + "§7/§f" + maxHp + " " + renderBar(hpPct, "§c"));

        // MP
        ManaProvider manaProvider = api.getManaProvider();
        if (manaProvider != null) {
            int mp = safeMana(manaProvider, player.getUniqueId());
            int maxMp = safeMaxMana(manaProvider, player.getUniqueId());
            if (maxMp > 0) {
                double mpPct = Math.max(0.0, Math.min(1.0, (double) mp / (double) maxMp));
                lines.add("§b✦ §f" + Math.max(0, mp) + "§7/§f" + maxMp + " " + renderBar(mpPct, "§b"));
            }
        }

        lines.add("§7");

        // Branch + XP
        PlayerProfile profile = api.getPlayerData() != null ? api.getPlayerData().get(player) : null;
        XPManager xpManager = api.getXP();
        if (profile != null && xpManager != null) {
            Branch branch = pickDisplayBranch(profile, xpManager);
            if (branch != null) {
                int level = xpManager.getBranchLevel(profile, branch);
                double pct = progressPctToNext(profile, branch, level, xpManager);
                int pctInt = (int) Math.floor(pct * 100.0 + 0.0001);
                if (pctInt > 100) pctInt = 100;

                String branchColor = BranchStyle.legacyColor(branch);
                String branchName = BranchStyle.displayName(branch);
                lines.add(branchColor + "⚔ §f" + branchName + " §8Lv§f" + level);
                lines.add("§6XP §f" + renderBar(pct, "§e") + " §f" + pctInt + "%");

                lines.add("§7");
            }
        }

        // WCOIN (always — even on fresh profile it reads 0)
        long wcoin = profile != null ? profile.getWcoin() : 0L;
        lines.add("§6✺ §f" + formatNumber(wcoin) + " §6WCOIN");

        // Quest tracker block — appended only when enabled and there is at
        // least one incomplete objective cached for this player.
        if (questTracker != null
                && (config == null || config.sidebarQuestTrackerEnabled())) {
            java.util.List<String> questLines = questTracker.linesFor(player.getUniqueId());
            if (!questLines.isEmpty()) {
                lines.add("§7");
                lines.add("§e§lQUESTS");
                lines.addAll(questLines);
            }
        }

        lines.add("§r");

        // Footer
        String footer = config != null && config.sidebarFooter() != null
                ? config.sidebarFooter()
                : FOOTER_DEFAULT;
        if (!footer.isEmpty()) lines.add(footer);

        // Cap to anchor-pool size so we never exceed 16 lines.
        if (lines.size() > LINE_ANCHORS.length) {
            lines = lines.subList(0, LINE_ANCHORS.length);
        }

        paintLines(board, objective, lines);
    }

    /**
     * Paint the list as a sidebar:
     * - Line at index 0 is at the TOP (highest score)
     * - Line at the last index is at the BOTTOM (lowest score)
     */
    private void paintLines(Scoreboard board, Objective objective, java.util.List<String> lines) {
        // Assign each line a stable anchor string and update its team prefix.
        // This avoids the flicker caused by resetScore() + new score on each tick.
        int size = lines.size();
        for (int i = 0; i < size; i++) {
            String anchor = LINE_ANCHORS[i];
            String line = lines.get(i);
            String teamName = OBJECTIVE_NAME + "_" + i;

            Team team = board.getTeam(teamName);
            if (team == null) {
                team = board.registerNewTeam(teamName);
                team.addEntry(anchor);
            }
            splitPrefixSuffix(team, line);
            objective.getScore(anchor).setScore(size - i);
        }
        // Remove any stale anchors from previous frames with more lines.
        for (int i = size; i < LINE_ANCHORS.length; i++) {
            String anchor = LINE_ANCHORS[i];
            if (objective.getScore(anchor).isScoreSet()) {
                board.resetScores(anchor);
            }
            Team old = board.getTeam(OBJECTIVE_NAME + "_" + i);
            if (old != null) {
                try { old.unregister(); } catch (IllegalStateException ignored) {}
            }
        }
    }

    /**
     * Split a potentially-long legacy line into prefix + suffix. Paper allows
     * up to 64 chars per team prefix/suffix on modern versions, so for our
     * sidebar-length lines we keep everything in the prefix and leave suffix
     * empty unless the line overflows.
     */
    private static void splitPrefixSuffix(Team team, String line) {
        if (line == null) line = "";
        if (line.length() <= 64) {
            team.setPrefix(line);
            team.setSuffix("");
            return;
        }
        String prefix = line.substring(0, 64);
        String suffix = line.substring(64);
        if (suffix.length() > 64) suffix = suffix.substring(0, 64);
        team.setPrefix(prefix);
        team.setSuffix(suffix);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Rendering helpers
    // ─────────────────────────────────────────────────────────────────────────

    private String buildZoneLine(Player player) {
        var zonesPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaZones");
        if (!(zonesPlugin instanceof walhalla.mmo.zones.WalhallaZonesPlugin wzp)) return null;
        ZoneManager zm = wzp.getZoneManager();
        if (zm == null) return null;
        Zone zone = zm.getZone(player.getLocation());
        if (zone == null) return "§8⌖ §7Wilderness";
        String name = zone.getName() != null ? zone.getName() : "Unknown";
        return "§8⌖ §f" + name;
    }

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

    private double progressPctToNext(PlayerProfile profile, Branch branch, int level, XPManager xpManager) {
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

    private long cumulativeXpAt(int targetLevel, XPManager xpManager) {
        if (targetLevel <= 0) return 0L;
        long total = 0L;
        int cap = Math.min(targetLevel, XPManager.MAX_BRANCH_LEVEL);
        for (int i = 0; i < cap; i++) total += xpManager.getXPToNextLevel(i);
        return total;
    }

    private String renderBar(double pct, String fillColor) {
        int filled = (int) Math.round(pct * BAR_SEGMENTS);
        if (filled < 0) filled = 0;
        if (filled > BAR_SEGMENTS) filled = BAR_SEGMENTS;
        StringBuilder sb = new StringBuilder();
        sb.append(fillColor);
        for (int i = 0; i < filled; i++) sb.append('▰');
        sb.append("§8");
        for (int i = filled; i < BAR_SEGMENTS; i++) sb.append('▱');
        return sb.toString();
    }

    private static String formatNumber(long n) {
        return String.format("%,d", n);
    }

    private static int safeMana(ManaProvider mp, UUID u) {
        try { return mp.getMana(u); } catch (Throwable t) { return 0; }
    }

    private static int safeMaxMana(ManaProvider mp, UUID u) {
        try { return mp.getMaxMana(u); } catch (Throwable t) { return 0; }
    }
}
