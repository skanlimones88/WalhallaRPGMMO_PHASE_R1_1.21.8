package walhalla.mmo.menu.shop;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ShopCommand implements CommandExecutor, TabCompleter {

    private final BlacksmithGui blacksmithGui;
    private final BranchMarketGui branchMarketGui;
    private final BlacksmithShopService blacksmithService;
    private final BlacksmithShopConfig blacksmithConfig;
    private final MageGui mageGui;
    private final MageShopConfig mageConfig;
    private final HerbalistGui herbalistGui;
    private final HerbalistShopConfig herbalistConfig;

    public ShopCommand(BlacksmithGui blacksmithGui, BlacksmithShopConfig blacksmithConfig,
                       MageGui mageGui, MageShopConfig mageConfig,
                       HerbalistGui herbalistGui, HerbalistShopConfig herbalistConfig,
                       BranchMarketGui branchMarketGui, BlacksmithShopService blacksmithService) {
        this.blacksmithGui = blacksmithGui;
        this.blacksmithConfig = blacksmithConfig;
        this.mageGui = mageGui;
        this.mageConfig = mageConfig;
        this.herbalistGui = herbalistGui;
        this.herbalistConfig = herbalistConfig;
        this.branchMarketGui = branchMarketGui;
        this.blacksmithService = blacksmithService;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("\u00A7cSolo jugadores.");
            return true;
        }

        String root = command.getName().toLowerCase(Locale.ROOT);
        if (root.equals("herrero")) {
            String vendorProfile = args.length > 0 ? args[0] : blacksmithService.getDefaultVendorProfile();
            blacksmithGui.openMain(player, vendorProfile);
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
            branchMarketGui.openMain(player, blacksmithService.getDefaultMarketProfile(),
                blacksmithService.getDefaultVendorProfile());
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        if (sub.equals("reload")) {
            if (!sender.hasPermission("walhalla.admin")) {
                sender.sendMessage("\u00A7cSin permiso.");
                return true;
            }
            blacksmithConfig.reload();
            mageConfig.reload();
            herbalistConfig.reload();
            sender.sendMessage("\u00A7ablacksmith-shop.yml, mage-shop.yml y herbalist-shop.yml recargados.");
            return true;
        }

        if (sub.equals("herrero") || sub.equals("blacksmith")) {
            String vendorProfile = args.length > 1 ? args[1] : blacksmithService.getDefaultVendorProfile();
            blacksmithGui.openMain(player, vendorProfile);
            return true;
        }
        if (sub.equals("mago") || sub.equals("mage") || sub.equals("arcanista")) {
            mageGui.openMain(player);
            return true;
        }
        if (sub.equals("donhierbas")
            || sub.equals("hierbas")
            || sub.equals("boticario")
            || sub.equals("herbalist")) {
            herbalistGui.openMain(player);
            return true;
        }

        if (blacksmithService.hasMarketProfile(sub)) {
            String vendorProfile = args.length > 1 ? args[1] : blacksmithService.getDefaultVendorProfile();
            branchMarketGui.openMain(player, sub, vendorProfile);
            return true;
        }

        sender.sendMessage("\u00A7cMercado desconocido: \u00A7f" + args[0]);
        sender.sendMessage("\u00A77Mercados disponibles: \u00A7f" + String.join(", ", blacksmithService.getMarketProfiles()));
        sender.sendMessage("\u00A7eUso: /shop <mercado [vendor]|herrero|mago|donhierbas|reload>");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        String root = command.getName().toLowerCase(Locale.ROOT);
        if (root.equals("herrero")) {
            if (args.length == 1) {
                return new ArrayList<>(blacksmithService.getVendorProfiles());
            }
            return List.of();
        }
        if (root.equals("mago") || root.equals("donhierbas") || root.equals("hierbas") || root.equals("boticario")) {
            return List.of();
        }
        if (!root.equals("shop")) {
            return List.of();
        }

        if (args.length == 1) {
            List<String> suggestions = new ArrayList<>();
            suggestions.addAll(blacksmithService.getMarketProfiles());
            suggestions.add("herrero");
            suggestions.add("mago");
            suggestions.add("donhierbas");
            if (sender.hasPermission("walhalla.admin")) {
                suggestions.add("reload");
            }
            return suggestions;
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("herrero") || sub.equals("blacksmith") || blacksmithService.hasMarketProfile(sub)) {
                return new ArrayList<>(blacksmithService.getVendorProfiles());
            }
        }
        return List.of();
    }
}
