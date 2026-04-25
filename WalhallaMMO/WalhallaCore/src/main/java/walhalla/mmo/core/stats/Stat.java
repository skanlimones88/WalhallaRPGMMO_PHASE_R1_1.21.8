package walhalla.mmo.core.stats;

import java.util.Locale;

/**
 * Canonical stat definitions for WalhallaMMO.
 *
 * <p>Each stat carries a sensible default <em>base</em>, min/max clamps, a Spanish display name,
 * and a {@link java.util.Formatter}-style pattern for rendering (e.g. {@code %.1f} for raw flat
 * numbers, {@code %.0f%%} for percentage stats whose raw value is already in 0..100 range, or
 * {@code %+.1f} for plus-signed deltas).</p>
 *
 * <p>The pattern here mirrors the additive-only model documented in
 * {@code analysis/deep-dive/valhalla-athlaeos.md} §2: flat vs percent contributions are
 * represented as <em>separate</em> stats (e.g. {@link #ATTACK_DAMAGE} flat and
 * {@link #XP_GAIN_MULT} percent-style multiplier) rather than layering.</p>
 */
public enum Stat {

    // ── Core vitals ────────────────────────────────────────────────────────
    MAX_HEALTH     ("Salud máxima",       20.0D,    1.0D,    2048.0D, "%.1f"),
    HEALTH_REGEN   ("Regen. salud",       0.0D,     0.0D,     200.0D, "%.2f/s"),
    MAX_MANA       ("Maná máximo",        100.0D,   0.0D,   10000.0D, "%.0f"),
    MANA_REGEN     ("Regen. maná",        1.0D,     0.0D,    1000.0D, "%.2f/s"),

    // ── Offense ────────────────────────────────────────────────────────────
    ATTACK_DAMAGE  ("Daño de ataque",     1.0D,     0.0D,    1_000_000.0D, "%.1f"),
    ATTACK_SPEED   ("Velocidad de ataque", 4.0D,    0.0D,     40.0D, "%.2f"),
    CRIT_CHANCE    ("Prob. crítico",      0.0D,     0.0D,     100.0D, "%.1f%%"),
    CRIT_MULTIPLIER("Mult. crítico",      1.5D,     1.0D,      10.0D, "x%.2f"),

    // ── Defense ────────────────────────────────────────────────────────────
    ARMOR          ("Armadura",           0.0D,     0.0D,    10_000.0D, "%.0f"),
    MAGIC_RESIST   ("Resist. mágica",     0.0D,     0.0D,     100.0D, "%.1f%%"),
    DODGE_CHANCE   ("Prob. esquiva",      0.0D,     0.0D,      75.0D, "%.1f%%"),
    PARRY_CHANCE   ("Prob. parada",       0.0D,     0.0D,      75.0D, "%.1f%%"),
    BLOCK_POWER    ("Poder de bloqueo",   0.0D,     0.0D,      90.0D, "%.1f%%"),
    KNOCKBACK_RESIST("Resist. empuje",    0.0D,     0.0D,     100.0D, "%.1f%%"),

    // ── Mobility / utility ─────────────────────────────────────────────────
    MOVEMENT_SPEED ("Velocidad",          0.1D,     0.0D,       2.0D, "%.3f"),
    COOLDOWN_REDUCTION("Reduc. enfriamiento", 0.0D, 0.0D,      80.0D, "%.1f%%"),
    XP_GAIN_MULT   ("Mult. XP",           1.0D,     0.0D,      10.0D, "x%.2f"),
    COIN_GAIN_MULT ("Mult. monedas",      1.0D,     0.0D,      10.0D, "x%.2f"),

    // ── Elemental damage (flat bonus adds on top of base) ──────────────────
    FIRE_DAMAGE    ("Daño de fuego",      0.0D,     0.0D,    1_000_000.0D, "%.1f"),
    ICE_DAMAGE     ("Daño de hielo",      0.0D,     0.0D,    1_000_000.0D, "%.1f"),
    LIGHTNING_DAMAGE("Daño de rayo",      0.0D,     0.0D,    1_000_000.0D, "%.1f"),
    ARCANE_DAMAGE  ("Daño arcano",        0.0D,     0.0D,    1_000_000.0D, "%.1f"),

    // ── Exotic ─────────────────────────────────────────────────────────────
    LIFESTEAL      ("Robo de vida",       0.0D,     0.0D,     100.0D, "%.1f%%"),
    THORNS         ("Espinas",            0.0D,     0.0D,    1_000.0D, "%.1f"),
    LUCK           ("Suerte",             0.0D,   -100.0D,    1000.0D, "%.1f");

    private final String displayName;
    private final double defaultBase;
    private final double min;
    private final double max;
    private final String format;

    Stat(String displayName, double defaultBase, double min, double max, String format) {
        this.displayName = displayName;
        this.defaultBase = defaultBase;
        this.min = min;
        this.max = max;
        this.format = format;
    }

    public String displayName() { return displayName; }
    public double defaultBase() { return defaultBase; }
    public double min()         { return min; }
    public double max()         { return max; }
    public String format()      { return format; }

    public double clamp(double value) {
        if (value < min) return min;
        if (value > max) return max;
        return value;
    }

    /** Format a raw stat value using this stat's {@link #format()} pattern. */
    public String render(double value) {
        return String.format(Locale.US, format, value);
    }

    /** Tolerant parse by name (case-insensitive). Returns {@code null} on miss. */
    public static Stat byName(String name) {
        if (name == null) return null;
        String upper = name.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        if (upper.isEmpty()) return null;
        try {
            return Stat.valueOf(upper);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
