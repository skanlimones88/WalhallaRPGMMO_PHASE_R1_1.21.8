package walhalla.mmo.zones.api;

/**
 * Canonical zone types used by WalhallaZones.
 *
 * INTRAMUROS behaves as a city-core protected area: no PvP, no death penalty,
 * public interaction allowed by listeners, and terrain protected.
 */
public enum ZoneType {

    //                    pvp    optIn  invDrop  durLoss  fameMult  lootMult
    INTRAMUROS(false, false, false, 0.00, 1.0, 1.0),
    SAFE(      false, false, false, 0.00, 1.0, 1.0),
    CONTESTED( false, true,  true,  0.15, 2.4, 1.5),
    DANGEROUS( true,  false, true,  0.30, 3.3, 2.5),
    BLACK(     true,  false, true,  0.45, 4.2, 3.5);

    private final boolean pvpForced;
    private final boolean pvpOptIn;
    private final boolean inventoryDropOnDeath;
    private final double durabilityLossOnDeath;
    private final double fameMultiplier;
    private final double lootMultiplier;

    ZoneType(boolean pvpForced, boolean pvpOptIn, boolean inventoryDropOnDeath,
             double durabilityLossOnDeath, double fameMultiplier, double lootMultiplier) {
        this.pvpForced = pvpForced;
        this.pvpOptIn = pvpOptIn;
        this.inventoryDropOnDeath = inventoryDropOnDeath;
        this.durabilityLossOnDeath = durabilityLossOnDeath;
        this.fameMultiplier = fameMultiplier;
        this.lootMultiplier = lootMultiplier;
    }

    public boolean isPvpForced() { return pvpForced; }
    public boolean isPvpOptIn() { return pvpOptIn; }
    public boolean isInventoryDropOnDeath() { return inventoryDropOnDeath; }
    public double getDurabilityLossOnDeath() { return durabilityLossOnDeath; }
    public double getFameMultiplier() { return fameMultiplier; }
    public double getLootMultiplier() { return lootMultiplier; }
    public boolean isPvpPossible() { return pvpForced || pvpOptIn; }

    /**
     * City-core protection.
     *
     * <p>Only INTRAMUROS is considered "city protected".
     * SAFE is a non-PvP/non-loss region, but not the inner city.</p>
     */
    public boolean isProtectedCityZone() {
        return this == INTRAMUROS;
    }
}
