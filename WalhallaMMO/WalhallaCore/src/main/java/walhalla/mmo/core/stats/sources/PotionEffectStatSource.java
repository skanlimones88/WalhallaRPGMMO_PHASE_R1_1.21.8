package walhalla.mmo.core.stats.sources;

import org.bukkit.entity.LivingEntity;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import walhalla.mmo.core.stats.Stat;
import walhalla.mmo.core.stats.StatSource;

/**
 * A minimal potion-effect → stat mapping. For each supported (effectType, stat)
 * pair, returns {@code (amplifier + 1) * perAmplifier} when the entity has that effect.
 *
 * <p>v1 bindings (registered by the plugin on enable):</p>
 * <ul>
 *   <li>{@link PotionEffectType#SPEED} → {@link Stat#MOVEMENT_SPEED}</li>
 *   <li>{@link PotionEffectType#STRENGTH} → {@link Stat#ATTACK_DAMAGE}</li>
 *   <li>{@link PotionEffectType#REGENERATION} → {@link Stat#HEALTH_REGEN}</li>
 * </ul>
 */
public final class PotionEffectStatSource implements StatSource {

    private final Stat stat;
    private final PotionEffectType effectType;
    private final double perAmplifier;

    public PotionEffectStatSource(Stat stat, PotionEffectType effectType, double perAmplifier) {
        this.stat = stat;
        this.effectType = effectType;
        this.perAmplifier = perAmplifier;
    }

    public Stat stat()                { return stat; }
    public PotionEffectType type()    { return effectType; }
    public double perAmplifier()      { return perAmplifier; }

    @Override
    public double contribute(LivingEntity entity) {
        if (!entity.hasPotionEffect(effectType)) return 0.0D;
        PotionEffect effect = entity.getPotionEffect(effectType);
        if (effect == null) return 0.0D;
        return (effect.getAmplifier() + 1) * perAmplifier;
    }
}
