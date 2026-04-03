package walhalla.mmo.visuals.listeners;

import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.events.WalhallaQuestObjectiveProgressEvent;
import walhalla.mmo.visuals.service.VisualPulseService;

/**
 * Lightweight real-time feedback for quest objective progression.
 */
public class QuestProgressVisualListener implements Listener {

    private final JavaPlugin plugin;
    private final VisualPulseService pulseService;

    public QuestProgressVisualListener(JavaPlugin plugin, VisualPulseService pulseService) {
        this.plugin = plugin;
        this.pulseService = pulseService;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuestObjectiveProgress(WalhallaQuestObjectiveProgressEvent event) {
        if (!plugin.getConfig().getBoolean("quest-progress.enabled", true)) return;
        Player player = plugin.getServer().getPlayer(event.getPlayerUuid());
        if (player == null || !player.isOnline()) return;

        String quest = event.getQuestId();
        int progress = event.getProgress();
        int required = event.getRequired();
        boolean objectiveDone = progress >= required;

        String msg = "§d✦ Quest §f" + quest + " §8| §b" + progress + "/" + required
            + (objectiveDone ? " §a✓" : "");
        if (plugin.getConfig().getBoolean("quest-progress.actionbar", true)) {
            pulseService.enqueueActionBar(player, msg);
        }

        if (!plugin.getConfig().getBoolean("quest-progress.sound", true)) return;
        if (event.isQuestCompleted()) {
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.1f);
            player.sendTitle("§d§lQuest Complete", "§f" + quest, 2, 35, 12);
            var loc = player.getLocation().add(0, 1.0, 0);
            player.getWorld().spawnParticle(Particle.ENCHANT, loc, 26, 0.45, 0.55, 0.45, 0.25);
        } else if (objectiveDone) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.55f, 1.3f);
        } else {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.25f, 1.7f);
        }
    }
}
