package walhalla.mmo.market.model;

import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/**
 * A single player market listing.
 */
public class MarketListing {

    private final int id;
    private final UUID sellerUuid;
    private final String sellerName;
    private final byte[] itemData;
    private final String itemDescription;
    private final long priceWcoin;
    private final long createdAt;
    private final long expiresAt;

    public MarketListing(int id, UUID sellerUuid, String sellerName,
                         byte[] itemData, String itemDescription,
                         long priceWcoin, long createdAt, long expiresAt) {
        this.id = id;
        this.sellerUuid = sellerUuid;
        this.sellerName = sellerName;
        this.itemData = itemData;
        this.itemDescription = itemDescription;
        this.priceWcoin = priceWcoin;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public int getId() { return id; }
    public UUID getSellerUuid() { return sellerUuid; }
    public String getSellerName() { return sellerName; }
    public byte[] getItemData() { return itemData; }
    public String getItemDescription() { return itemDescription; }
    public long getPriceWcoin() { return priceWcoin; }
    public long getCreatedAt() { return createdAt; }
    public long getExpiresAt() { return expiresAt; }
    public boolean isExpired() { return System.currentTimeMillis() > expiresAt; }

    public ItemStack toItemStack() {
        return ItemStack.deserializeBytes(itemData);
    }
}
