package walhalla.mmo.visuals.hud;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * {@code /walhallahud} — toggle the sidebar on/off for the invoking player.
 * Simple no-frills handler; no arguments, no permission gating (every player
 * can hide their own HUD).
 */
public final class SidebarToggleCommand implements CommandExecutor {

    private final SidebarHudTask sidebar;

    public SidebarToggleCommand(SidebarHudTask sidebar) {
        this.sidebar = sidebar;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender,
                             @NotNull Command command,
                             @NotNull String label,
                             @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cOnly players can toggle the sidebar.");
            return true;
        }
        boolean nowVisible = sidebar.toggle(player);
        player.sendMessage(nowVisible
                ? "§aSidebar HUD: §fON"
                : "§7Sidebar HUD: §fOFF");
        return true;
    }
}
