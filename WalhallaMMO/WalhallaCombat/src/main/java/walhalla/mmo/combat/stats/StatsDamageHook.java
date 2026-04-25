package walhalla.mmo.combat.stats;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.stats.AccumulativeStatManager;
import walhalla.mmo.core.stats.Stat;

import java.util.concurrent.ThreadLocalRandom;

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

    /**
     * Outcome of the victim-side defense roll.
     *
     * @param dodged           true if dodge proc — caller should cancel the damage event entirely
     * @param parried          true if parry proc — caller should zero the damage and apply
     *                         {@link #reflectedDamage} back to the attacker
     * @param finalDamage      damage to forward to the rest of the pipeline (already reduced
     *                         by {@code BLOCK_POWER} if the victim is blocking with a shield)
     * @param reflectedDamage  damage to apply to the attacker on parry (zero otherwise)
     * @param blocked          true if the victim was actively shield-blocking and the
     *                         {@code BLOCK_POWER} reduction was applied
     */
    public record DefenseResult(
        boolean dodged,
        boolean parried,
        double  finalDamage,
        double  reflectedDamage,
        boolean blocked
    ) {
        public static DefenseResult passthrough(double damage) {
            return new DefenseResult(false, false, damage, 0.0D, false);
        }
    }

    /**
     * Roll victim-side defenses against an incoming hit.
     *
     * <p>Order: dodge (skip total) → parry (reflect 50%) → block_power (% reduction
     * when actively shield-blocking). The first proc that triggers short-circuits
     * the rest.</p>
     *
     * <p>Main thread only — {@link AccumulativeStatManager} is read here, and the
     * result is consumed before {@link Player#isBlocking()} or further Bukkit calls.</p>
     *
     * @param victim          the {@link LivingEntity} being hit (player or mob)
     * @param incomingDamage  damage about to be dealt after attacker-side bonuses
     * @return a {@link DefenseResult} describing how the hit should be resolved
     */
    public static DefenseResult victimDefenseRoll(LivingEntity victim, double incomingDamage) {
        if (victim == null || incomingDamage <= 0.0D) return DefenseResult.passthrough(incomingDamage);
        AccumulativeStatManager stats;
        try {
            stats = WalhallaAPI.get().stats();
        } catch (IllegalStateException notInitialised) {
            return DefenseResult.passthrough(incomingDamage);
        }
        if (stats == null) return DefenseResult.passthrough(incomingDamage);

        ThreadLocalRandom rng = ThreadLocalRandom.current();

        double dodge = stats.get(Stat.DODGE_CHANCE, victim);
        if (dodge > 0.0D && rng.nextDouble() * 100.0D < dodge) {
            return new DefenseResult(true, false, 0.0D, 0.0D, false);
        }

        double parry = stats.get(Stat.PARRY_CHANCE, victim);
        if (parry > 0.0D && rng.nextDouble() * 100.0D < parry) {
            return new DefenseResult(false, true, 0.0D, incomingDamage * 0.5D, false);
        }

        if (victim instanceof Player p && p.isBlocking()) {
            double bp = stats.get(Stat.BLOCK_POWER, victim);
            if (bp > 0.0D) {
                double reduced = incomingDamage * (1.0D - Math.min(bp, 90.0D) / 100.0D);
                return new DefenseResult(false, false, Math.max(0.0D, reduced), 0.0D, true);
            }
        }

        return DefenseResult.passthrough(incomingDamage);
    }
}
