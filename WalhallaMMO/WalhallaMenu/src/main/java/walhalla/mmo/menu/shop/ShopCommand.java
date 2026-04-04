package walhalla.mmo.menu.shop;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

public final class ShopCommand implements CommandExecutor, TabCompleter {

    private final BlacksmithGui blacksmithGui;
    private final BlacksmithShopConfig config;

    public ShopCommand(BlacksmithGui blacksmithGui, BlacksmithShopConfig config) {
        this.blacksmithGui = blacksmithGui;
        this.config = config;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cSolo jugadores.");
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("herrero") || args[0].equalsIgnoreCase("blacksmith")) {
            blacksmithGui.openMain(player);
            return true;
        }

        if (args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("walhalla.admin")) {
                sender.sendMessage("§cSin permiso.");
                return true;
            }
            config.reload();
            sender.sendMessage("§ablacksmith-shop.yml recargado.");
            return true;
        }

        sender.sendMessage("§eUso: /shop herrero §8o §e/shop reload");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1) {
            return sender.hasPermission("walhalla.admin")
                ? List.of("herrero", "reload")
                : List.of("herrero");
        }
        return List.of();
    }
}
