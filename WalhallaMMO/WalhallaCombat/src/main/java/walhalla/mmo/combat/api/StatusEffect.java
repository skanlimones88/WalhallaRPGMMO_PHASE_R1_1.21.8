package walhalla.mmo.combat.api;

/**
 * All status effects — IPS-triggered, elemental, and combined.
 */
public enum StatusEffect {

    // ── IPS (physical) ───────────────────────────────────────────────────────
    STAGGER("Stagger",   true,  false, 1_500),  // interrupts action, 1.5s
    WEAKNESS("Weakness", false, false, 6_000),  // -30% enemy damage, 6s
    BLEED("Bleed",       false, true,  4_000),  // DoT ignores armor, 4s ticks

    // ── Elemental ────────────────────────────────────────────────────────────
    BURNING("Burning",   false, true,  6_000),  // DoT + -10% armor, 6s
    FROZEN("Frozen",     true,  false, 3_000),  // slow + brief CC, 3s
    CHAIN("Chain",       true,  false,     0),  // jumps to nearby enemies, instant
    POISON("Poison",     false, true,  8_000),  // stackable DoT, 8s

    // ── Combined (auto when 2 elements on same weapon) ───────────────────────
    BLAST("Blast",       true,  false, 2_000),  // FUEGO+HIELO: mass stagger AoE
    RADIATION("Radiation",false,false, 5_000),  // FUEGO+RAYO: enemies attack each other
    GAS("Gas",           false, true,  6_000),  // FUEGO+VENENO: AoE poison cloud
    MAGNETIC("Magnetic", false, false, 4_000),  // HIELO+RAYO: -75% max shield
    VIRAL("Viral",       false, false, 12_000), // HIELO+VENENO: +100% dmg taken, 12s
    CORROSIVE("Corrosive",false,false, 0);      // RAYO+VENENO: permanent armor stack destroy

    private final String displayName;
    /** True if this effect can interrupt/crowd control. */
    private final boolean isCrowdControl;
    /** True if this effect deals damage over time. */
    private final boolean isDot;
    /** Duration in milliseconds. 0 = instant/permanent. */
    private final int durationMs;

    StatusEffect(String displayName, boolean isCrowdControl, boolean isDot, int durationMs) {
        this.displayName = displayName;
        this.isCrowdControl = isCrowdControl;
        this.isDot = isDot;
        this.durationMs = durationMs;
    }

    public String getDisplayName() { return displayName; }
    public boolean isCrowdControl() { return isCrowdControl; }
    public boolean isDot() { return isDot; }
    public int getDurationMs() { return durationMs; }
}
