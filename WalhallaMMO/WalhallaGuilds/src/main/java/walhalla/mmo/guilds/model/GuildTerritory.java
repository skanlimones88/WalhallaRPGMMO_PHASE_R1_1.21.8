package walhalla.mmo.guilds.model;

/**
 * A conquerable territory in a Black zone.
 * Prime Time: 1h window per day when the territory can be attacked.
 */
public class GuildTerritory {

    private final String id;
    private final String displayName;
    /** Guild ID that owns this territory, or -1 if unclaimed. */
    private int ownerGuildId;
    /** Prime Time start hour (0-23, server time). -1 = not set. */
    private int primeTimeHour;
    /** Prime Time duration in minutes (default 60). */
    private int primeTimeDurationMin;

    private static final int DEFAULT_DURATION = 60;

    public GuildTerritory(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
        this.ownerGuildId = -1;
        this.primeTimeHour = -1;
        this.primeTimeDurationMin = DEFAULT_DURATION;
    }

    public boolean isClaimed() { return ownerGuildId >= 0; }

    /**
     * Returns true if the territory is currently in Prime Time
     * (i.e., it can be attacked right now).
     */
    public boolean isInPrimeTime() {
        if (primeTimeHour < 0) return false;
        int currentHour = java.time.LocalTime.now().getHour();
        int end = (primeTimeHour + (primeTimeDurationMin / 60)) % 24;
        if (primeTimeHour <= end) return currentHour >= primeTimeHour && currentHour < end;
        // Wraps midnight
        return currentHour >= primeTimeHour || currentHour < end;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public int getOwnerGuildId() { return ownerGuildId; }
    public void setOwnerGuildId(int guildId) { this.ownerGuildId = guildId; }
    public int getPrimeTimeHour() { return primeTimeHour; }
    public void setPrimeTimeHour(int hour) { this.primeTimeHour = Math.max(-1, Math.min(23, hour)); }
    public int getPrimeTimeDurationMin() { return primeTimeDurationMin; }
}
