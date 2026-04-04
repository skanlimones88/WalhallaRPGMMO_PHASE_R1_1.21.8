package walhalla.mmo.events.listeners;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import walhalla.mmo.events.daily.DailyObjectiveManager;

/**
 * Warms daily cache on login to avoid first-open UI fallback.
 */
public class DailyPreloadListener implements Listener {

    private final DailyObjectiveManager dailyManager;

    public DailyPreloadListener(DailyObjectiveManager dailyManager) {
        this.dailyManager = dailyManager;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        dailyManager.preload(event.getPlayer().getUniqueId());
    }
}
