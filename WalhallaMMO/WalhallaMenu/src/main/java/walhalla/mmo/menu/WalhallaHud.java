package walhalla.mmo.menu;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;

import net.kyori.adventure.text.Component;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scoreboard.*;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Persistent sidebar scoreboard showing WCOIN, Gloria, Zone, and Daily progress.
 * Updates every 20 ticks (1 second). Soft-depends on WalhallaEvents and WalhallaZones.
 */
public class WalhallaHud {

    // Unique invisible entries per line — color code strings used as line identifiers
    private static final String[] ENTRIES = {
        "§0","§1","§2","§3","§4","§5","§6","§7","§8","§9","§a","§b"
    };

    private static final String OBJ_NAME = "walhalla_hud";
    private static final long EVENTS_REFRESH_INTERVAL_MS = 5_000L;

    private final Plugin plugin;
    private final ConcurrentHashMap<UUID, Scoreboard> boards = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, EventSnapshot> eventSnapshots = new ConcurrentHashMap<>();

    public WalhallaHud(Plugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        new BukkitRunnable() {
            @Override public void run() {
                for (Player p : plugin.getServer().getOnlinePlayers()) {
                    update(p);
                }
            }
        }.runTaskTimer(plugin, 40L, 20L);
    }

    /** Call on player quit to restore main scoreboard. */
    public void remove(Player player) {
        boards.remove(player.getUniqueId());
        eventSnapshots.remove(player.getUniqueId());
        player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
    }

    private void update(Player player) {
        long wcoin = WalhallaAPI.get().getEconomy().getWcoin(player);

        // ── Branches ─────────────────────────────────────────────────────────
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player.getUniqueId());
        String branchLine = buildBranchLine(profile);

        // ── Gloria + Daily (cached snapshot, async refresh every few seconds) ─
        EventSnapshot snapshot = eventSnapshots.computeIfAbsent(player.getUniqueId(), _k -> new EventSnapshot());
        scheduleEventSnapshotRefresh(player.getUniqueId(), snapshot);
        String gloriaLine = snapshot.gloriaLine;
        String dailyLine = snapshot.dailyLine;

        // ── Zone ─────────────────────────────────────────────────────────────
        String zoneLine = "§7Zona §fSafe";
        var zPlugin = player.getServer().getPluginManager().getPlugin("WalhallaZones");
        if (zPlugin instanceof walhalla.mmo.zones.WalhallaZonesPlugin zp) {
            String name = zp.getZoneManager().getPlayerZone(player).getName();
            zoneLine = "§7Zona §a" + name;
        }

        // ── Build lines (index 0 = top; higher score = higher on sidebar) ─────
        String[] lines = {
            "§f" + player.getName(),    // 10 — top
            branchLine,                  // 9
            "§8─────────────",          // 8
            "§6WCOIN §f" + wcoin,       // 7
            gloriaLine,                  // 6
            zoneLine,                    // 5
            "§8─────────────",          // 4
            "§eDiario:",                // 3
            dailyLine,                   // 2
            "§8─────────────",          // 1
            "§8walhalla.net",           // 0
        };

        // ── Get or create board ───────────────────────────────────────────────
        Scoreboard board = boards.computeIfAbsent(player.getUniqueId(), k -> {
            Scoreboard b = Bukkit.getScoreboardManager().getNewScoreboard();
            Objective o = b.registerNewObjective(
                OBJ_NAME, Criteria.DUMMY,
                Component.text("§6§lWalhalla MMO"));
            o.setDisplaySlot(DisplaySlot.SIDEBAR);
            player.setScoreboard(b);
            return b;
        });

        Objective obj = board.getObjective(OBJ_NAME);
        if (obj == null) {
            boards.remove(player.getUniqueId());
            return;
        }

        // ── Update team prefixes ──────────────────────────────────────────────
        for (int i = 0; i < lines.length; i++) {
            int score = lines.length - i;
            String entry = ENTRIES[i];

            Team team = board.getTeam("wh_" + i);
            if (team == null) {
                team = board.registerNewTeam("wh_" + i);
                team.addEntry(entry);
                obj.getScore(entry).setScore(score);
            }
            team.setPrefix(lines[i]);
        }
    }

    private static String buildBranchLine(PlayerProfile profile) {
        if (profile == null) return "§8Sin rama";
        StringBuilder sb = new StringBuilder();
        for (Branch b : Branch.values()) {
            if (!profile.hasBranch(b)) continue;
            if (sb.length() > 0) sb.append("§8·");
            String abbr = b.name().length() > 4 ? b.name().substring(0, 4) : b.name();
            sb.append("§e").append(abbr);
        }
        return sb.length() == 0 ? "§8Sin rama" : sb.toString();
    }

    private void scheduleEventSnapshotRefresh(UUID uuid, EventSnapshot snapshot) {
        long now = System.currentTimeMillis();
        if ((now - snapshot.lastRefreshAt) < EVENTS_REFRESH_INTERVAL_MS) return;
        if (!snapshot.refreshInFlight.compareAndSet(false, true)) return;

        var evPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaEvents");
        if (!(evPlugin instanceof walhalla.mmo.events.WalhallaEventsPlugin events)) {
            snapshot.gloriaLine = "§7Gloria §e0";
            snapshot.dailyLine = "§8Sin objetivo";
            snapshot.lastRefreshAt = now;
            snapshot.refreshInFlight.set(false);
            return;
        }

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            String gloriaLine = "§7Gloria §e0";
            String dailyLine = "§8Sin objetivo";

            long gloria = events.getGloriaManager().getGloria(uuid);
            walhalla.mmo.events.gloria.GloriaRank rank =
                walhalla.mmo.events.gloria.GloriaRank.fromGloria(gloria);
            String rankColor = rank.color != null ? rank.color : "§7";
            gloriaLine = "§7Gloria " + rankColor + gloria + " §8(" + rank.name() + ")";

            var rec = events.getDailyManager().getOrCreate(uuid);
            if (rec != null) {
                if (rec.claimed()) {
                    dailyLine = "§aDaily §a✔ completado";
                } else {
                    String typeName = rec.objectiveType().toLowerCase().replace("_", " ");
                    dailyLine = "§e" + typeName + " §f" + rec.progress() + "§8/§f" + rec.target();
                }
            }

            String finalGloriaLine = gloriaLine;
            String finalDailyLine = dailyLine;
            long refreshedAt = System.currentTimeMillis();
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                snapshot.gloriaLine = finalGloriaLine;
                snapshot.dailyLine = finalDailyLine;
                snapshot.lastRefreshAt = refreshedAt;
                snapshot.refreshInFlight.set(false);
            });
        });
    }

    private static final class EventSnapshot {
        volatile String gloriaLine = "§7Gloria §e0";
        volatile String dailyLine = "§8Sin objetivo";
        volatile long lastRefreshAt = 0L;
        final AtomicBoolean refreshInFlight = new AtomicBoolean(false);
    }
}
