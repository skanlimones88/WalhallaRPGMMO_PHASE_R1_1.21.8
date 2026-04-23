package walhalla.mmo.visuals.combat;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.util.Vector;
import walhalla.mmo.combat.api.events.WalhallaDamageEvent;
import walhalla.mmo.visuals.config.VisualsConfig;

/**
 * Damage direction indicator — a short red dust streak that shoots out of
 * the victim's chest toward the attacker for ~½ second, giving the victim a
 * clear "the hit came from there" cue. Only visible to the victim (so it
 * doesn't clutter the battlefield for everyone else).
 *
 * <p>Only fires when both sides are resolvable: the victim must be a player
 * (so there's someone to show the streak to) and the attacker must be a
 * living entity with a location (so we have a direction to draw).</p>
 *
 * <p>Thread model: main thread only — WalhallaDamageEvent is sync.</p>
 */
public final class DamageDirectionListener implements Listener {

    private final VisualsConfig config;

    public DamageDirectionListener(VisualsConfig config) {
        this.config = config;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWalhallaDamage(WalhallaDamageEvent event) {
        if (config != null && !config.damageDirectionEnabled()) return;
        if (event.getFinalDamage() <= 0.1) return;

        Entity victim = event.getVictim();
        if (!(victim instanceof Player p)) return;

        Entity attacker = event.getAttacker();
        if (attacker == null || attacker == p) return;

        Location from = p.getLocation().add(0.0, 1.2, 0.0);
        Location to   = attacker.getLocation().add(0.0, 1.2, 0.0);
        if (from.getWorld() == null || to.getWorld() != from.getWorld()) return;

        Vector dir = to.toVector().subtract(from.toVector());
        double len = dir.length();
        if (len < 0.001) return;
        dir.multiply(1.0 / len); // normalize

        int count = config != null ? config.damageDirectionParticles()
                                   : VisualsConfig.DEFAULT_DAMAGE_DIRECTION_PARTICLES;

        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(0xFF3D00), 0.9f);
        double stride = Math.min(0.35, Math.max(0.15, 1.8 / count));

        Location point = from.clone();
        for (int i = 1; i <= count; i++) {
            point.add(dir.getX() * stride, dir.getY() * stride, dir.getZ() * stride);
            p.spawnParticle(Particle.DUST, point, 1, 0.02, 0.02, 0.02, 0.0, dust);
        }
    }
}
