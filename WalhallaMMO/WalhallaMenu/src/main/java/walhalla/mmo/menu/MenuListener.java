package walhalla.mmo.menu;

import org.bukkit.event.Listener;

/**
 * All Walhalla GUI click routing has been migrated to triumph-gui GuiItem lambdas.
 * Click cancellation and action routing are handled internally by triumph-gui's GuiListener,
 * registered automatically via TriumphGui.init(plugin) in WalhallaMenuPlugin.onEnable().
 */
public class MenuListener implements Listener {
}
