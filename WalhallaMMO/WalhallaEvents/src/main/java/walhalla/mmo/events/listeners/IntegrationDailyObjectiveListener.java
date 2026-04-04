package walhalla.mmo.events.listeners;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import walhalla.mmo.core.api.events.DailyObjectiveIncrementEvent;
import walhalla.mmo.events.daily.DailyObjectiveManager;
import walhalla.mmo.events.daily.DailyObjectiveType;

/**
 * Bridges cross-module daily-progress signals into the Events daily manager.
 */
public class IntegrationDailyObjectiveListener implements Listener {

    private final DailyObjectiveManager dailyManager;

    public IntegrationDailyObjectiveListener(DailyObjectiveManager dailyManager) {
        this.dailyManager = dailyManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDailyObjectiveIncrement(DailyObjectiveIncrementEvent event) {
        DailyObjectiveType type;
        try {
            type = DailyObjectiveType.valueOf(event.getObjectiveType());
        } catch (IllegalArgumentException ex) {
            return;
        }
        dailyManager.progress(event.getPlayerUuid(), type, event.getAmount());
    }
}
