package walhalla.mmo.combat.stats;

import org.bukkit.entity.LivingEntity;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.stats.AccumulativeStatManager;
import walhalla.mmo.core.stats.Stat;

/**
 * Bridge between the damage pipeline in {@link walhalla.mmo.combat.listeners.DamageListener}
 * and the centralised {@link AccumulativeStatManager} in WalhallaCore.
 *
 * <p>v1 scope: read {@link Stat#ATTACK_DAMAGE} from the attacker and return it as a
 * flat bonus to apply on top of the already-computed damage. Crit / element / resist
 * contributions will follow in a later pass — the pipeline stays backward-compatible
 * until they do.</p>
 *
 * <p>If {@link WalhallaAPI} has not finished initialising (e.g. during reload) the
 * hook returns {@code 0.0D} rather than throwing, so an existing damage pipeline
 * never breaks because of a stats wiring problem.</p>
 */
public final class StatsDamageHook {

    private StatsDamageHook() {}

    /**
     * @param attacker the attacking {@link LivingEntity} (usually a {@code Player}).
     * @return extra flat damage to add to the attack — always {@code >= 0} to avoid
     *         accidentally refunding damage.
     */
    public static double extraFlatDamage(LivingEntity attacker) {
        if (attacker == null) return 0.0D;
        AccumulativeStatManager stats;
        try {
            stats = WalhallaAPI.get().stats();
        } catch (IllegalStateException notInitialised) {
            return 0.0D;
        }
        if (stats == null) return 0.0D;
        double atk = stats.get(Stat.ATTACK_DAMAGE, attacker);
        // Stat.ATTACK_DAMAGE.defaultBase() == 1.0D: subtract it so the DamageCalculator's
        // own base damage isn't double-counted. Never go negative.
        double baseline = Stat.ATTACK_DAMAGE.defaultBase();
        double bonus = atk - baseline;
        return bonus > 0.0D ? bonus : 0.0D;
    }
}
