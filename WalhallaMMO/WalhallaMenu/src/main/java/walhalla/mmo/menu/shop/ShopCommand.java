package walhalla.mmo.menu.shop;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class ShopCommand implements CommandExecutor, TabCompleter {

    private final BlacksmithGui blacksmithGui;
    private final BranchMarketGui branchMarketGui;
    private final BlacksmithShopConfig config;
    private final BlacksmithShopService service;

    public ShopCommand(BlacksmithGui blacksmithGui,
                       BranchMarketGui branchMarketGui,
                       BlacksmithShopConfig config,
                       BlacksmithShopService service) {
        this.blacksmithGui = blacksmithGui;
        this.branchMarketGui = branchMarketGui;
        this.config = config;
        this.service = service;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Ã‚Â§cSolo jugadores.");
            return true;
        }

        boolean directBlacksmithCommand = isDirectBlacksmith(command.getName(), label);
        if (!directBlacksmithCommand && args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("walhalla.admin")) {
                sender.sendMessage("Ã‚Â§cSin permiso.");
                return true;
            }
            config.reload();
            sender.sendMessage("Ã‚Â§ablacksmith-shop.yml recargado.");
            return true;
        }

        if (directBlacksmithCommand) {
            String vendorProfile = args.length >= 1 ? args[0] : null;
            return openMarket(player, "guerrero", vendorProfile);
        }

        if (args.length == 0) {
            return openMarket(player, service.getDefaultMarketProfile(), null);
        }

        String market = args[0];
        String vendor = args.length >= 2 ? args[1] : null;
        return openMarket(player, market, vendor);
    }

    private boolean openMarket(Player player, String marketIdRaw, String vendorProfile) {
        String normalizedMarket = normalizeMarketAlias(marketIdRaw);
        if (normalizedMarket != null && !normalizedMarket.isBlank() && !service.hasMarketProfile(normalizedMarket)) {
            player.sendMessage("Ã‚Â§cMercado desconocido: Ã‚Â§f" + marketIdRaw);
            player.sendMessage("Ã‚Â§7Disponibles: Ã‚Â§f" + String.join(", ", service.getMarketProfiles()));
            return true;
        }
        if (vendorProfile != null && !vendorProfile.isBlank() && !service.hasVendorProfile(vendorProfile)) {
            player.sendMessage("Ã‚Â§cPerfil de vendedor desconocido: Ã‚Â§f" + vendorProfile);
            player.sendMessage("Ã‚Â§7Disponibles: Ã‚Â§f" + String.join(", ", service.getVendorProfiles()));
            return true;
        }

        String resolvedMarket = service.resolveMarketProfile(normalizedMarket);
        String resolvedVendor = service.resolveVendorProfile(vendorProfile);
        if ("guerrero".equalsIgnoreCase(resolvedMarket)) {
            blacksmithGui.openMain(player, resolvedVendor);
        } else {
            branchMarketGui.openMain(player, resolvedMarket, resolvedVendor);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        boolean directBlacksmithCommand = isDirectBlacksmith(command.getName(), label);

        if (directBlacksmithCommand) {
            if (args.length == 1) {
                return filter(new ArrayList<>(service.getVendorProfiles()), args[0]);
            }
            return Collections.emptyList();
        }

        if (args.length == 1) {
            List<String> values = new ArrayList<>(service.getMarketProfiles());
            if (sender.hasPermission("walhalla.admin")) {
                values.add("reload");
            }
            return filter(values, args[0]);
        }
        if (args.length == 2) {
            return filter(new ArrayList<>(service.getVendorProfiles()), args[1]);
        }
        return Collections.emptyList();
    }

    private boolean isDirectBlacksmith(String commandName, String label) {
        return commandName.equalsIgnoreCase("herrero")
            || commandName.equalsIgnoreCase("blacksmith")
            || label.equalsIgnoreCase("herrero")
            || label.equalsIgnoreCase("blacksmith")
            || label.equalsIgnoreCase("smith");
    }

    private String normalizeMarketAlias(String raw) {
        if (raw == null) return null;
        String low = raw.trim().toLowerCase(Locale.ROOT);
        if (low.isBlank()) return null;
        return switch (low) {
            case "herrero", "blacksmith", "smith" -> "guerrero";
            case "hunter", "archer" -> "cazador";
            case "wizard", "sorcerer" -> "mago";
            case "tank" -> "tanque";
            case "herbalista", "donhierbas" -> "don_hierbas";
            case "herrero_oficio", "oficio_herrero" -> "herrero_oficio";
            default -> low;
        };
    }

    private List<String> filter(List<String> values, String token) {
        String low = token == null ? "" : token.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String value : values) {
            if (value.toLowerCase(Locale.ROOT).startsWith(low)) {
                out.add(value);
            }
        }
        return out;
    }
}
