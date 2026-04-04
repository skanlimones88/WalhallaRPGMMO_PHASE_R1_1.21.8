package walhalla.mmo.professions.commands;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.professions.crafting.CraftingRecipe;
import walhalla.mmo.professions.crafting.CraftingService;
import walhalla.mmo.professions.crafting.CraftingStation;
import walhalla.mmo.professions.gui.CraftingGui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class CraftCommand implements CommandExecutor, TabCompleter {

    private static final int PAGE_SIZE = 12;

    private final CraftingService craftingService;
    private final CraftingGui craftingGui;

    public CraftCommand(CraftingService craftingService, CraftingGui craftingGui) {
        this.craftingService = craftingService;
        this.craftingGui = craftingGui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }

        if (args.length == 0) {
            craftingGui.openTree(player);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "tree" -> {
                showTree(player);
                craftingGui.openTree(player);
            }
            case "gui" -> {
                if (args.length >= 2 && craftingService.hasStation(args[1])) {
                    craftingGui.openRecipes(player, args[1], 0);
                } else if (args.length >= 2 && !args[1].isBlank()) {
                    player.sendMessage(c("&cUnknown station: &f" + args[1]));
                } else {
                    craftingGui.openTree(player);
                }
            }
            case "stations" -> {
                showStations(player);
                craftingGui.openStations(player, null, 0);
            }
            case "list" -> listStation(player, args);
            case "search" -> searchRecipes(player, args);
            case "make" -> craftRecipe(player, args);
            case "reload" -> reload(player);
            default -> sendHelp(player);
        }
        return true;
    }

    private void sendHelp(Player player) {
        player.sendMessage(c("&6=== Crafting (Albion loop) ==="));
        player.sendMessage(c("&e/craft &7- open the crafting tree GUI"));
        player.sendMessage(c("&e/craft stations &7- open stations GUI"));
        player.sendMessage(c("&e/craft gui <station> &7- open a station directly"));
        player.sendMessage(c("&e/craft tree &7- show your unlocked tier per trade branch"));
        player.sendMessage(c("&e/craft list <station> [page] &7- list station recipes in chat"));
        player.sendMessage(c("&e/craft search <text> &7- search recipe id"));
        player.sendMessage(c("&e/craft make <recipeId> [amount] &7- craft recipe"));
        player.sendMessage(c("&8Tip: gather -> refine -> craft -> sell/use"));
    }

    private void showTree(Player player) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) {
            player.sendMessage(c("&cProfile not loaded."));
            return;
        }
        player.sendMessage(c("&6=== Profession Crafting Tree ==="));
        for (Branch branch : Branch.values()) {
            if (!branch.isTrade()) {
                continue;
            }
            int tier = craftingService.unlockedTier(profile, branch);
            long xp = profile.getBranchXP(branch);
            String owned = profile.hasBranch(branch) ? "&aUnlocked" : "&cLocked";
            player.sendMessage(c(
                "&e" + branch.getDisplayName() + " &7- &fT" + tier + " &8| XP " + xp + " &8| " + owned
            ));
        }
    }

    private void showStations(Player player) {
        Map<String, CraftingStation> stations = craftingService.getStations();
        player.sendMessage(c("&6=== Crafting Stations ==="));
        for (CraftingStation station : stations.values()) {
            player.sendMessage(c(
                "&e" + station.getId() + " &8- &f" + station.getDisplayName()
                    + " &8(" + station.getBranch().getDisplayName() + ")"
            ));
        }
    }

    private void listStation(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(c("&cUsage: /craft list <station> [page]"));
            return;
        }

        String stationId = args[1].toLowerCase(Locale.ROOT);
        List<CraftingRecipe> recipes = craftingService.getRecipesForStation(stationId);
        if (recipes.isEmpty()) {
            player.sendMessage(c("&cNo recipes for station " + stationId + "."));
            return;
        }

        int page = parsePage(args.length >= 3 ? args[2] : "1");
        int totalPages = (int) Math.ceil(recipes.size() / (double) PAGE_SIZE);
        page = Math.max(1, Math.min(totalPages, page));
        int from = (page - 1) * PAGE_SIZE;
        int to = Math.min(recipes.size(), from + PAGE_SIZE);

        player.sendMessage(c(
            "&6=== " + stationId.toUpperCase(Locale.ROOT) + " recipes (" + page + "/" + totalPages + ") ==="
        ));
        for (CraftingRecipe recipe : recipes.subList(from, to)) {
            player.sendMessage(c(
                "&e" + recipe.getId()
                    + " &8| &fT" + recipe.getTier()
                    + " &8| &f" + craftingService.prettyMaterial(recipe.getOutputMaterial()) + " x" + recipe.getOutputAmount()
                    + " &8| cost " + recipe.getWcraftCost() + " WCRAFT"
            ));
        }
        if (page < totalPages) {
            player.sendMessage(c("&8Next page: &e/craft list " + stationId + " " + (page + 1)));
        }
    }

    private void searchRecipes(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(c("&cUsage: /craft search <text>"));
            return;
        }

        String token = args[1].toLowerCase(Locale.ROOT);
        List<String> all = craftingService.allRecipeIds();
        List<String> matches = new ArrayList<>();
        for (String id : all) {
            if (id.contains(token)) {
                matches.add(id);
            }
            if (matches.size() >= PAGE_SIZE) {
                break;
            }
        }

        if (matches.isEmpty()) {
            player.sendMessage(c("&cNo recipes found for '" + token + "'."));
            return;
        }

        player.sendMessage(c("&6=== Recipe search: " + token + " ==="));
        for (String id : matches) {
            player.sendMessage(c("&e" + id));
        }
    }

    private void craftRecipe(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(c("&cUsage: /craft make <recipeId> [amount]"));
            return;
        }

        CraftingRecipe recipe = craftingService.findRecipe(args[1]);
        if (recipe == null) {
            player.sendMessage(c("&cUnknown recipe: " + args[1]));
            return;
        }

        int amount = 1;
        if (args.length >= 3) {
            try {
                amount = Math.max(1, Integer.parseInt(args[2]));
            } catch (NumberFormatException ex) {
                player.sendMessage(c("&cAmount must be a number."));
                return;
            }
        }

        CraftingService.CraftResult result = craftingService.craft(player, recipe, amount);
        player.sendMessage(c((result.success() ? "&a" : "&c") + result.message()));
    }

    private void reload(Player player) {
        if (!player.hasPermission("walhalla.craft.admin")) {
            player.sendMessage(c("&cNo permission."));
            return;
        }
        craftingService.reload();
        player.sendMessage(c("&aCrafting config reloaded."));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return filter(List.of("tree", "gui", "stations", "list", "search", "make", "reload"), args[0]);
        }
        if (args.length == 2 && ("list".equalsIgnoreCase(args[0]) || "gui".equalsIgnoreCase(args[0]))) {
            return filter(new ArrayList<>(craftingService.getStations().keySet()), args[1]);
        }
        if (args.length == 2 && "make".equalsIgnoreCase(args[0])) {
            return filter(craftingService.allRecipeIds(), args[1]);
        }
        if (args.length == 3 && "make".equalsIgnoreCase(args[0])) {
            return List.of("1", "5", "10", "32", "64");
        }
        return Collections.emptyList();
    }

    private int parsePage(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ex) {
            return 1;
        }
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

    private static String c(String text) {
        return text.replace('&', '\u00A7');
    }
}
