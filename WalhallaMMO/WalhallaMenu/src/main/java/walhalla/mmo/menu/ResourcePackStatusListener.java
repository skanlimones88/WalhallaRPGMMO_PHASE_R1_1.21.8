package walhalla.mmo.menu;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Lightweight debug listener so we can verify resource-pack handshake status.
 */
public class ResourcePackStatusListener implements Listener {

    private final JavaPlugin plugin;

    public ResourcePackStatusListener(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPackStatus(PlayerResourcePackStatusEvent event) {
        plugin.getLogger().info("[UI-PACK] " + event.getPlayer().getName() + " -> " + event.getStatus());
    }
}
