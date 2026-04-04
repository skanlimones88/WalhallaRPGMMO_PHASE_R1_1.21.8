package walhalla.mmo.visuals.listeners;

import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.events.WalhallaDailyProgressEvent;
import walhalla.mmo.visuals.service.VisualPulseService;

/**
 * Shows daily objective progression pulses.
 */
public class DailyProgressVisualListener implements Listener {

    private final JavaPlugin plugin;
    private final VisualPulseService pulseService;

    public DailyProgressVisualListener(JavaPlugin plugin, VisualPulseService pulseService) {
        this.plugin = plugin;
        this.pulseService = pulseService;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDailyProgress(WalhallaDailyProgressEvent event) {
        if (!plugin.getConfig().getBoolean("daily-progress.enabled", true)) return;
        Player player = plugin.getServer().getPlayer(event.getPlayerUuid());
        if (player == null || !player.isOnline()) return;

        String type = event.getObjectiveType();
        String prettyType = type == null ? "DAILY" : type.replace('_', ' ');

        if (event.isClaimed()) {
            if (plugin.getConfig().getBoolean("daily-progress.actionbar", true)) {
                pulseService.enqueueActionBar(player, "§6☀ Daily Claimed §8| §a" + prettyType);
            }
            if (plugin.getConfig().getBoolean("daily-progress.sound", true)) {
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.0f);
                var loc = player.getLocation().add(0, 1.1, 0);
                player.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, loc, 20, 0.5, 0.6, 0.5, 0.02);
            }
            return;
        }

        int progress = event.getProgress();
        int target = event.getTarget();
        boolean completed = progress >= target;
        if (plugin.getConfig().getBoolean("daily-progress.actionbar", true)) {
            pulseService.enqueueActionBar(player, "§6☀ Daily §f" + prettyType + " §8| §e" + progress + "/" + target
                + (completed ? " §aREADY TO CLAIM" : ""));
        }

        if (!plugin.getConfig().getBoolean("daily-progress.sound", true)) return;
        if (completed) {
            player.playSound(player.getLocation(), Sound.BLOCK_BELL_USE, 0.65f, 1.2f);
            player.sendTitle("", "§6Daily Ready §8— §e/daily claim", 0, 20, 10);
        } else {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.35f, 1.8f);
        }
    }
}
