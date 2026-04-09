package walhalla.mmo.menu.shop;

public record TierProfile(String id, String displayName, int minTier, int maxTier) {

    public boolean allows(int tier) {
        return tier >= minTier && tier <= maxTier;
    }

    public String rangeLabel() {
        return "T" + minTier + "-T" + maxTier;
    }
}
