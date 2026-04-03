package walhalla.mmo.events.listeners;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import walhalla.mmo.core.api.events.GloriaAwardEvent;
import walhalla.mmo.events.gloria.GloriaManager;

/**
 * Bridges core integration gloria signals into the Events gloria manager.
 */
public class IntegrationGloriaListener implements Listener {

    private final GloriaManager gloriaManager;

    public IntegrationGloriaListener(GloriaManager gloriaManager) {
        this.gloriaManager = gloriaManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGloriaAward(GloriaAwardEvent event) {
        gloriaManager.award(event.getPlayerUuid(), event.getAmount(), event.getReason());
    }
}
