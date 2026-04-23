package walhalla.mmo.visuals.combat;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import walhalla.mmo.visuals.config.VisualsConfig;

/**
 * Low-HP vignette — an attacker-only (well, self-only) pulsing red dust
 * ring that floats just under the player's eye-line when their health
 * drops below {@link VisualsConfig#lowHpVignetteThreshold()}. Mimics the
 * "you're bleeding out" red-fringe overlay common in MMO/FPS HUDs without
 * requiring a resource pack or a screen-space shader.
 *
 * <p>Only the player themselves sees the ring — we invoke the per-player
 * {@link Player#spawnParticle(Particle, Location, int)} overload rather than
 * the world-level one, so bystanders don't see the effect.</p>
 *
 * <p>Thread model: main thread only. One repeating task drives every online
 * player, so there's no per-player scheduler overhead.</p>
 */
public final class LowHpVignetteTask {

    private final JavaPlugin plugin;
    private final VisualsConfig config;

    private BukkitTask task;

    public LowHpVignetteTask(JavaPlugin plugin, VisualsConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void start() {
        if (task != null) return;
        long interval = config != null ? config.lowHpVignetteIntervalTicks()
                                       : VisualsConfig.DEFAULT_LOW_HP_VIGNETTE_INTERVAL_TICKS;
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, interval, interval);
    }

    public void stop() {
        if (task != null) {
            try { task.cancel(); } catch (IllegalStateException ignored) {}
            task = null;
        }
    }

    private void tick() {
        if (config != null && !config.lowHpVignetteEnabled()) return;
        double threshold = config != null ? config.lowHpVignetteThreshold()
                                          : VisualsConfig.DEFAULT_LOW_HP_VIGNETTE_THRESHOLD;

        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (p.isDead() || !p.isValid()) continue;

            AttributeInstance maxAttr = p.getAttribute(Attribute.MAX_HEALTH);
            double max = maxAttr != null ? maxAttr.getValue() : 20.0;
            if (max <= 0.0) continue;

            double hp = p.getHealth();
            double pct = hp / max;
            if (pct > threshold) continue;

            renderRing(p, pct);
        }
    }

    private void renderRing(Player p, double pct) {
        Location eye = p.getEyeLocation();
        // Ring sits slightly below the eye so the HUD arcs inside the player's
        // field of view even when looking level. Radius pulses with severity —
        // more red when closer to death.
        double radius = 0.65 + (1.0 - pct / Math.max(0.0001, config == null
                ? VisualsConfig.DEFAULT_LOW_HP_VIGNETTE_THRESHOLD
                : config.lowHpVignetteThreshold())) * 0.25;
        int points = 14;
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(0xFF1744), 1.2f);

        for (int i = 0; i < points; i++) {
            double ang = (Math.PI * 2 * i) / points;
            double dx = Math.cos(ang) * radius;
            double dz = Math.sin(ang) * radius;
            Location pt = eye.clone().add(dx, -0.15, dz);
            p.spawnParticle(Particle.DUST, pt, 1, 0.0, 0.0, 0.0, 0.0, dust);
        }
    }
}
