package walhalla.mmo.market.gui;

public class MarketBrowseState {
    private int page;
    private MarketCategory category;
    private MarketSortMode sortMode;

    public MarketBrowseState() {
        this.page = 0;
        this.category = MarketCategory.ALL;
        this.sortMode = MarketSortMode.NEWEST;
    }

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = Math.max(0, page);
    }

    public MarketCategory getCategory() {
        return category;
    }

    public void setCategory(MarketCategory category) {
        this.category = category == null ? MarketCategory.ALL : category;
        this.page = 0;
    }

    public MarketSortMode getSortMode() {
        return sortMode;
    }

    public void setSortMode(MarketSortMode sortMode) {
        this.sortMode = sortMode == null ? MarketSortMode.NEWEST : sortMode;
        this.page = 0;
    }
}
