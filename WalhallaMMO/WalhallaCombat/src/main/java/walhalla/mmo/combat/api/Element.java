package walhalla.mmo.combat.api;

/**
 * Base elemental types and their combined results.
 */
public enum Element {
    FUEGO,
    HIELO,
    RAYO,
    VENENO;

    /**
     * Compute the combined element status from two base elements.
     * Returns null if the pair doesn't combine.
     */
    public static StatusEffect combine(Element a, Element b) {
        if (a == b) return null;
        // Normalize order
        Element lo = a.ordinal() < b.ordinal() ? a : b;
        Element hi = a.ordinal() < b.ordinal() ? b : a;

        return switch (lo) {
            case FUEGO -> switch (hi) {
                case HIELO   -> StatusEffect.BLAST;
                case RAYO    -> StatusEffect.RADIATION;
                case VENENO  -> StatusEffect.GAS;
                default -> null;
            };
            case HIELO -> switch (hi) {
                case RAYO    -> StatusEffect.MAGNETIC;
                case VENENO  -> StatusEffect.VIRAL;
                default -> null;
            };
            case RAYO -> hi == VENENO ? StatusEffect.CORROSIVE : null;
            default -> null;
        };
    }

    /** Status effect a single element applies on hit. */
    public StatusEffect getSingleElementStatus() {
        return switch (this) {
            case FUEGO   -> StatusEffect.BURNING;
            case HIELO   -> StatusEffect.FROZEN;
            case RAYO    -> StatusEffect.CHAIN;
            case VENENO  -> StatusEffect.POISON;
        };
    }
}
