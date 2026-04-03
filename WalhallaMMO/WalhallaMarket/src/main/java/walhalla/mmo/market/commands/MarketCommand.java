package walhalla.mmo.market.commands;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.market.gui.MarketGuiListener;
import walhalla.mmo.market.managers.MarketManager;
import walhalla.mmo.market.model.MarketListing;

import java.util.List;

public class MarketCommand implements CommandExecutor, TabCompleter {

    private final MarketManager market;
    private final Plugin plugin;
    private final MarketGuiListener gui;

    public MarketCommand(MarketManager market, Plugin plugin, MarketGuiListener gui) {
        this.market = market;
        this.plugin = plugin;
        this.gui = gui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage("§cPlayer only."); return true; }
        if (args.length == 0) {
            gui.openMain(player);
            return true;
        }

        return switch (args[0].toLowerCase()) {
            case "open", "gui", "browse" -> { gui.openBrowse(player); yield true; }
            case "sellgui", "sellmenu" -> { gui.openSell(player); yield true; }
            case "minegui", "mygui" -> { gui.openMyListingsFromCommand(player); yield true; }
            case "help"   -> { sendHelp(player); yield true; }
            case "sell"   -> cmdSell(player, args);
            case "list"   -> cmdList(player, args);
            case "buy"    -> cmdBuy(player, args);
            case "cancel" -> cmdCancel(player, args);
            case "mine"   -> cmdMine(player);
            default -> { sendHelp(player); yield true; }
        };
    }

    private boolean cmdSell(Player player, String[] args) {
        if (args.length < 2) { player.sendMessage("§cUsage: /market sell <price>"); return true; }
        long price;
        try { price = Long.parseLong(args[1]); } catch (NumberFormatException e) {
            player.sendMessage("§cPrice must be a number."); return true;
        }
        if (price <= 0) { player.sendMessage("§cPrice must be positive."); return true; }

        market.sell(player, price).thenAccept(result ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                switch (result) {
                    case SUCCESS       -> player.sendMessage("§a[Market] §fItem listed for §e" + price + " WCOIN§f.");
                    case HAND_EMPTY    -> player.sendMessage("§c[Market] Hold the item you want to sell.");
                    case LIMIT_REACHED -> player.sendMessage("§c[Market] You've reached your listing limit. Cancel some first.");
                    case INSUFFICIENT_FUNDS -> player.sendMessage("§c[Market] You do not have enough WCOIN to pay the listing fee.");
                    case DB_ERROR      -> player.sendMessage("§c[Market] Internal error. Try again.");
                }
            })
        );
        return true;
    }

    private boolean cmdList(Player player, String[] args) {
        int page = 1;
        if (args.length >= 2) try { page = Integer.parseInt(args[1]); } catch (NumberFormatException ignored) {}
        final int currentPage = page;

        market.getPage(currentPage).thenAccept(listings ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (listings.isEmpty()) {
                    player.sendMessage("§7[Market] No listings on page " + currentPage + ".");
                    return;
                }

                player.sendMessage("§6=== Market — Page " + currentPage + " ===");
                for (MarketListing l : listings) {
                    player.sendMessage("§7#" + l.getId() + " §f" + l.getItemDescription()
                        + " §7| §e" + l.getPriceWcoin() + " WCOIN §7| §8" + l.getSellerName());
                }
                player.sendMessage("§7Use §f/market buy <id> §7to purchase. §f/market list " + (currentPage + 1) + " §7for next page.");
            })
        );
        return true;
    }

    private boolean cmdBuy(Player player, String[] args) {
        if (args.length < 2) { player.sendMessage("§cUsage: /market buy <id>"); return true; }
        int id;
        try { id = Integer.parseInt(args[1]); } catch (NumberFormatException e) {
            player.sendMessage("§cID must be a number."); return true;
        }

        market.buy(player, id).thenAccept(result ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                switch (result) {
                    case SUCCESS           -> player.sendMessage("§a[Market] §fPurchase successful!");
                    case NOT_FOUND         -> player.sendMessage("§c[Market] Listing not found or expired.");
                    case OWN_LISTING       -> player.sendMessage("§c[Market] You can't buy your own listing.");
                    case INSUFFICIENT_FUNDS-> player.sendMessage("§c[Market] Not enough WCOIN.");
                    case INVENTORY_FULL    -> player.sendMessage("§c[Market] Your inventory is full.");
                    case DB_ERROR          -> player.sendMessage("§c[Market] Internal error.");
                }
            })
        );
        return true;
    }

    private boolean cmdCancel(Player player, String[] args) {
        if (args.length < 2) { player.sendMessage("§cUsage: /market cancel <id>"); return true; }
        int id;
        try { id = Integer.parseInt(args[1]); } catch (NumberFormatException e) {
            player.sendMessage("§cID must be a number."); return true;
        }

        market.cancel(player, id).thenAccept(result ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                switch (result) {
                    case SUCCESS   -> player.sendMessage("§a[Market] §fListing cancelled. Item returned to your inventory.");
                    case NOT_FOUND -> player.sendMessage("§c[Market] Listing not found.");
                    case NOT_OWNER -> player.sendMessage("§c[Market] That's not your listing.");
                    case DB_ERROR  -> player.sendMessage("§c[Market] Internal error.");
                }
            })
        );
        return true;
    }

    private boolean cmdMine(Player player) {
        market.getMyListings(player.getUniqueId()).thenAccept(mine ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (mine.isEmpty()) {
                    player.sendMessage("§7[Market] You have no active listings.");
                    return;
                }
                player.sendMessage("§6=== Your Listings ===");
                for (MarketListing l : mine) {
                    player.sendMessage("§7#" + l.getId() + " §f" + l.getItemDescription()
                        + " §7| §e" + l.getPriceWcoin() + " WCOIN");
                }
            })
        );
        return true;
    }

    private void sendHelp(Player p) {
        p.sendMessage("§6/market §7— Abrir mercado con interfaz");
        p.sendMessage("§6/market open §7— Abrir explorador visual");
        p.sendMessage("§6/market sellgui §7— Publicar desde GUI");
        p.sendMessage("§6/market minegui §7— Gestionar tus anuncios");
        p.sendMessage("§8Comandos legacy:");
        p.sendMessage("§6/market sell <price> §7— Listar objeto en mano");
        p.sendMessage("§6/market list [page] §7— Navegar por chat");
        p.sendMessage("§6/market buy <id> §7— Comprar por ID");
        p.sendMessage("§6/market cancel <id> §7— Cancelar anuncio");
        p.sendMessage("§6/market mine §7— Ver tus anuncios por chat");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) return List.of("open", "gui", "browse", "sellgui", "minegui", "sell", "list", "buy", "cancel", "mine", "help");
        return List.of();
    }
}
