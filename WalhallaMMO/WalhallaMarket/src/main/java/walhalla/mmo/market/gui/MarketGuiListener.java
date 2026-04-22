package walhalla.mmo.market.gui;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.market.managers.MarketManager;
import walhalla.mmo.market.model.MarketListing;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class MarketGuiListener implements Listener {

    private static final String TITLE_MAIN = "§0⚖ Mercado de Walhalla";
    private static final String TITLE_BROWSE = "§0⚖ Mercado — Explorador";
    private static final String TITLE_SELL = "§0⚖ Mercado — Publicar";
    private static final String TITLE_MINE = "§0⚖ Mercado — Mis anuncios";
    private static final String TITLE_BUY_CONFIRM = "§0⚖ Mercado — Confirmar compra";
    private static final String TITLE_CANCEL_CONFIRM = "§0⚖ Mercado — Confirmar retirada";
    private static final String TITLE_MINE_DETAIL = "§0* Mercado - Detalle anuncio";
    private static final int[] LISTING_SLOTS = {10,11,12,13,14,15,16,19,20,21,22,23,24,25,28,29,30,31,32,33,34};
    private static final long MIN_PRICE = 1L;

    private final Plugin plugin;
    private final MarketManager market;
    private final NamespacedKey actionKey;
    private final NamespacedKey listingIdKey;
    private final Map<UUID, MarketBrowseState> browseStates = new HashMap<>();
    private final Map<UUID, Integer> myPages = new HashMap<>();
    private final Map<UUID, Long> sellPrices = new HashMap<>();
    private final Map<UUID, Integer> pendingBuyListing = new HashMap<>();
    private final Map<UUID, Integer> pendingCancelListing = new HashMap<>();

    // Track which GUI each player has open so we don't depend on title strings.
    private final Map<UUID, String> openView = new HashMap<>();

    private void markView(Player player, String view) { openView.put(player.getUniqueId(), view); }
    private String currentView(Player player) { return openView.get(player.getUniqueId()); }

    // Lightweight in-memory cache to avoid re-loading every listing on each page click.
    private volatile java.util.List<MarketListing> cachedListings = java.util.List.of();
    private volatile long cachedListingsAt = 0L;
    private static final long LISTING_CACHE_MS = 3_000L;

    private java.util.concurrent.CompletableFuture<java.util.List<MarketListing>> loadBrowseListings(boolean forceRefresh) {
        long now = System.currentTimeMillis();
        if (!forceRefresh && (now - cachedListingsAt) < LISTING_CACHE_MS) {
            return java.util.concurrent.CompletableFuture.completedFuture(cachedListings);
        }
        return market.getAllActiveListings().thenApply(list -> {
            cachedListings = list;
            cachedListingsAt = System.currentTimeMillis();
            return list;
        });
    }

    public MarketGuiListener(Plugin plugin, MarketManager market) {
        this.plugin = plugin;
        this.market = market;
        this.actionKey = new NamespacedKey(plugin, "market-action");
        this.listingIdKey = new NamespacedKey(plugin, "market-listing-id");
    }

    public void openMain(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, TITLE_MAIN);
        fillFrame(inv);
        inv.setItem(4, simple(Material.NETHER_STAR, "§6§lCasa de Subastas",
            "§7Interfaz principal del mercado.",
            "§8Compra y vende usando WCOIN.",
            "",
            "§7Saldo actual: §e" + getBalance(player) + " WCOIN"));
        inv.setItem(20, action(simple(Material.COMPASS, "§e§lExplorar mercado",
            "§7Ver ofertas activas.",
            "§7Filtrar por categoría.",
            "§7Ordenar como en una subasta moderna.",
            "",
            "§aClick para abrir"), "main-browse"));
        inv.setItem(22, action(simple(Material.GOLD_INGOT, "§6§lPublicar artículo",
            "§7Pon el objeto a vender en tu mano principal.",
            "§7Después ajusta el precio con una interfaz dedicada.",
            "",
            "§7Comisión de publicación: §e" + market.getListingFeeFixedWcoin() + " WCOIN",
            "§7Impuesto de venta: §e" + formatPercent(market.getSaleTaxPercent()) + "%",
            "",
            "§aClick para continuar"), "main-sell"));
        inv.setItem(24, action(simple(Material.CHEST_MINECART, "§e§lMis anuncios",
            "§7Gestiona tus ventas activas.",
            "§7Cancela anuncios y revisa precios.",
            "",
            "§aClick para abrir"), "main-mine"));
        inv.setItem(49, action(simple(Material.BARRIER, "§cCerrar"), "close"));
        markView(player, TITLE_MAIN);
        player.openInventory(inv);
        playOpen(player);
    }

    public void openBrowse(Player player) {
        MarketBrowseState state = browseStates.computeIfAbsent(player.getUniqueId(), _k -> new MarketBrowseState());
        openBrowse(player, state);
    }

    private void openBrowse(Player player, MarketBrowseState state) {
        // Refresh cache only on the explicit browse-refresh action; otherwise reuse.
        loadBrowseListings(false).thenAccept(listings ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                List<MarketListing> filtered = filterListings(listings, state);
                int totalPages = Math.max(1, (int) Math.ceil(filtered.size() / (double) LISTING_SLOTS.length));
                if (state.getPage() >= totalPages) {
                    state.setPage(totalPages - 1);
                }
                int from = state.getPage() * LISTING_SLOTS.length;
                int to = Math.min(filtered.size(), from + LISTING_SLOTS.length);

                Inventory inv = Bukkit.createInventory(null, 54, TITLE_BROWSE);
                fillFrame(inv);
                inv.setItem(2, simple(Material.GOLD_NUGGET, "§6§lSaldo",
                    "§7WCOIN disponible: §e" + getBalance(player)));
                inv.setItem(4, action(simple(state.getCategory().getIcon(), "§e§lCategoría",
                    "§7Actual: §f" + state.getCategory().getDisplay(),
                    "",
                    "§eClick para cambiar"), "browse-category"));
                inv.setItem(6, action(simple(Material.HOPPER, "§e§lOrden",
                    "§7Actual: §f" + state.getSortMode().getDisplay(),
                    "",
                    "§eClick para cambiar"), "browse-sort"));
                inv.setItem(8, action(simple(Material.SUNFLOWER, "§e§lActualizar",
                    "§7Recargar ofertas en tiempo real."), "browse-refresh"));
                inv.setItem(45, action(simple(Material.ARROW, "§7Volver"), "browse-back-main"));
                inv.setItem(47, action(simple(Material.WRITABLE_BOOK, "§6§lPublicar",
                    "§7Poner a la venta el objeto que llevas en la mano."), "browse-open-sell"));
                inv.setItem(49, action(simple(Material.CHEST_MINECART, "§e§lMis anuncios"), "browse-open-mine"));
                inv.setItem(51, action(simple(Material.SPECTRAL_ARROW, "§fPágina anterior",
                    "§7Página actual: §e" + (state.getPage() + 1) + "§7/§e" + totalPages), "browse-prev"));
                inv.setItem(53, action(simple(Material.TIPPED_ARROW, "§fPágina siguiente",
                    "§7Página actual: §e" + (state.getPage() + 1) + "§7/§e" + totalPages), "browse-next"));

                if (filtered.isEmpty()) {
                    inv.setItem(22, simple(Material.BARRIER, "§cSin resultados",
                        "§7No hay ofertas activas para el filtro actual.",
                        "§8Prueba otra categoría o recarga."));
                } else {
                    for (int i = from; i < to; i++) {
                        inv.setItem(LISTING_SLOTS[i - from], listingIcon(filtered.get(i), false));
                    }
                }

                markView(player, TITLE_BROWSE);
                player.openInventory(inv);
                playOpen(player);
            })
        );
    }

    public void openMyListingsFromCommand(Player player) {
        openMyListings(player, 0);
    }

    public void openSell(Player player) {
        long price = Math.max(MIN_PRICE, sellPrices.getOrDefault(player.getUniqueId(), 100L));
        sellPrices.put(player.getUniqueId(), price);
        Inventory inv = Bukkit.createInventory(null, 54, TITLE_SELL);
        fillFrame(inv);
        ItemStack inHand = player.getInventory().getItemInMainHand();
        inv.setItem(4, simple(Material.GOLD_INGOT, "§6§lPublicar artículo",
            "§7Coloca en tu mano principal el objeto que quieres vender.",
            "§7Esta interfaz no mueve nada hasta confirmar.",
            "",
            "§7Saldo actual: §e" + getBalance(player) + " WCOIN",
            "§7Comisión actual: §e" + market.getListingFeeFixedWcoin() + " WCOIN",
            "§7Impuesto al vender: §e" + formatPercent(market.getSaleTaxPercent()) + "%"));
        inv.setItem(20, previewItem(inHand));
        inv.setItem(22, simple(Material.NAME_TAG, "§e§lPrecio actual",
            "§f" + price + " WCOIN",
            "",
            "§8Ajusta el precio con los botones laterales."));
        inv.setItem(28, action(simple(Material.RED_DYE, "§c-1"), "sell-minus-1"));
        inv.setItem(29, action(simple(Material.REDSTONE, "§c-10"), "sell-minus-10"));
        inv.setItem(30, action(simple(Material.REDSTONE_BLOCK, "§c-100"), "sell-minus-100"));
        inv.setItem(31, action(simple(Material.NETHER_BRICK, "§c-1000"), "sell-minus-1000"));
        inv.setItem(33, action(simple(Material.EMERALD, "§a+1"), "sell-plus-1"));
        inv.setItem(34, action(simple(Material.EMERALD_ORE, "§a+10"), "sell-plus-10"));
        inv.setItem(39, action(simple(Material.EMERALD_BLOCK, "§a+100"), "sell-plus-100"));
        inv.setItem(40, action(simple(Material.DIAMOND_BLOCK, "§a+1000"), "sell-plus-1000"));
        inv.setItem(41, action(simple(Material.CLOCK, "§eReiniciar a 100"), "sell-reset"));
        inv.setItem(45, action(simple(Material.ARROW, "§7Volver"), "sell-back-main"));
        inv.setItem(49, action(simple(Material.ANVIL, "§6§lConfirmar publicación",
            "§7Precio final: §e" + price + " WCOIN",
            "",
            "§aClick para publicar"), "sell-confirm"));
        inv.setItem(53, action(simple(Material.SUNFLOWER, "§eActualizar objeto en mano"), "sell-refresh"));
        markView(player, TITLE_SELL);
        player.openInventory(inv);
        playOpen(player);
    }

    private void openMyListings(Player player, int page) {
        myPages.put(player.getUniqueId(), Math.max(0, page));
        market.getMyListings(player.getUniqueId()).thenAccept(listings ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                int totalPages = Math.max(1, (int) Math.ceil(listings.size() / (double) LISTING_SLOTS.length));
                int safePage = Math.max(0, Math.min(page, totalPages - 1));
                myPages.put(player.getUniqueId(), safePage);
                int from = safePage * LISTING_SLOTS.length;
                int to = Math.min(listings.size(), from + LISTING_SLOTS.length);

                Inventory inv = Bukkit.createInventory(null, 54, TITLE_MINE);
                fillFrame(inv);
                inv.setItem(4, simple(Material.CHEST_MINECART, "§6§lMis anuncios",
                    "§7Gestiona tus ventas activas.",
                    "§7Click izquierdo: revisar.",
                    "§7Shift + click izquierdo: retirar anuncio."));
                inv.setItem(45, action(simple(Material.ARROW, "§7Volver"), "mine-back-main"));
                inv.setItem(51, action(simple(Material.SPECTRAL_ARROW, "§fPágina anterior",
                    "§7Página actual: §e" + (safePage + 1) + "§7/§e" + totalPages), "mine-prev"));
                inv.setItem(53, action(simple(Material.TIPPED_ARROW, "§fPágina siguiente",
                    "§7Página actual: §e" + (safePage + 1) + "§7/§e" + totalPages), "mine-next"));

                if (listings.isEmpty()) {
                    inv.setItem(22, simple(Material.BARRIER, "§cNo tienes anuncios activos",
                        "§7Publica algo desde el mercado para verlo aquí."));
                } else {
                    for (int i = from; i < to; i++) {
                        inv.setItem(LISTING_SLOTS[i - from], listingIcon(listings.get(i), true));
                    }
                }

                markView(player, TITLE_MINE);
                player.openInventory(inv);
                playOpen(player);
            })
        );
    }

    private void openBuyConfirm(Player player, int listingId) {
        pendingBuyListing.put(player.getUniqueId(), listingId);
        market.getListing(listingId).thenAccept(listing ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (listing == null || listing.isExpired()) {
                    player.sendMessage("§c[Market] Esa oferta ya no está disponible.");
                    openBrowse(player);
                    return;
                }
                Inventory inv = Bukkit.createInventory(null, 27, TITLE_BUY_CONFIRM);
                fillFrame(inv);
                inv.setItem(11, listingIcon(listing, false));
                inv.setItem(13, simple(Material.GOLD_INGOT, "§6§lResumen de compra",
                    "§7Precio: §e" + listing.getPriceWcoin() + " WCOIN",
                    "§7Vendedor: §f" + listing.getSellerName(),
                    "§7Te queda: §e" + getBalance(player) + " WCOIN",
                    "§7Expira en: §f" + formatRemaining(listing.getExpiresAt())));
                inv.setItem(15, action(simple(Material.LIME_CONCRETE, "§a§lConfirmar compra"), "buy-confirm"));
                inv.setItem(18, action(simple(Material.ARROW, "§7Volver"), "buy-back"));
                inv.setItem(26, action(simple(Material.BARRIER, "§cCerrar"), "close"));
                markView(player, TITLE_BUY_CONFIRM);
                player.openInventory(inv);
                playOpen(player);
            })
        );
    }

    private void openCancelConfirm(Player player, int listingId) {
        pendingCancelListing.put(player.getUniqueId(), listingId);
        market.getListing(listingId).thenAccept(listing ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (listing == null) {
                    player.sendMessage("§c[Market] Ese anuncio ya no existe.");
                    openMyListings(player, myPages.getOrDefault(player.getUniqueId(), 0));
                    return;
                }
                Inventory inv = Bukkit.createInventory(null, 27, TITLE_CANCEL_CONFIRM);
                fillFrame(inv);
                inv.setItem(11, listingIcon(listing, true));
                inv.setItem(13, simple(Material.CHEST, "§6§lRetirar anuncio",
                    "§7ID: §f#" + listing.getId(),
                    "§7Precio: §e" + listing.getPriceWcoin() + " WCOIN",
                    "§7Se devolverá el objeto a tu inventario."));
                inv.setItem(15, action(simple(Material.ORANGE_CONCRETE, "§6§lConfirmar retirada"), "cancel-confirm"));
                inv.setItem(18, action(simple(Material.ARROW, "§7Volver"), "cancel-back"));
                inv.setItem(26, action(simple(Material.BARRIER, "§cCerrar"), "close"));
                markView(player, TITLE_CANCEL_CONFIRM);
                player.openInventory(inv);
                playOpen(player);
            })
        );
    }

    private void openListingDetail(Player player, int listingId) {
        market.getListing(listingId).thenAccept(listing ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (listing == null) {
                    player.sendMessage("§c[Market] Ese anuncio ya no existe.");
                    openMyListings(player, myPages.getOrDefault(player.getUniqueId(), 0));
                    return;
                }
                Inventory inv = Bukkit.createInventory(null, 27, TITLE_MINE_DETAIL);
                fillFrame(inv);
                inv.setItem(11, listingIcon(listing, true));
                inv.setItem(13, simple(Material.WRITABLE_BOOK, "§6§lDetalle de anuncio",
                    "§7ID: §f#" + listing.getId(),
                    "§7Precio: §e" + listing.getPriceWcoin() + " WCOIN",
                    "§7Vendedor: §f" + listing.getSellerName(),
                    "§7Expira en: §f" + formatRemaining(listing.getExpiresAt())));
                inv.setItem(15, actionWithListing(
                    simple(Material.ORANGE_CONCRETE, "§6§lRetirar anuncio"),
                    "detail-open-cancel",
                    listing.getId()
                ));
                inv.setItem(18, action(simple(Material.ARROW, "§7Volver"), "detail-back"));
                inv.setItem(26, action(simple(Material.BARRIER, "§cCerrar"), "close"));
                markView(player, TITLE_MINE_DETAIL);
                player.openInventory(inv);
                playOpen(player);
            })
        );
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        String view = currentView(player);
        if (view == null) return;

        // Cancel every click type immediately — covers DOUBLE_CLICK, NUMBER_KEY,
        // SWAP_OFFHAND, COLLECT_TO_CURSOR, shift-click into market inv, drop key, etc.
        event.setCancelled(true);
        event.setResult(org.bukkit.event.Event.Result.DENY);

        // Explicitly block any click that would move items in/out of the GUI
        // via the bottom (player) inventory, even if the top is a market GUI.
        ClickType click = event.getClick();
        if (click == ClickType.DOUBLE_CLICK
                || click == ClickType.NUMBER_KEY
                || click == ClickType.SWAP_OFFHAND
                || click == ClickType.DROP
                || click == ClickType.CONTROL_DROP
                || click == ClickType.CREATIVE) {
            return;
        }

        // Only process clicks that actually happened in the top (market) inventory.
        if (event.getClickedInventory() == null
                || event.getClickedInventory().getType() == org.bukkit.event.inventory.InventoryType.PLAYER) {
            return;
        }

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) return;
        String action = actionOf(clicked);

        if (TITLE_MAIN.equals(view)) {
            if ("main-browse".equals(action)) {
                openBrowse(player);
            } else if ("main-sell".equals(action)) {
                openSell(player);
            } else if ("main-mine".equals(action)) {
                openMyListings(player, 0);
            } else if ("close".equals(action)) {
                player.closeInventory();
            }
            return;
        }

        if (TITLE_BROWSE.equals(view)) {
            handleBrowseClick(player, clicked, action);
            return;
        }

        if (TITLE_SELL.equals(view)) {
            handleSellClick(player, action);
            return;
        }

        if (TITLE_MINE.equals(view)) {
            handleMineClick(player, clicked, action, event.getClick());
            return;
        }

        if (TITLE_MINE_DETAIL.equals(view)) {
            handleMineDetailClick(player, clicked, action);
            return;
        }

        if (TITLE_BUY_CONFIRM.equals(view)) {
            handleBuyConfirmClick(player, action);
            return;
        }

        if (TITLE_CANCEL_CONFIRM.equals(view)) {
            handleCancelConfirmClick(player, action);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        String title = event.getView().getTitle();
        if (TITLE_BUY_CONFIRM.equals(title)) {
            pendingBuyListing.remove(player.getUniqueId());
        }
        if (TITLE_CANCEL_CONFIRM.equals(title)) {
            pendingCancelListing.remove(player.getUniqueId());
        }
        openView.remove(player.getUniqueId());
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!isMarketTitle(event.getView().getTitle())) return;
        int topSize = event.getView().getTopInventory().getSize();
        // Cancel if drag touches ANY top-inventory slot (the market GUI).
        for (int slot : event.getRawSlots()) {
            if (slot < topSize) {
                event.setCancelled(true);
                event.setResult(org.bukkit.event.Event.Result.DENY);
                return;
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        pendingBuyListing.remove(uuid);
        pendingCancelListing.remove(uuid);
        sellPrices.remove(uuid);
        myPages.remove(uuid);
        browseStates.remove(uuid);
        openView.remove(uuid);
    }

    private void handleBrowseClick(Player player, ItemStack clicked, String action) {
        MarketBrowseState state = browseStates.computeIfAbsent(player.getUniqueId(), _k -> new MarketBrowseState());
        if (action != null) {
            switch (action) {
                case "browse-category" -> {
                    state.setCategory(state.getCategory().next());
                    openBrowse(player, state);
                }
                case "browse-sort" -> {
                    state.setSortMode(state.getSortMode().next());
                    openBrowse(player, state);
                }
                case "browse-refresh" -> {
                    cachedListingsAt = 0L; // force next open to refetch
                    openBrowse(player, state);
                }
                case "browse-prev" -> {
                    state.setPage(state.getPage() - 1);
                    openBrowse(player, state);
                }
                case "browse-next" -> {
                    state.setPage(state.getPage() + 1);
                    openBrowse(player, state);
                }
                case "browse-back-main" -> openMain(player);
                case "browse-open-sell" -> openSell(player);
                case "browse-open-mine" -> openMyListings(player, 0);
                case "close" -> player.closeInventory();
            }
            return;
        }
        Integer listingId = listingIdOf(clicked);
        if (listingId != null) {
            openBuyConfirm(player, listingId);
        }
    }

    private void handleSellClick(Player player, String action) {
        if (action == null) return;
        long price = sellPrices.getOrDefault(player.getUniqueId(), 100L);
        switch (action) {
            case "sell-minus-1" -> price -= 1;
            case "sell-minus-10" -> price -= 10;
            case "sell-minus-100" -> price -= 100;
            case "sell-minus-1000" -> price -= 1000;
            case "sell-plus-1" -> price += 1;
            case "sell-plus-10" -> price += 10;
            case "sell-plus-100" -> price += 100;
            case "sell-plus-1000" -> price += 1000;
            case "sell-reset" -> price = 100;
            case "sell-refresh" -> {
                openSell(player);
                return;
            }
            case "sell-back-main" -> {
                openMain(player);
                return;
            }
            case "sell-confirm" -> {
                confirmSell(player, price);
                return;
            }
            default -> { return; }
        }
        sellPrices.put(player.getUniqueId(), Math.max(MIN_PRICE, price));
        openSell(player);
    }

    private void handleMineClick(Player player, ItemStack clicked, String action, ClickType clickType) {
        int currentPage = myPages.getOrDefault(player.getUniqueId(), 0);
        if (action != null) {
            switch (action) {
                case "mine-prev" -> openMyListings(player, currentPage - 1);
                case "mine-next" -> openMyListings(player, currentPage + 1);
                case "mine-back-main" -> openMain(player);
                case "close" -> player.closeInventory();
            }
            return;
        }
        Integer listingId = listingIdOf(clicked);
        if (listingId == null) return;
        if (clickType.isShiftClick()) {
            openCancelConfirm(player, listingId);
        } else {
            openListingDetail(player, listingId);
        }
    }

    private void handleMineDetailClick(Player player, ItemStack clicked, String action) {
        if (action == null) return;
        switch (action) {
            case "detail-open-cancel" -> {
                Integer listingId = listingIdOf(clicked);
                if (listingId != null) {
                    openCancelConfirm(player, listingId);
                }
            }
            case "detail-back" -> openMyListings(player, myPages.getOrDefault(player.getUniqueId(), 0));
            case "close" -> player.closeInventory();
        }
    }

    private void handleBuyConfirmClick(Player player, String action) {
        if (action == null) return;
        if ("buy-back".equals(action)) {
            openBrowse(player);
            return;
        }
        if ("close".equals(action)) {
            player.closeInventory();
            return;
        }
        if (!"buy-confirm".equals(action)) return;
        Integer listingId = pendingBuyListing.get(player.getUniqueId());
        if (listingId == null) {
            player.sendMessage("§c[Market] No hay compra pendiente.");
            openBrowse(player);
            return;
        }
        market.buy(player, listingId).thenAccept(result ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                switch (result) {
                    case SUCCESS -> {
                        player.sendMessage("§a[Market] Compra completada.");
                        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.2f);
                    }
                    case NOT_FOUND -> player.sendMessage("§c[Market] La oferta ya no existe o ha expirado.");
                    case OWN_LISTING -> player.sendMessage("§c[Market] No puedes comprar tu propio anuncio.");
                    case INSUFFICIENT_FUNDS -> player.sendMessage("§c[Market] No tienes WCOIN suficiente.");
                    case INVENTORY_FULL -> player.sendMessage("§c[Market] Tu inventario está lleno.");
                    case DB_ERROR -> player.sendMessage("§c[Market] Error interno del mercado.");
                }
                openBrowse(player);
            })
        );
    }

    private void handleCancelConfirmClick(Player player, String action) {
        if (action == null) return;
        if ("cancel-back".equals(action)) {
            openMyListings(player, myPages.getOrDefault(player.getUniqueId(), 0));
            return;
        }
        if ("close".equals(action)) {
            player.closeInventory();
            return;
        }
        if (!"cancel-confirm".equals(action)) return;
        Integer listingId = pendingCancelListing.get(player.getUniqueId());
        if (listingId == null) {
            player.sendMessage("§c[Market] No hay retirada pendiente.");
            openMyListings(player, myPages.getOrDefault(player.getUniqueId(), 0));
            return;
        }
        market.cancel(player, listingId).thenAccept(result ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                switch (result) {
                    case SUCCESS -> {
                        player.sendMessage("§a[Market] Anuncio retirado. Objeto devuelto.");
                        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.8f, 1.0f);
                    }
                    case NOT_FOUND -> player.sendMessage("§c[Market] El anuncio ya no existe.");
                    case NOT_OWNER -> player.sendMessage("§c[Market] Ese anuncio no te pertenece.");
                    case DB_ERROR -> player.sendMessage("§c[Market] Error interno del mercado.");
                }
                openMyListings(player, myPages.getOrDefault(player.getUniqueId(), 0));
            })
        );
    }

    private void confirmSell(Player player, long price) {
        ItemStack inHand = player.getInventory().getItemInMainHand();
        if (inHand == null || inHand.getType().isAir()) {
            player.sendMessage("§c[Market] Debes llevar en la mano el objeto que quieres vender.");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f);
            openSell(player);
            return;
        }
        market.sell(player, price).thenAccept(result ->
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                switch (result) {
                    case SUCCESS -> {
                        player.sendMessage("§a[Market] Publicación creada por §e" + price + " WCOIN§a.");
                        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.4f);
                        openMyListings(player, 0);
                    }
                    case HAND_EMPTY -> {
                        player.sendMessage("§c[Market] Tu mano principal está vacía.");
                        openSell(player);
                    }
                    case LIMIT_REACHED -> {
                        player.sendMessage("§c[Market] Ya alcanzaste el límite de anuncios activos.");
                        openMyListings(player, 0);
                    }
                    case INSUFFICIENT_FUNDS -> {
                        player.sendMessage("§c[Market] No tienes WCOIN para pagar la comisión de publicación.");
                        openSell(player);
                    }
                    case DB_ERROR -> {
                        player.sendMessage("§c[Market] Error interno al publicar.");
                        openSell(player);
                    }
                }
            })
        );
    }

    private List<MarketListing> filterListings(List<MarketListing> listings, MarketBrowseState state) {
        List<MarketListing> filtered = new ArrayList<>();
        for (MarketListing listing : listings) {
            if (listing == null || listing.isExpired()) continue;
            ItemStack item = safeItem(listing);
            if (item == null) continue;
            if (state.getCategory().matches(item)) {
                filtered.add(listing);
            }
        }
        Comparator<MarketListing> comparator = state.getSortMode().getComparator();
        filtered.sort(comparator);
        return filtered;
    }

    private ItemStack listingIcon(MarketListing listing, boolean ownerView) {
        ItemStack base = safeItem(listing);
        if (base == null) {
            base = new ItemStack(Material.BARRIER);
        } else {
            base = base.clone();
        }
        ItemMeta meta = base.getItemMeta();
        List<String> lore = new ArrayList<>();
        if (meta != null && meta.hasLore() && meta.getLore() != null) {
            lore.addAll(meta.getLore());
            lore.add("§8");
        }
        lore.add("§8§m────────────────────");
        lore.add("§7ID: §f#" + listing.getId());
        lore.add("§7Precio: §e" + listing.getPriceWcoin() + " WCOIN");
        lore.add("§7Vendedor: §f" + listing.getSellerName());
        lore.add("§7Publicación: §f" + formatRemaining(listing.getExpiresAt()));
        lore.add("");
        if (ownerView) {
            lore.add("§eShift + click §7para retirar el anuncio.");
            lore.add("§7Click normal para revisar la retirada.");
        } else {
            lore.add("§aClick para revisar y comprar.");
        }
        if (meta != null) {
            meta.setLore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            setAction(meta.getPersistentDataContainer(), ownerView ? "mine-listing" : "browse-listing");
            meta.getPersistentDataContainer().set(listingIdKey, PersistentDataType.INTEGER, listing.getId());
            base.setItemMeta(meta);
        }
        return base;
    }

    private ItemStack previewItem(ItemStack inHand) {
        if (inHand == null || inHand.getType().isAir()) {
            return simple(Material.BARRIER, "§c§lSin objeto en mano",
                "§7Pon en tu mano principal lo que quieras vender.",
                "§8Luego pulsa confirmar publicación.");
        }
        ItemStack copy = inHand.clone();
        ItemMeta meta = copy.getItemMeta();
        List<String> lore = new ArrayList<>();
        if (meta != null && meta.hasLore() && meta.getLore() != null) {
            lore.addAll(meta.getLore());
            lore.add("§8");
        }
        lore.add("§8§m────────────────────");
        lore.add("§7Este es el objeto que se publicará.");
        lore.add("§7Cantidad: §f" + copy.getAmount());
        if (meta != null) {
            meta.setLore(lore);
            copy.setItemMeta(meta);
        }
        return copy;
    }

    private ItemStack simple(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.setDisplayName(name);
        if (lore != null && lore.length > 0) {
            meta.setLore(List.of(lore));
        }
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack action(ItemStack item, String action) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        setAction(meta.getPersistentDataContainer(), action);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack actionWithListing(ItemStack item, String action, int listingId) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        setAction(meta.getPersistentDataContainer(), action);
        meta.getPersistentDataContainer().set(listingIdKey, PersistentDataType.INTEGER, listingId);
        item.setItemMeta(meta);
        return item;
    }

    private void setAction(PersistentDataContainer pdc, String action) {
        pdc.set(actionKey, PersistentDataType.STRING, action);
    }

    private String actionOf(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return null;
        return meta.getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
    }

    private Integer listingIdOf(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return null;
        return meta.getPersistentDataContainer().get(listingIdKey, PersistentDataType.INTEGER);
    }

    private void fillFrame(Inventory inv) {
        ItemStack glass = simple(Material.BLACK_STAINED_GLASS_PANE, "§0 ");
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, glass);
        }
    }

    private boolean isMarketTitle(String title) {
        return TITLE_MAIN.equals(title)
            || TITLE_BROWSE.equals(title)
            || TITLE_SELL.equals(title)
            || TITLE_MINE.equals(title)
            || TITLE_MINE_DETAIL.equals(title)
            || TITLE_BUY_CONFIRM.equals(title)
            || TITLE_CANCEL_CONFIRM.equals(title);
    }

    private ItemStack safeItem(MarketListing listing) {
        try {
            return listing.toItemStack();
        } catch (Exception ignored) {
            return null;
        }
    }

    private long getBalance(Player player) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        return profile == null ? 0L : profile.getWcoin();
    }

    private String formatRemaining(long expiresAt) {
        long millis = Math.max(0L, expiresAt - System.currentTimeMillis());
        Duration duration = Duration.ofMillis(millis);
        long days = duration.toDays();
        long hours = duration.minusDays(days).toHours();
        long minutes = duration.minusDays(days).minusHours(hours).toMinutes();
        if (days > 0) return days + "d " + hours + "h";
        if (hours > 0) return hours + "h " + minutes + "m";
        return Math.max(1L, minutes) + "m";
    }

    private String formatPercent(double value) {
        return String.format(Locale.US, "%.1f", value);
    }

    private void playOpen(Player player) {
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.15f);
    }
}