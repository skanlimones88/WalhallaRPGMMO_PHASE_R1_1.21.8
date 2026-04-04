package walhalla.mmo.menu.shop;

import org.bukkit.inventory.ItemStack;

public record HerbalistSaleQuote(
    boolean sellable,
    String reason,
    long totalWcoin,
    int totalItems,
    int totalStacks,
    ItemStack exampleItem,
    String description
) {
    public static HerbalistSaleQuote notSellable(String reason) {
        return new HerbalistSaleQuote(false, reason, 0L, 0, 0, null, reason);
    }
}
