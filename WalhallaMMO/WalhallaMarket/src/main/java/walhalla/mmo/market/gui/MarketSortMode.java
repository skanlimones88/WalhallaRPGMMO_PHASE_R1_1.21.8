package walhalla.mmo.market.gui;

import walhalla.mmo.market.model.MarketListing;

import java.util.Comparator;

public enum MarketSortMode {
    NEWEST("Más recientes", (a, b) -> Long.compare(b.getCreatedAt(), a.getCreatedAt())),
    CHEAPEST("Más baratos", (a, b) -> {
        int byPrice = Long.compare(a.getPriceWcoin(), b.getPriceWcoin());
        return byPrice != 0 ? byPrice : Long.compare(b.getCreatedAt(), a.getCreatedAt());
    }),
    MOST_EXPENSIVE("Más caros", (a, b) -> {
        int byPrice = Long.compare(b.getPriceWcoin(), a.getPriceWcoin());
        return byPrice != 0 ? byPrice : Long.compare(b.getCreatedAt(), a.getCreatedAt());
    }),
    ENDING_SOON("Expiran antes", (a, b) -> {
        long now = System.currentTimeMillis();
        long aRem = Math.max(0L, a.getExpiresAt() - now);
        long bRem = Math.max(0L, b.getExpiresAt() - now);
        int cmp = Long.compare(aRem, bRem);
        if (cmp != 0) return cmp;
        return Long.compare(b.getCreatedAt(), a.getCreatedAt());
    });

    private final String display;
    private final Comparator<MarketListing> comparator;

    MarketSortMode(String display, Comparator<MarketListing> comparator) {
        this.display = display;
        this.comparator = comparator;
    }

    public String getDisplay() {
        return display;
    }

    public Comparator<MarketListing> getComparator() {
        return comparator;
    }

    public MarketSortMode next() {
        MarketSortMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }
}