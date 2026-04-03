package walhalla.mmo.events.gloria;

/**
 * Player fame ranks. No stat bonuses — purely cosmetic / social recognition.
 */
public enum GloriaRank {
    SIN_TITULO  (0,       null,         null),
    MERCENARIO  (500,     "Mercenario", "§7"),
    VETERANO    (2_000,   "Veterano",   "§a"),
    CAMPEON     (7_500,   "Campeón",    "§6"),
    LEYENDA     (20_000,  "Leyenda",    "§c"),
    WALHALLA    (-1,      "Walhalla",   "§5");   // top-10 only, -1 = not threshold-based

    public final long threshold;
    public final String displayName;
    public final String color;

    GloriaRank(long threshold, String displayName, String color) {
        this.threshold   = threshold;
        this.displayName = displayName;
        this.color       = color;
    }

    /** Returns the rank for the given glory amount (excluding WALHALLA, awarded separately). */
    public static GloriaRank fromGloria(long gloria) {
        GloriaRank best = SIN_TITULO;
        for (GloriaRank r : values()) {
            if (r == WALHALLA) continue;
            if (gloria >= r.threshold) best = r;
        }
        return best;
    }

    public String formatPrefix() {
        return displayName == null ? "" : color + "[" + displayName + "] ";
    }
}
