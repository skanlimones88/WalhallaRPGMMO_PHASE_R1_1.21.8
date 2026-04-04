package walhalla.mmo.menu.shop;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class ShopCommand implements CommandExecutor, TabCompleter {

    private enum ShopTarget {
        BLACKSMITH,
        MAGE,
        HERBALIST
    }

    private static final Set<String> BLACKSMITH_ALIASES = Set.of("herrero", "blacksmith", "smith", "forja");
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
        ShopTarget byLabel = targetFromToken(labelKey);

        if (args.length == 0) {
            if (byLabel != null) {
                openTarget(player, byLabel, null);
            } else {
                openTarget(player, ShopTarget.BLACKSMITH, null);
            }
            return true;
        }

        if ("reload".equalsIgnoreCase(args[0])) {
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

        if (byLabel != null) {
            openTarget(player, byLabel, args[0]);
            return true;
        }

        ShopTarget byArg = targetFromToken(args[0]);
        if (byArg != null) {
            String profileId = args.length >= 2 ? args[1] : null;
            openTarget(player, byArg, profileId);
            return true;
        }

        sender.sendMessage(c("&eUsage: /shop <herrero|mago|donhierbas> [perfil]"));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        String labelKey = label.toLowerCase(Locale.ROOT);
        ShopTarget byLabel = targetFromToken(labelKey);

        if (args.length == 1) {
            if (byLabel == null) {
                List<String> values = new ArrayList<>();
                values.add("herrero");
                values.add("mago");
                values.add("donhierbas");
                if (sender.hasPermission("walhalla.admin")) {
                    values.add("reload");
                }
                return filterByPrefix(values, args[0]);
            }
            return filterByPrefix(profileIdsFor(byLabel), args[0]);
        }

        if (args.length == 2 && byLabel == null) {
            ShopTarget byArg = targetFromToken(args[0]);
            if (byArg == null) {
                return List.of();
            }
            return filterByPrefix(profileIdsFor(byArg), args[1]);
        }

        return List.of();
    }

    private void openTarget(Player player, ShopTarget target, String profileId) {
        switch (target) {
            case BLACKSMITH -> {
                if (profileId == null || profileId.isBlank()) {
                    blacksmithGui.openMain(player);
                } else {
                    blacksmithGui.openMain(player, profileId);
                }
            }
            case MAGE -> {
                if (profileId == null || profileId.isBlank()) {
                    mageGui.openMain(player);
                } else {
                    mageGui.openMain(player, profileId);
                }
            }
            case HERBALIST -> {
                if (profileId == null || profileId.isBlank()) {
                    herbalistGui.openMain(player);
                } else {
                    herbalistGui.openMain(player, profileId);
                }
            }
        }
    }

    private ShopTarget targetFromToken(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String normalized = token.toLowerCase(Locale.ROOT);
        if (BLACKSMITH_ALIASES.contains(normalized)) {
            return ShopTarget.BLACKSMITH;
        }
        if (MAGE_ALIASES.contains(normalized)) {
            return ShopTarget.MAGE;
        }
        if (HERBALIST_ALIASES.contains(normalized)) {
            return ShopTarget.HERBALIST;
        }
        return null;
    }

    private List<String> profileIdsFor(ShopTarget target) {
        Map<String, TierProfile> profiles = switch (target) {
            case BLACKSMITH -> blacksmithConfig.getProfiles();
            case MAGE -> mageConfig.getProfiles();
            case HERBALIST -> herbalistConfig.getProfiles();
        };

        String defaultProfile = switch (target) {
            case BLACKSMITH -> blacksmithConfig.getDefaultProfileId();
            case MAGE -> mageConfig.getDefaultProfileId();
            case HERBALIST -> herbalistConfig.getDefaultProfileId();
        };

        List<String> ids = new ArrayList<>(profiles.keySet());
        ids.sort(String::compareToIgnoreCase);
        if (defaultProfile != null && !defaultProfile.isBlank() && ids.remove(defaultProfile)) {
            ids.add(0, defaultProfile);
        }
        return ids;
    }

    private static List<String> filterByPrefix(List<String> values, String token) {
        String normalized = token == null ? "" : token.toLowerCase(Locale.ROOT);
        return values.stream()
            .filter(v -> v.toLowerCase(Locale.ROOT).startsWith(normalized))
            .toList();
    }

    private static String c(String text) {
        return text.replace('&', '\u00A7');
    }
}
