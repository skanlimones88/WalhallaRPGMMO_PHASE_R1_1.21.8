package walhalla.mmo.menu.shop;

import org.bukkit.inventory.ItemStack;

public record BlacksmithSaleQuote(
    boolean sellable,
    String reason,
    long totalWcoin,
    int totalItems,
    int matchedStacks,
    ItemStack exampleItem,
    String description
) {
    public static BlacksmithSaleQuote notSellable(String reason) {
        return new BlacksmithSaleQuote(false, reason, 0L, 0, 0, null, reason);
    }
}
