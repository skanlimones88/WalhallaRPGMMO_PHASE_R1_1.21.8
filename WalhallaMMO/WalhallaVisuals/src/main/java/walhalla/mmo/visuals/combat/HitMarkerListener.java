package walhalla.mmo.visuals.combat;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import walhalla.mmo.combat.api.events.WalhallaDamageEvent;
import walhalla.mmo.visuals.config.VisualsConfig;

/**
 * Attacker-only hit-marker feedback: short UI sound + tiny particle flash at
 * the victim's head the instant damage connects. Separate from the existing
 * floating damage numbers and crit flash so players get the immediate "I hit"
 * confirmation even on low-damage ticks where a number pop feels excessive.
 *
 * <p>Thread model: main thread only — WalhallaDamageEvent is fired synchronously
 * from the combat pipeline. No background state.</p>
 */
public final class HitMarkerListener implements Listener {

    private final VisualsConfig config;

    public HitMarkerListener(VisualsConfig config) {
        this.config = config;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWalhallaDamage(WalhallaDamageEvent event) {
        if (config != null && !config.hitMarkerEnabled()) return;

        Player attacker = event.getAttacker();
        if (attacker == null) return;

        Entity victim = event.getVictim();
        if (!(victim instanceof LivingEntity living)) return;
        if (victim == attacker) return; // no self-marker on reflect
        if (event.getFinalDamage() <= 0.1) return;

        float volume = config != null ? (float) config.hitMarkerVolume() : 0.6f;
        float pitch  = config != null ? (float) config.hitMarkerPitch()  : 1.8f;

        attacker.playSound(attacker.getLocation(),
                Sound.ENTITY_ARROW_HIT_PLAYER, SoundCategory.PLAYERS, volume, pitch);

        if (config == null || config.hitMarkerParticleEnabled()) {
            Location head = living.getLocation().add(0, living.getHeight() * 0.85, 0);
            attacker.spawnParticle(Particle.ENCHANTED_HIT, head, 4, 0.12, 0.12, 0.12, 0.15);
        }
    }
}
