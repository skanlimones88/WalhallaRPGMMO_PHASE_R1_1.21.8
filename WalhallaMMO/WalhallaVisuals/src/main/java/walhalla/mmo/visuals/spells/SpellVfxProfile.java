package walhalla.mmo.visuals.spells;

import org.bukkit.Particle;
import org.bukkit.Sound;
import org.jetbrains.annotations.Nullable;

/**
 * Visual/audio profile for a spell.
 * {@code trailParticle} is optional — only used for projectile-based spells
 * whose launched entity we can attach a trail to.
 * {@code impactParticle}/{@code impactSound} are optional — only fire for
 * spells that have a detectable impact event.
 */
public final class SpellVfxProfile {

    public final Particle castParticle;
    public final Sound    castSound;
    @Nullable public final Particle trailParticle;
    @Nullable public final Particle impactParticle;
    @Nullable public final Sound    impactSound;

    public SpellVfxProfile(Particle castParticle,
                           Sound castSound,
                           @Nullable Particle trailParticle,
                           @Nullable Particle impactParticle,
                           @Nullable Sound impactSound) {
        this.castParticle   = castParticle;
        this.castSound      = castSound;
        this.trailParticle  = trailParticle;
        this.impactParticle = impactParticle;
        this.impactSound    = impactSound;
    }
}
