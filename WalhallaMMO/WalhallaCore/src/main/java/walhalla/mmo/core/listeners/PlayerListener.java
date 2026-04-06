package walhalla.mmo.core.listeners;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.managers.PlayerDataManager;
import walhalla.mmo.core.managers.XPManager;

public class PlayerListener implements Listener {

    private final PlayerDataManager dataManager;
    private final XPManager xpManager;

    public PlayerListener(PlayerDataManager dataManager, XPManager xpManager) {
        this.dataManager = dataManager;
        this.xpManager   = xpManager;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onJoin(PlayerJoinEvent event) {
        dataManager.loadAsync(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent event) {
        xpManager.clearAntiGrindState(event.getPlayer().getUniqueId());
        dataManager.saveAndUnload(event.getPlayer().getUniqueId());
        var ab = WalhallaAPI.get().getActionBar();
        if (ab != null) ab.clear(event.getPlayer().getUniqueId());
    }
}
