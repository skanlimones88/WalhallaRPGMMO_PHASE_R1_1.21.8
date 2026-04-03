package walhalla.mmo.quests;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;
import walhalla.mmo.quests.model.ObjectiveType;

/**
 * Quest progression bridge for mob kills coming from the integration bus.
 */
public class QuestMobKillListener implements Listener {

    private final QuestManager questManager;

    public QuestMobKillListener(QuestManager questManager) {
        this.questManager = questManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobKill(WalhallaMobKillEvent event) {
        questManager.progressAsync(
            event.getKiller().getUniqueId(),
            ObjectiveType.KILL_MOB,
            event.getVictimType().name(),
            1
        );
    }
}
