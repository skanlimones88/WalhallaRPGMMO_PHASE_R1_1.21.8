package walhalla.mmo.menu.shop;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class ShopCommand implements CommandExecutor, TabCompleter {

    private static final Set<String> MAGE_ALIASES = Set.of("mago", "mage", "arcanista");
    private static final Set<String> HERBALIST_ALIASES = Set.of(
        "donhierbas", "herbalist", "hierbas", "hierbero", "boticario", "alquimista"
    );

    private final BlacksmithGui blacksmithGui;
    private final HerbalistGui herbalistGui;
    private final MageGui mageGui;
    private final BlacksmithShopConfig blacksmithConfig;
    private final HerbalistShopConfig herbalistConfig;
    private final MageShopConfig mageConfig;

    public ShopCommand(
        BlacksmithGui blacksmithGui,
        HerbalistGui herbalistGui,
        MageGui mageGui,
        BlacksmithShopConfig blacksmithConfig,
        HerbalistShopConfig herbalistConfig,
        MageShopConfig mageConfig
    ) {
        this.blacksmithGui = blacksmithGui;
        this.herbalistGui = herbalistGui;
        this.mageGui = mageGui;
        this.blacksmithConfig = blacksmithConfig;
        this.herbalistConfig = herbalistConfig;
        this.mageConfig = mageConfig;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }

        String labelKey = label.toLowerCase(Locale.ROOT);
        if (args.length == 0) {
            if (MAGE_ALIASES.contains(labelKey)) {
                mageGui.openMain(player);
                return true;
            }
            if (HERBALIST_ALIASES.contains(labelKey)) {
                herbalistGui.openMain(player);
                return true;
            }
            blacksmithGui.openMain(player);
            return true;
        }

        String target = args[0].toLowerCase(Locale.ROOT);
        if (target.equals("herrero") || target.equals("blacksmith") || target.equals("smith")) {
            blacksmithGui.openMain(player);
            return true;
        }
        if (MAGE_ALIASES.contains(target)) {
            mageGui.openMain(player);
            return true;
        }
        if (HERBALIST_ALIASES.contains(target)) {
            herbalistGui.openMain(player);
            return true;
        }
        if (target.equals("reload")) {
            if (!sender.hasPermission("walhalla.admin")) {
                sender.sendMessage(c("&cNo permission."));
                return true;
            }
            blacksmithConfig.reload();
            herbalistConfig.reload();
            mageConfig.reload();
            sender.sendMessage(c("&aShops reloaded: blacksmith, herbalist, mage."));
            return true;
        }

        sender.sendMessage(c("&eUsage: /shop <herrero|mago|donhierbas|reload>"));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) {
            return List.of();
        }

        List<String> values = new ArrayList<>();
        values.add("herrero");
        values.add("mago");
        values.add("donhierbas");
        if (sender.hasPermission("walhalla.admin")) {
            values.add("reload");
        }

        String token = args[0].toLowerCase(Locale.ROOT);
        return values.stream().filter(v -> v.startsWith(token)).toList();
    }

    private static String c(String text) {
        return text.replace('&', '\u00A7');
    }
}
