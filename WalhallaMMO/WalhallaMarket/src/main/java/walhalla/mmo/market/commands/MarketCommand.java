package walhalla.mmo.market.commands;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.core.api.i18n.GameplayI18n;
import walhalla.mmo.market.gui.MarketGuiListener;
import walhalla.mmo.market.managers.MarketManager;
import walhalla.mmo.market.model.MarketListing;

import java.util.List;
import java.util.Locale;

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
        if (!(sender instanceof Player player)) {
            sender.sendMessage(GameplayI18n.text(sender, "common.player_only"));
            return true;
        }

        if (args.length == 0) {
            gui.openMain(player);
            return true;
        }

        return switch (args[0].toLowerCase(Locale.ROOT)) {
            case "open", "gui", "browse" -> {
                gui.openBrowse(player);
                yield true;
            }
            case "sellgui", "sellmenu" -> {
                gui.openSell(player);
                yield true;
            }
            case "minegui", "mygui" -> {
                gui.openMyListingsFromCommand(player);
                yield true;
            }
            case "help" -> {
                sendHelp(player);
                yield true;
            }
            case "sell" -> cmdSell(player, args);
            case "list" -> cmdList(player, args);
            case "buy" -> cmdBuy(player, args);
            case "cancel" -> cmdCancel(player, args);
            case "mine" -> cmdMine(player);
            default -> {
                sendHelp(player);
                yield true;
            }
        };
    }

    private static final long MAX_PRICE = 1_000_000_000L;

    private boolean cmdSell(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(m(player, "market.usage.sell"));
            return true;
        }
        long price;
        try {
            price = Long.parseLong(args[1]);
        } catch (NumberFormatException e) {
            player.sendMessage(m(player, "market.error.price_number"));
            return true;
        }
        if (price <= 0) {
            player.sendMessage(m(player, "market.error.price_positive"));
            return true;
        }
        if (price > MAX_PRICE) {
            player.sendMessage(m(player, "market.error.price_too_high", MAX_PRICE));
            return true;
        }

        market.sell(player, price).thenAccept(result ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                switch (result) {
                    case SUCCESS -> player.sendMessage(m(player, "market.sell.success", price));
                    case HAND_EMPTY -> player.sendMessage(m(player, "market.sell.hand_empty"));
                    case LIMIT_REACHED -> player.sendMessage(m(player, "market.sell.limit_reached"));
                    case INSUFFICIENT_FUNDS -> player.sendMessage(m(player, "market.sell.insufficient_funds"));
                    case DB_ERROR -> player.sendMessage(m(player, "market.error.internal_retry"));
                }
            })
        );
        return true;
    }

    private boolean cmdList(Player player, String[] args) {
        int page = 1;
        if (args.length >= 2) {
            try {
                page = Integer.parseInt(args[1]);
            } catch (NumberFormatException ignored) {
                // Keep default page.
            }
        }
        final int currentPage = page;

        market.getPage(currentPage).thenAccept(listings ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (listings.isEmpty()) {
                    player.sendMessage(m(player, "market.list.empty", currentPage));
                    return;
                }

                player.sendMessage(m(player, "market.list.header", currentPage));
                for (MarketListing listing : listings) {
                    player.sendMessage(
                        m(
                            player,
                            "market.list.line",
                            listing.getId(),
                            listing.getItemDescription(),
                            listing.getPriceWcoin(),
                            listing.getSellerName()
                        )
                    );
                }
                player.sendMessage(m(player, "market.list.hint_next", (currentPage + 1)));
            })
        );
        return true;
    }

    private boolean cmdBuy(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(m(player, "market.usage.buy"));
            return true;
        }
        int id;
        try {
            id = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            player.sendMessage(m(player, "market.error.id_number"));
            return true;
        }

        market.buy(player, id).thenAccept(result ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                switch (result) {
                    case SUCCESS -> player.sendMessage(m(player, "market.buy.success"));
                    case NOT_FOUND -> player.sendMessage(m(player, "market.buy.not_found"));
                    case OWN_LISTING -> player.sendMessage(m(player, "market.buy.own_listing"));
                    case INSUFFICIENT_FUNDS -> player.sendMessage(m(player, "market.buy.insufficient_funds"));
                    case INVENTORY_FULL -> player.sendMessage(m(player, "market.buy.inventory_full"));
                    case DB_ERROR -> player.sendMessage(m(player, "market.error.internal"));
                }
            })
        );
        return true;
    }

    private boolean cmdCancel(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(m(player, "market.usage.cancel"));
            return true;
        }
        int id;
        try {
            id = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            player.sendMessage(m(player, "market.error.id_number"));
            return true;
        }

        market.cancel(player, id).thenAccept(result ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                switch (result) {
                    case SUCCESS -> player.sendMessage(m(player, "market.cancel.success"));
                    case NOT_FOUND -> player.sendMessage(m(player, "market.cancel.not_found"));
                    case NOT_OWNER -> player.sendMessage(m(player, "market.cancel.not_owner"));
                    case DB_ERROR -> player.sendMessage(m(player, "market.error.internal"));
                }
            })
        );
        return true;
    }

    private boolean cmdMine(Player player) {
        market.getMyListings(player.getUniqueId()).thenAccept(mine ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (mine.isEmpty()) {
                    player.sendMessage(m(player, "market.mine.empty"));
                    return;
                }
                player.sendMessage(m(player, "market.mine.header"));
                for (MarketListing listing : mine) {
                    player.sendMessage(m(player, "market.mine.line", listing.getId(), listing.getItemDescription(), listing.getPriceWcoin()));
                }
            })
        );
        return true;
    }

    private void sendHelp(Player player) {
        player.sendMessage(m(player, "market.help.open"));
        player.sendMessage(m(player, "market.help.open_visual"));
        player.sendMessage(m(player, "market.help.sellgui"));
        player.sendMessage(m(player, "market.help.minegui"));
        player.sendMessage(m(player, "market.help.legacy"));
        player.sendMessage(m(player, "market.help.sell"));
        player.sendMessage(m(player, "market.help.list"));
        player.sendMessage(m(player, "market.help.buy"));
        player.sendMessage(m(player, "market.help.cancel"));
        player.sendMessage(m(player, "market.help.mine"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) {
            return List.of("open", "gui", "browse", "sellgui", "minegui", "sell", "list", "buy", "cancel", "mine", "help");
        }
        return List.of();
    }

    private String m(Player player, String key, Object... args) {
        return GameplayI18n.text(player, key, args);
    }
}