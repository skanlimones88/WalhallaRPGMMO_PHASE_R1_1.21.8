package walhalla.mmo.menu.shop;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

public final class ShopCommand implements CommandExecutor, TabCompleter {

    private final BlacksmithGui blacksmithGui;
    private final BlacksmithShopConfig blacksmithConfig;
    private final MageGui mageGui;
    private final MageShopConfig mageConfig;
    private final HerbalistGui herbalistGui;
    private final HerbalistShopConfig herbalistConfig;

    public ShopCommand(BlacksmithGui blacksmithGui, BlacksmithShopConfig blacksmithConfig,
                       MageGui mageGui, MageShopConfig mageConfig,
                       HerbalistGui herbalistGui, HerbalistShopConfig herbalistConfig) {
        this.blacksmithGui = blacksmithGui;
        this.blacksmithConfig = blacksmithConfig;
        this.mageGui = mageGui;
        this.mageConfig = mageConfig;
        this.herbalistGui = herbalistGui;
        this.herbalistConfig = herbalistConfig;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cSolo jugadores.");
            return true;
        }

        String root = command.getName().toLowerCase();
        if (root.equals("herrero")) {
            blacksmithGui.openMain(player);
            return true;
        }
        if (root.equals("mago")) {
            mageGui.openMain(player);
            return true;
        }
        if (root.equals("donhierbas") || root.equals("hierbas") || root.equals("boticario")) {
            herbalistGui.openMain(player);
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage("§eUso: /shop <herrero|mago|donhierbas|reload>");
            return true;
        }

        if (args[0].equalsIgnoreCase("herrero") || args[0].equalsIgnoreCase("blacksmith")) {
            blacksmithGui.openMain(player);
            return true;
        }
        if (args[0].equalsIgnoreCase("mago") || args[0].equalsIgnoreCase("mage") || args[0].equalsIgnoreCase("arcanista")) {
            mageGui.openMain(player);
            return true;
        }
        if (args[0].equalsIgnoreCase("donhierbas")
            || args[0].equalsIgnoreCase("hierbas")
            || args[0].equalsIgnoreCase("boticario")
            || args[0].equalsIgnoreCase("herbalist")) {
            herbalistGui.openMain(player);
            return true;
        }

        if (args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("walhalla.admin")) {
                sender.sendMessage("§cSin permiso.");
                return true;
            }
            blacksmithConfig.reload();
            mageConfig.reload();
            herbalistConfig.reload();
            sender.sendMessage("§ablacksmith-shop.yml, mage-shop.yml y herbalist-shop.yml recargados.");
            return true;
        }

        sender.sendMessage("§eUso: /shop <herrero|mago|donhierbas|reload>");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("herrero")
            || command.getName().equalsIgnoreCase("mago")
            || command.getName().equalsIgnoreCase("donhierbas")
            || command.getName().equalsIgnoreCase("hierbas")
            || command.getName().equalsIgnoreCase("boticario")) {
            return List.of();
        }
        if (args.length == 1) {
            return sender.hasPermission("walhalla.admin")
                ? List.of("herrero", "mago", "donhierbas", "reload")
                : List.of("herrero", "mago", "donhierbas");
        }
        return List.of();
    }
}
