package walhalla.mmo.core.stats;

import org.bukkit.entity.LivingEntity;

/**
 * A single contributor to a {@link Stat}'s computed value for one {@link LivingEntity}.
 *
 * <p>Ported (with simplifications) from Athlaeos's {@code AccumulativeStatSource}.
 * Unlike the reference, we pass {@link LivingEntity} directly (Paper/Bukkit) and
 * we drop the "use" flag — our v1 registry has no one-shot consumable sources.</p>
 *
 * <p><strong>Threading:</strong> implementations MUST be safe to call from whichever
 * thread invokes {@link AccumulativeStatManager#get(Stat, LivingEntity)}. The manager
 * calls {@code contribute} synchronously; the stats pipeline is only entered from
 * the main thread in v1, so reading Bukkit/Paper API inside is allowed.</p>
 */
@FunctionalInterface
public interface StatSource {

    /**
     * @param entity the entity whose stats are being read (never {@code null}).
     * @return the additive contribution of this source to the stat (can be negative).
     *         Return {@code 0.0D} to opt out silently.
     */
    double contribute(LivingEntity entity);
}
