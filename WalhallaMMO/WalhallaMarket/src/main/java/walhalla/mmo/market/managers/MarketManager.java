package walhalla.mmo.market.managers;

import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.guilds.WalhallaGuildsPlugin;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.integration.IntegrationBus;
import walhalla.mmo.market.model.MarketListing;
import walhalla.mmo.market.persistence.MarketDatabase;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

public class MarketManager {

    private final MarketDatabase db;
    private final Plugin plugin;
    private final Logger log;
    private final int maxListingsPerPlayer;
    private final long listingDurationMs;
    private final long listingFeeFixedWcoin;
    private final double saleTaxPercent;
    private final Object dbLock = new Object();
    private final WalhallaGuildsPlugin guildsPlugin;

    // Keep command output compact; GUI paginates its own slot count.
    public static final int PAGE_SIZE = 10;

    // Per-tier listing fee overrides (canon: listing_fee_by_tier).
    private final java.util.Map<String, Long> listingFeeByTier = new java.util.HashMap<>();
    private double saleTaxPercentWcraft;

    public MarketManager(MarketDatabase db, Plugin plugin, FileConfiguration config, Logger log) {
        this.db = db;
        this.plugin = plugin;
        this.log = log;
        this.maxListingsPerPlayer = config.getInt("market.listings.max_active_per_player", 20);
        long durationMinutes = config.getLong("market.listings.default_duration_minutes", 10080);
        this.listingDurationMs = durationMinutes * 60_000L;
        this.listingFeeFixedWcoin = config.getLong("market.fees.listing_fee_wcoin_fixed", 0L);
        this.saleTaxPercent = config.getDouble("market.fees.sale_tax_percent_wcoin", 0.0);

        // Load per-tier listing fee overrides (canon: listing_fee_by_tier).
        var feeByTierSection = config.getConfigurationSection("market.fees.listing_fee_by_tier");
        if (feeByTierSection != null) {
            for (String key : feeByTierSection.getKeys(false)) {
                try {
                    this.listingFeeByTier.put(key.toUpperCase(java.util.Locale.ROOT),
                        feeByTierSection.getLong(key));
                } catch (Exception ignored) { /* malformed entry */ }
            }
        }
        // WCRAFT tax is canon-declared but not yet wired to listings (WCOIN-only today).
        // Load it so admin config is honored if/when WCRAFT listings are enabled.
        this.saleTaxPercentWcraft = config.getDouble("market.fees.sale_tax_percent_wcraft", 0.0);

        Plugin guildPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaGuilds");
        this.guildsPlugin = guildPlugin instanceof WalhallaGuildsPlugin g && g.isEnabled() ? g : null;
    }

    /** Returns the tier-resolved listing fee, falling back to the fixed fee. */
    public long getListingFeeForTier(String tier) {
        if (tier == null) return listingFeeFixedWcoin;
        Long v = listingFeeByTier.get(tier.toUpperCase(java.util.Locale.ROOT));
        return v != null ? v : listingFeeFixedWcoin;
    }

    public double getSaleTaxPercentWcraft() { return saleTaxPercentWcraft; }

    public enum SellResult { SUCCESS, HAND_EMPTY, LIMIT_REACHED, INSUFFICIENT_FUNDS, DB_ERROR }
    public enum BuyResult  { SUCCESS, NOT_FOUND, OWN_LISTING, INSUFFICIENT_FUNDS, INVENTORY_FULL, DB_ERROR }
    public enum CancelResult { SUCCESS, NOT_FOUND, NOT_OWNER, DB_ERROR }

    public CompletableFuture<SellResult> sell(Player seller, long priceWcoin) {
        CompletableFuture<SellResult> future = new CompletableFuture<>();
        ItemStack item = seller.getInventory().getItemInMainHand();
        if (item == null || item.getType().isAir()) {
            future.complete(SellResult.HAND_EMPTY);
            return future;
        }

        if (priceWcoin <= 0 || priceWcoin > MarketDatabase.MAX_PRICE_WCOIN) {
            future.complete(SellResult.DB_ERROR);
            return future;
        }

        PlayerProfile sellerProfile = WalhallaAPI.get().getPlayerData().get(seller);
        if (listingFeeFixedWcoin > 0 && (sellerProfile == null || !sellerProfile.withdrawWcoin(listingFeeFixedWcoin))) {
            future.complete(SellResult.INSUFFICIENT_FUNDS);
            return future;
        }

        // CRITICAL: remove item synchronously BEFORE any async work to prevent dupes.
        ItemStack itemSnapshot = item.clone();
        seller.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
        seller.updateInventory();

        final byte[] data;
        try {
            data = itemSnapshot.serializeAsBytes();
        } catch (Throwable t) {
            // Serialization failed: restore item + refund fee.
            restoreItem(seller, itemSnapshot);
            refundListingFee(seller);
            log.severe("[WalhallaMarket] sell serialize error: " + t.getMessage());
            future.complete(SellResult.DB_ERROR);
            return future;
        }
        final String desc = describeItem(itemSnapshot);
        final long now = System.currentTimeMillis();
        final UUID sellerUuid = seller.getUniqueId();
        final String sellerName = seller.getName();

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                int id;
                synchronized (dbLock) {
                    if (db.countBySeller(sellerUuid) >= maxListingsPerPlayer) {
                        plugin.getServer().getScheduler().runTask(plugin, () -> {
                            restoreItem(seller, itemSnapshot);
                            refundListingFee(seller);
                            future.complete(SellResult.LIMIT_REACHED);
                        });
                        return;
                    }
                    id = db.insertListing(sellerUuid, sellerName,
                        data, desc, priceWcoin, now, now + listingDurationMs);
                }

                if (id < 0) {
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        restoreItem(seller, itemSnapshot);
                        refundListingFee(seller);
                        future.complete(SellResult.DB_ERROR);
                    });
                    return;
                }
                future.complete(SellResult.SUCCESS);
            } catch (SQLException e) {
                log.severe("[WalhallaMarket] sell error: " + e.getMessage());
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    restoreItem(seller, itemSnapshot);
                    refundListingFee(seller);
                    future.complete(SellResult.DB_ERROR);
                });
            }
        });
        return future;
    }

    private void restoreItem(Player seller, ItemStack item) {
        if (item == null) return;
        if (!seller.isOnline()) {
            // Player logged out during async op — drop at their last location if available.
            if (seller.getLocation() != null && seller.getWorld() != null) {
                seller.getWorld().dropItemNaturally(seller.getLocation(), item);
            } else {
                // Last resort: queue a pending "lost item" restore. For now log it.
                log.warning("[WalhallaMarket] Seller " + seller.getUniqueId()
                    + " offline during sell rollback; item lost: " + item);
            }
            return;
        }
        var leftover = seller.getInventory().addItem(item);
        leftover.values().forEach(rem ->
            seller.getWorld().dropItemNaturally(seller.getLocation(), rem));
    }

    public CompletableFuture<BuyResult> buy(Player buyer, int listingId) {
        CompletableFuture<BuyResult> future = new CompletableFuture<>();

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            MarketListing listing;
            try {
                synchronized (dbLock) {
                    listing = db.getById(listingId);
                }
            } catch (SQLException e) {
                log.severe("[WalhallaMarket] buy lookup error: " + e.getMessage());
                future.complete(BuyResult.DB_ERROR);
                return;
            }

            if (listing == null || listing.isExpired()) {
                future.complete(BuyResult.NOT_FOUND);
                return;
            }
            if (listing.getSellerUuid().equals(buyer.getUniqueId())) {
                future.complete(BuyResult.OWN_LISTING);
                return;
            }

            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!buyer.isOnline()) {
                    future.complete(BuyResult.DB_ERROR);
                    return;
                }
                ItemStack item;
                try {
                    item = ItemStack.deserializeBytes(listing.getItemData());
                } catch (Throwable t) {
                    log.severe("[WalhallaMarket] corrupted listing " + listing.getId() + ": " + t.getMessage());
                    future.complete(BuyResult.DB_ERROR);
                    return;
                }
                if (buyer.getInventory().firstEmpty() == -1) {
                    future.complete(BuyResult.INVENTORY_FULL);
                    return;
                }

                PlayerProfile buyerProfile = WalhallaAPI.get().getPlayerData().get(buyer);
                if (buyerProfile == null || !buyerProfile.withdrawWcoin(listing.getPriceWcoin())) {
                    future.complete(BuyResult.INSUFFICIENT_FUNDS);
                    return;
                }

                double effectiveSaleTax = resolveSellerSaleTaxPercent(listing.getSellerUuid());
                long payout = Math.round(listing.getPriceWcoin() * (1.0 - effectiveSaleTax / 100.0));
                Player onlineSeller = plugin.getServer().getPlayer(listing.getSellerUuid());
                PlayerProfile onlineSellerProfile = (onlineSeller != null && onlineSeller.isOnline())
                    ? WalhallaAPI.get().getPlayerData().get(onlineSeller)
                    : null;
                // If seller is offline OR we can't resolve profile, persist payout via DB.
                boolean queuePendingPayout = (onlineSellerProfile == null);

                plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                    boolean claimed;
                    try {
                        synchronized (dbLock) {
                            if (queuePendingPayout) {
                                claimed = db.claimListingForPurchaseAndQueuePayout(
                                    listing.getId(),
                                    listing.getSellerUuid(),
                                    listing.getCreatedAt(),
                                    listing.getExpiresAt(),
                                    payout,
                                    "Market sale #" + listing.getId() + ": " + listing.getItemDescription(),
                                    System.currentTimeMillis()
                                );
                            } else {
                                claimed = db.claimListingForPurchase(
                                    listing.getId(),
                                    listing.getSellerUuid(),
                                    listing.getCreatedAt(),
                                    listing.getExpiresAt()
                                );
                            }
                        }
                    } catch (SQLException e) {
                        log.severe("[WalhallaMarket] buy claim error: " + e.getMessage());
                        refundBuyerWcoin(buyer, listing.getPriceWcoin(),
                            "Market purchase rollback #" + listing.getId());
                        future.complete(BuyResult.DB_ERROR);
                        return;
                    }

                    if (!claimed) {
                        refundBuyerWcoin(buyer, listing.getPriceWcoin(),
                            "Market purchase rollback #" + listing.getId());
                        future.complete(BuyResult.NOT_FOUND);
                        return;
                    }

                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        var leftover = buyer.getInventory().addItem(item);
                        if (!leftover.isEmpty()) {
                            // Inventory filled between check and deposit — drop safely to avoid dupe/loss.
                            leftover.values().forEach(rem ->
                                buyer.getWorld().dropItemNaturally(buyer.getLocation(), rem));
                            buyer.sendMessage("§e[Market] Inventario lleno: parte del pedido cayó al suelo.");
                        }

                        if (!queuePendingPayout && onlineSeller != null && onlineSeller.isOnline()
                                && onlineSellerProfile != null) {
                            onlineSellerProfile.depositWcoin(payout);
                            onlineSeller.sendMessage("§a[Market] §fYour listing §e" + listing.getItemDescription()
                                + " §fsold for §e" + payout + " WCOIN.");
                        }
                        // If seller went offline between claim decision and deposit, payout may be lost.
                        // Queue it defensively if we didn't already queue it in the claim transaction.
                        else if (!queuePendingPayout) {
                            plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                                try {
                                    synchronized (dbLock) {
                                        db.insertPendingPayout(listing.getSellerUuid(), payout,
                                            "Market sale #" + listing.getId() + ": " + listing.getItemDescription(),
                                            System.currentTimeMillis());
                                    }
                                } catch (SQLException e) {
                                    log.severe("[WalhallaMarket] fallback payout queue failed: " + e.getMessage());
                                }
                            });
                        }

                        int earned = (int) Math.min(Integer.MAX_VALUE, payout);
                        IntegrationBus.fireQuestProgress(
                            listing.getSellerUuid(),
                            "EARN_WCOIN",
                            "any",
                            earned
                        );
                        IntegrationBus.fireDailyObjectiveIncrement(
                            listing.getSellerUuid(),
                            "SELL_MARKET",
                            1
                        );
                        future.complete(BuyResult.SUCCESS);
                    });
                });
            });
        });
        return future;
    }

    /**
     * Safely refund wcoin to a buyer whether they are online or offline.
     * If offline, the refund is persisted via the pending_payouts queue so
     * it is picked up on next login by the PendingPayoutProvider.
     */
    private void refundBuyerWcoin(Player buyer, long amount, String reason) {
        if (amount <= 0) return;
        if (buyer != null && buyer.isOnline()) {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (buyer.isOnline()) {
                    PlayerProfile p = WalhallaAPI.get().getPlayerData().get(buyer);
                    if (p != null) {
                        p.depositWcoin(amount);
                        return;
                    }
                }
                // Fall through to queue if the profile slipped away.
                queuePendingRefund(buyer.getUniqueId(), amount, reason);
            });
            return;
        }
        // Offline path.
        UUID uuid = buyer != null ? buyer.getUniqueId() : null;
        if (uuid != null) {
            queuePendingRefund(uuid, amount, reason);
        }
    }

    private void queuePendingRefund(UUID uuid, long amount, String reason) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                synchronized (dbLock) {
                    db.insertPendingPayout(uuid, amount, reason, System.currentTimeMillis());
                }
            } catch (SQLException e) {
                log.severe("[WalhallaMarket] pending refund queue failed for " + uuid + ": " + e.getMessage());
            }
        });
    }

    public CompletableFuture<CancelResult> cancel(Player player, int listingId) {
        CompletableFuture<CancelResult> future = new CompletableFuture<>();

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            MarketListing listing;
            try {
                synchronized (dbLock) {
                    listing = db.getById(listingId);
                }
            } catch (SQLException e) {
                log.severe("[WalhallaMarket] cancel lookup error: " + e.getMessage());
                future.complete(CancelResult.DB_ERROR);
                return;
            }
            if (listing == null) {
                future.complete(CancelResult.NOT_FOUND);
                return;
            }
            boolean isOwner = listing.getSellerUuid().equals(player.getUniqueId());
            boolean isAdmin = player.hasPermission("walhalla.admin");
            if (!isOwner && !isAdmin) {
                future.complete(CancelResult.NOT_OWNER);
                return;
            }
            final boolean adminOverride = !isOwner && isAdmin;

            plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    boolean claimed;
                    synchronized (dbLock) {
                        claimed = db.claimListingForCancel(
                            listing.getId(),
                            listing.getSellerUuid(),
                            listing.getCreatedAt(),
                            listing.getExpiresAt()
                        );
                    }
                    if (!claimed) {
                        future.complete(CancelResult.NOT_FOUND);
                        return;
                    }

                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        ItemStack item;
                        try {
                            item = ItemStack.deserializeBytes(listing.getItemData());
                        } catch (Throwable t) {
                            log.severe("[WalhallaMarket] cancel corrupt item for listing "
                                + listing.getId() + ": " + t.getMessage());
                            future.complete(CancelResult.DB_ERROR);
                            return;
                        }

                        // Determine real recipient: always the original seller, unless admin
                        // explicitly wants to confiscate (we default to returning to seller).
                        Player realSeller = plugin.getServer().getPlayer(listing.getSellerUuid());
                        if (realSeller != null && realSeller.isOnline()) {
                            var leftover = realSeller.getInventory().addItem(item);
                            leftover.values().forEach(rem ->
                                realSeller.getWorld().dropItemNaturally(realSeller.getLocation(), rem));
                            if (adminOverride) {
                                realSeller.sendMessage("§e[Market] Un admin retiró tu anuncio #"
                                    + listing.getId() + " y te devolvió el objeto.");
                                player.sendMessage("§a[Market] Anuncio admin-cancelado. Objeto devuelto al vendedor en línea.");
                            }
                        } else if (!adminOverride) {
                            // Normal owner cancel — seller is the player.
                            var leftover = player.getInventory().addItem(item);
                            leftover.values().forEach(rem ->
                                player.getWorld().dropItemNaturally(player.getLocation(), rem));
                        } else {
                            // Admin cancel, seller offline — drop item at admin location and notify.
                            // TODO: introduce a pending_items table for offline returns.
                            player.getWorld().dropItemNaturally(player.getLocation(), item);
                            player.sendMessage("§e[Market] Vendedor offline: objeto devuelto en tu posición. "
                                + "Entrega manualmente a " + listing.getSellerName() + ".");
                            log.warning("[WalhallaMarket] Admin " + player.getName()
                                + " cancelled offline listing #" + listing.getId()
                                + " for " + listing.getSellerName() + " — items dropped at admin.");
                        }
                        future.complete(CancelResult.SUCCESS);
                    });
                } catch (SQLException e) {
                    log.severe("[WalhallaMarket] cancel delete error: " + e.getMessage());
                    future.complete(CancelResult.DB_ERROR);
                }
            });
        });
        return future;
    }

    public CompletableFuture<List<MarketListing>> getPage(int page) {
        CompletableFuture<List<MarketListing>> future = new CompletableFuture<>();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                List<MarketListing> listings;
                synchronized (dbLock) {
                    listings = db.getListings(Math.max(1, page), PAGE_SIZE);
                }
                future.complete(listings);
            } catch (SQLException e) {
                log.severe("[WalhallaMarket] list error: " + e.getMessage());
                future.complete(List.of());
            }
        });
        return future;
    }

    // GUI-friendly paged fetch (matches MarketGuiListener.LISTING_SLOTS.length).
    public CompletableFuture<List<MarketListing>> getPageFiltered(int page, int perPage) {
        CompletableFuture<List<MarketListing>> future = new CompletableFuture<>();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                List<MarketListing> listings;
                synchronized (dbLock) {
                    listings = db.getListings(Math.max(1, page), Math.max(1, perPage));
                }
                future.complete(listings);
            } catch (SQLException e) {
                log.severe("[WalhallaMarket] paged list error: " + e.getMessage());
                future.complete(List.of());
            }
        });
        return future;
    }

    public CompletableFuture<List<MarketListing>> getAllActiveListings() {
        CompletableFuture<List<MarketListing>> future = new CompletableFuture<>();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                List<MarketListing> listings;
                synchronized (dbLock) {
                    listings = db.getAllActiveListings();
                }
                future.complete(listings);
            } catch (SQLException e) {
                log.severe("[WalhallaMarket] active listings error: " + e.getMessage());
                future.complete(List.of());
            }
        });
        return future;
    }

    public CompletableFuture<MarketListing> getListing(int listingId) {
        CompletableFuture<MarketListing> future = new CompletableFuture<>();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                MarketListing listing;
                synchronized (dbLock) {
                    listing = db.getById(listingId);
                }
                // Return null only for missing; expired listings are still returned
                // so callers can show a precise "expired" message.
                future.complete(listing);
            } catch (SQLException e) {
                log.severe("[WalhallaMarket] get listing error: " + e.getMessage());
                future.complete(null);
            }
        });
        return future;
    }

    public CompletableFuture<List<MarketListing>> getMyListings(UUID seller) {
        CompletableFuture<List<MarketListing>> future = new CompletableFuture<>();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                List<MarketListing> listings;
                synchronized (dbLock) {
                    listings = db.getBySeller(seller);
                }
                future.complete(listings);
            } catch (SQLException e) {
                log.severe("[WalhallaMarket] mylistings error: " + e.getMessage());
                future.complete(List.of());
            }
        });
        return future;
    }

    public void purgeExpired() {
        try {
            synchronized (dbLock) {
                db.deleteExpired();
            }
        }
        catch (SQLException e) { log.warning("[WalhallaMarket] purge error: " + e.getMessage()); }
    }

    public long claimPendingPayouts(UUID uuid) {
        try {
            synchronized (dbLock) {
                return db.claimPendingPayouts(uuid);
            }
        } catch (SQLException e) {
            String msg = e.getMessage() == null ? "" : e.getMessage().toLowerCase();
            if (!msg.contains("no such table")) {
                log.warning("[WalhallaMarket] claim pending payout error for " + uuid + ": " + e.getMessage());
            }
            return 0L;
        }
    }

    public int getPageSize() { return PAGE_SIZE; }
    public long getListingFeeFixedWcoin() { return listingFeeFixedWcoin; }
    public double getSaleTaxPercent() { return saleTaxPercent; }

    private String describeItem(ItemStack item) {
        String baseName = item.getType().name().toLowerCase().replace('_', ' ');
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            String dn = meta.getDisplayName();
            if (dn != null && !dn.isBlank()) {
                // Strip legacy color codes so DB/quest text stays clean.
                baseName = dn.replaceAll("(?i)§[0-9a-fk-or]", "").trim();
                if (baseName.isEmpty()) {
                    baseName = item.getType().name().toLowerCase().replace('_', ' ');
                }
            }
        }
        return item.getAmount() + "x " + baseName;
    }

    private void refundListingFee(Player seller) {
        if (listingFeeFixedWcoin <= 0) return;
        final UUID uuid = seller.getUniqueId();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (seller.isOnline()) {
                PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(seller);
                if (profile != null) {
                    profile.depositWcoin(listingFeeFixedWcoin);
                    return;
                }
            }
            // Offline or profile gone: queue pending payout for next login.
            plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    synchronized (dbLock) {
                        db.insertPendingPayout(uuid, listingFeeFixedWcoin,
                            "Market listing-fee refund", System.currentTimeMillis());
                    }
                } catch (SQLException e) {
                    log.severe("[WalhallaMarket] refund listing fee queue failed for " + uuid + ": " + e.getMessage());
                }
            });
        });
    }

    private double resolveSellerSaleTaxPercent(UUID sellerUuid) {
        if (guildsPlugin == null) {
            return saleTaxPercent;
        }
        var territoryManager = guildsPlugin.getTerritoryManager();
        if (territoryManager == null) {
            return saleTaxPercent;
        }
        int reductionBps = territoryManager.getMarketTaxReductionBps(sellerUuid);
        double reduced = saleTaxPercent - (reductionBps / 100.0D);
        return Math.max(0.0D, reduced);
    }
}