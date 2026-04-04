package walhalla.mmo.bosses.model;

/**
 * Defines a boss phase triggered when HP drops below a threshold.
 *
 * hpThreshold  : fraction of max HP (0.0–1.0) that triggers this phase
 * speedMult    : movement speed multiplier added on phase start (relative to base)
 * abilityKey   : short key for the ability fired periodically in this phase (e.g. "GROUND_SLAM")
 * abilityPeriodTicks: how often the ability fires while in this phase
 * phaseMessage : broadcast message on phase start (null = no broadcast)
 */
public record BossPhase(
    double hpThreshold,
    double speedMult,
    String abilityKey,
    int    abilityPeriodTicks,
    String phaseMessage
) {
    public int abilityCooldownTicks() {
        return abilityPeriodTicks;
    }
}
