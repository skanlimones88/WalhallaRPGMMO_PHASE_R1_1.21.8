package walhalla.mmo.quests;

import org.bukkit.NamespacedKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.persistence.PersistentDataType;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;
import walhalla.mmo.quests.model.ObjectiveType;

/**
 * Quest progression bridge for mob kills coming from the integration bus.
 */
public class QuestMobKillListener implements Listener {

    private static final NamespacedKey WORLD_BOSS_KEY = new NamespacedKey("walhalla", "world_boss");

    private final QuestManager questManager;

    public QuestMobKillListener(QuestManager questManager) {
        this.questManager = questManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobKill(WalhallaMobKillEvent event) {
        boolean isBossKill = event.getVictim().getPersistentDataContainer()
            .has(WORLD_BOSS_KEY, PersistentDataType.BYTE)
            || event.getVictim().getScoreboardTags().contains("walhalla_dungeon_boss");

        questManager.progressAsync(
            event.getKiller().getUniqueId(),
            isBossKill ? ObjectiveType.KILL_BOSS : ObjectiveType.KILL_MOB,
            event.getVictimType().name(),
            1
        );
    }
}
