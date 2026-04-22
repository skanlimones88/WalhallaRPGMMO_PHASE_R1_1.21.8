package walhalla.mmo.visuals.listeners;

import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.visuals.service.VisualPulseService;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * First-pass visual bridge for the integration bus.
 */
public class MobKillVisualListener implements Listener {

    private final JavaPlugin plugin;
    private final VisualPulseService pulseService;
    private final Map<UUID, KillStreak> streaks = new ConcurrentHashMap<>();

    public MobKillVisualListener(JavaPlugin plugin, VisualPulseService pulseService) {
        this.plugin = plugin;
        this.pulseService = pulseService;
    }

    /** Free per-player streak state when they disconnect so the map does not leak. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        streaks.remove(event.getPlayer().getUniqueId());
    }

    /** Clear all streak state — call from plugin onDisable/reload. */
    public void clear() {
        streaks.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobKill(WalhallaMobKillEvent event) {
        Player killer = event.getKiller();
        if (!killer.isOnline()) return;

        int streak = updateStreak(killer.getUniqueId());
        String rewardLine = buildRewardLine(event, streak);
        if (rewardLine.isEmpty()) return;

        if (plugin.getConfig().getBoolean("mob-kill.actionbar", true)) {
            pulseService.enqueueActionBar(killer, rewardLine);
        }

        if (plugin.getConfig().getBoolean("mob-kill.sound", true)) {
            float pitch = streak >= 5 ? 1.7f : streak >= 3 ? 1.55f : 1.4f;
            killer.playSound(killer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.55f, pitch);
        }

        if ("BLACK".equalsIgnoreCase(event.getZoneType())
                && plugin.getConfig().getBoolean("mob-kill.black-zone-pulse", true)) {
            org.bukkit.Location dLoc = event.getDeathLocation();
            if (dLoc != null && dLoc.getWorld() != null) {
                org.bukkit.Location loc = dLoc.clone().add(0, 1.1, 0);
                loc.getWorld().spawnParticle(Particle.SOUL, loc, 8, 0.35, 0.4, 0.35, 0.03);
                loc.getWorld().spawnParticle(Particle.LARGE_SMOKE, loc, 6, 0.25, 0.35, 0.25, 0.01);
            }
        }

        if (isStreakMilestone(streak)) {
            triggerStreakMilestone(killer, streak);
        }
    }

    private String buildRewardLine(WalhallaMobKillEvent event, int streak) {
        StringBuilder sb = new StringBuilder("§6☠ §f");
        sb.append(event.getVictimType().name().toLowerCase().replace('_', ' '));

        boolean hasRewards = false;
        Branch branch = event.getBranch();
        long xp = event.getBranchXpReward();
        long wcoin = event.getWcoinReward();

        if (branch != null && xp > 0) {
            sb.append(" §8| §6+").append(xp)
                .append(" XP §7[§e").append(branch.getDisplayName()).append("§7]");
            hasRewards = true;
        }
        if (wcoin > 0) {
            sb.append(" §8| §6+").append(wcoin).append(" WCOIN");
            hasRewards = true;
        }

        String zoneType = event.getZoneType();
        if (zoneType != null) {
            sb.append(" §8| ").append(zoneTag(zoneType));
        }
        if (streak >= 2 && plugin.getConfig().getBoolean("mob-kill.streak.enabled", true)) {
            sb.append(" §8| ").append(streakTag(streak));
        }

        return hasRewards ? sb.toString() : "";
    }

    private String zoneTag(String zoneType) {
        return switch (zoneType.toUpperCase()) {
            case "BLACK" -> "§4BLACK";
            case "DANGEROUS" -> "§cDANGEROUS";
            case "CONTESTED" -> "§eCONTESTED";
            default -> "§aSAFE";
        };
    }

    private String streakTag(int streak) {
        if (streak >= 15) return "§4x" + streak + " RAMPAGE";
        if (streak >= 10) return "§cx" + streak + " DOMINATION";
        if (streak >= 5) return "§6x" + streak + " STREAK";
        return "§ex" + streak + " STREAK";
    }

    private int updateStreak(UUID uuid) {
        if (!plugin.getConfig().getBoolean("mob-kill.streak.enabled", true)) return 1;
        long now = System.currentTimeMillis();
        long windowMs = Math.max(1000L, plugin.getConfig().getLong("mob-kill.streak.window-ms", 7000L));

        KillStreak state = streaks.computeIfAbsent(uuid, _k -> new KillStreak());
        synchronized (state) {
            if ((now - state.lastKillAt) <= windowMs) {
                state.count++;
            } else {
                state.count = 1;
            }
            state.lastKillAt = now;
            return state.count;
        }
    }

    private boolean isStreakMilestone(int streak) {
        if (!plugin.getConfig().getBoolean("mob-kill.streak.milestone-effects", true)) return false;
        List<Integer> thresholds = plugin.getConfig().getIntegerList("mob-kill.streak.milestones");
        if (thresholds.isEmpty()) thresholds = List.of(3, 5, 10, 15);
        for (int threshold : thresholds) {
            if (threshold == streak) return true;
        }
        return false;
    }

    private void triggerStreakMilestone(Player killer, int streak) {
        killer.sendTitle("§6§lx" + streak + " STREAK", "§fNo pares ahora", 0, 25, 8);
        killer.playSound(killer.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.0f);
        var loc = killer.getLocation().add(0, 1.0, 0);
        killer.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, loc, 16, 0.5, 0.6, 0.5, 0.03);
        killer.getWorld().spawnParticle(Particle.ENCHANT, loc, 20, 0.65, 0.7, 0.65, 0.3);
    }

    private static final class KillStreak {
        volatile int count = 0;
        volatile long lastKillAt = 0L;
    }
}
