package walhalla.mmo.quests;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import walhalla.mmo.core.api.events.QuestProgressEvent;
import walhalla.mmo.quests.model.ObjectiveType;

/**
 * Routes generic QuestProgressEvent signals to QuestManager.
 *
 * QuestMobKillListener already handles KILL_MOB via WalhallaMobKillEvent.
 * This listener covers every other ObjectiveType that arrives via
 * IntegrationBus.fireQuestProgress() — including KILL_BOSS, COMPLETE_DUNGEON,
 * EARN_WCOIN, etc.  Previously these events were fired but never consumed,
 * making KILL_BOSS objectives permanently incompletable (BUG-019).
 */
public class QuestProgressListener implements Listener {

    private final QuestManager questManager;

    public QuestProgressListener(QuestManager questManager) {
        this.questManager = questManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onQuestProgress(QuestProgressEvent event) {
        ObjectiveType type;
        try {
            type = ObjectiveType.valueOf(event.getTypeName());
        } catch (IllegalArgumentException e) {
            return; // unknown type — ignore
        }

        // KILL_MOB is already handled by QuestMobKillListener via WalhallaMobKillEvent.
        // All other types route here.
        if (type == ObjectiveType.KILL_MOB) return;

        questManager.progressAsync(
            event.getPlayerUuid(),
            type,
            event.getTargetId(),
            event.getAmount()
        );
    }
}
