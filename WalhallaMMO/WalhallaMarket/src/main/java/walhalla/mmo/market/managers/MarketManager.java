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

    private static final int PAGE_SIZE = 10;

    public MarketManager(MarketDatabase db, Plugin plugin, FileConfiguration config, Logger log) {
        this.db = db;
        this.plugin = plugin;
        this.log = log;
        this.maxListingsPerPlayer = config.getInt("market.listings.max_active_per_player", 20);
        long durationMinutes = config.getLong("market.listings.default_duration_minutes", 10080);
        this.listingDurationMs = durationMinutes * 60_000L;
        this.listingFeeFixedWcoin = config.getLong("market.fees.listing_fee_wcoin_fixed", 0L);
        this.saleTaxPercent = config.getDouble("market.fees.sale_tax_percent_wcoin", 0.0);
        Plugin guildPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaGuilds");
        this.guildsPlugin = guildPlugin instanceof WalhallaGuildsPlugin g && g.isEnabled() ? g : null;
    }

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

        PlayerProfile sellerProfile = WalhallaAPI.get().getPlayerData().get(seller);
        if (listingFeeFixedWcoin > 0 && (sellerProfile == null || !sellerProfile.withdrawWcoin(listingFeeFixedWcoin))) {
            future.complete(SellResult.INSUFFICIENT_FUNDS);
            return future;
        }

        ItemStack itemSnapshot = item.clone();
        byte[] data = itemSnapshot.serializeAsBytes();
        String desc = describeItem(itemSnapshot);
        long now = System.currentTimeMillis();

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                synchronized (dbLock) {
                    if (db.countBySeller(seller.getUniqueId()) >= maxListingsPerPlayer) {
                        refundListingFee(seller);
                        future.complete(SellResult.LIMIT_REACHED);
                        return;
                    }

                    int id = db.insertListing(seller.getUniqueId(), seller.getName(),
                        data, desc, priceWcoin, now, now + listingDurationMs);

                    if (id < 0) {
                        refundListingFee(seller);
                        future.complete(SellResult.DB_ERROR);
                        return;
                    }
                }

                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    seller.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
                    future.complete(SellResult.SUCCESS);
                });
            } catch (SQLException e) {
                refundListingFee(seller);
                log.severe("[WalhallaMarket] sell error: " + e.getMessage());
                future.complete(SellResult.DB_ERROR);
            }
        });
        return future;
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
                ItemStack item = ItemStack.deserializeBytes(listing.getItemData());
                if (buyer.getInventory().firstEmpty() == -1) {
                    future.complete(BuyResult.INVENTORY_FULL);
                    return;
                }

                PlayerProfile buyerProfile = WalhallaAPI.get().getPlayerData().get(buyer);
                if (buyerProfile == null || !buyerProfile.withdrawWcoin(listing.getPriceWcoin())) {
                    future.complete(BuyResult.INSUFFICIENT_FUNDS);
                    return;
                }

                // Item delivery is performed only after the listing is atomically claimed.

                double effectiveSaleTax = resolveSellerSaleTaxPercent(listing.getSellerUuid());
                long payout = Math.round(listing.getPriceWcoin() * (1.0 - effectiveSaleTax / 100.0));
                if (false) {
                    Player seller = buyer.getServer().getPlayer(listing.getSellerUuid());
                boolean storePending = true;
                if (seller != null) {
                    PlayerProfile sellerProfile = WalhallaAPI.get().getPlayerData().get(seller);
                    if (sellerProfile != null) {
                        sellerProfile.depositWcoin(payout);
                        seller.sendMessage("§a[Market] §fYour listing §e" + listing.getItemDescription()
                            + " §fsold for §e" + payout + " WCOIN.");
                        storePending = false;
                    }
                }

                final boolean pendingPayout = storePending;
                plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                    try {
                        synchronized (dbLock) {
                            if (pendingPayout) {
                                db.insertPendingPayout(
                                    listing.getSellerUuid(),
                                    payout,
                                    "Market sale #" + listing.getId() + ": " + listing.getItemDescription(),
                                    System.currentTimeMillis()
                                );
                            }
                            db.deleteListing(listingId);
                        }
                        plugin.getServer().getScheduler().runTask(plugin, () -> {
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
                    } catch (SQLException e) {
                        log.severe("[WalhallaMarket] buy finalize error: " + e.getMessage());
                        future.complete(BuyResult.DB_ERROR);
                    }
                });
                }

                plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                    boolean claimed;
                    try {
                        synchronized (dbLock) {
                            claimed = db.claimListingForPurchase(
                                listing.getId(),
                                listing.getSellerUuid(),
                                listing.getCreatedAt(),
                                listing.getExpiresAt()
                            );
                        }
                    } catch (SQLException e) {
                        log.severe("[WalhallaMarket] buy claim error: " + e.getMessage());
                        plugin.getServer().getScheduler().runTask(plugin, () -> {
                            buyerProfile.depositWcoin(listing.getPriceWcoin());
                            future.complete(BuyResult.DB_ERROR);
                        });
                        return;
                    }

                    if (!claimed) {
                        plugin.getServer().getScheduler().runTask(plugin, () -> {
                            buyerProfile.depositWcoin(listing.getPriceWcoin());
                            future.complete(BuyResult.NOT_FOUND);
                        });
                        return;
                    }

                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        buyer.getInventory().addItem(item);

                        Player seller = buyer.getServer().getPlayer(listing.getSellerUuid());
                        boolean storePending = true;
                        if (seller != null) {
                            PlayerProfile sellerProfile = WalhallaAPI.get().getPlayerData().get(seller);
                            if (sellerProfile != null) {
                                sellerProfile.depositWcoin(payout);
                                seller.sendMessage("§a[Market] §fYour listing §e" + listing.getItemDescription()
                                    + " §fsold for §e" + payout + " WCOIN.");
                                storePending = false;
                            }
                        }

                        final boolean pendingPayout = storePending;
                        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                            try {
                                synchronized (dbLock) {
                                    if (pendingPayout) {
                                        db.insertPendingPayout(
                                            listing.getSellerUuid(),
                                            payout,
                                            "Market sale #" + listing.getId() + ": " + listing.getItemDescription(),
                                            System.currentTimeMillis()
                                        );
                                    }
                                }
                                plugin.getServer().getScheduler().runTask(plugin, () -> {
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
                            } catch (SQLException e) {
                                log.severe("[WalhallaMarket] buy finalize error: " + e.getMessage());
                                future.complete(BuyResult.DB_ERROR);
                            }
                        });
                    });
                });
            });
        });
        return future;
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
            if (!listing.getSellerUuid().equals(player.getUniqueId())
                    && !player.hasPermission("walhalla.admin")) {
                future.complete(CancelResult.NOT_OWNER);
                return;
            }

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
                        ItemStack item = ItemStack.deserializeBytes(listing.getItemData());
                        player.getInventory().addItem(item)
                            .values()
                            .forEach(leftover -> player.getWorld().dropItemNaturally(player.getLocation(), leftover));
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
                future.complete(listing == null || listing.isExpired() ? null : listing);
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
                long total = db.sumPendingPayouts(uuid);
                if (total <= 0) return 0L;
                db.deletePendingPayouts(uuid);
                return total;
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
            baseName = meta.getDisplayName();
        }
        return item.getAmount() + "x " + baseName;
    }

    private void refundListingFee(Player seller) {
        if (listingFeeFixedWcoin <= 0) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(seller);
            if (profile != null) {
                profile.depositWcoin(listingFeeFixedWcoin);
            }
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
