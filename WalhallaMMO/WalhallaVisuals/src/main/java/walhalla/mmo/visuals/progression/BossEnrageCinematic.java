package walhalla.mmo.visuals.progression;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.bosses.api.events.BossEnrageEvent;
import walhalla.mmo.bosses.model.BossDefinition;
import walhalla.mmo.visuals.config.VisualsConfig;

import java.time.Duration;

/**
 * Boss-enrage cinematic: red SOUL_FIRE shockwave ring + ENDER_DRAGON_GROWL +
 * brief "ENFURECIDO" title flash for nearby players when a boss flips to its
 * enraged state. Shorter than the death cinematic — no fireworks, no broadcast,
 * just a clear "the fight got harder" beat.
 *
 * <p>Thread model: main thread only. Event fired from {@code BossManager.maybeTriggerEnrage}.</p>
 */
public final class BossEnrageCinematic implements Listener {

    private final JavaPlugin plugin;
    private final VisualsConfig config;
    private final LegacyComponentSerializer legacy = LegacyComponentSerializer.legacySection();

    public BossEnrageCinematic(JavaPlugin plugin, VisualsConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossEnrage(BossEnrageEvent event) {
        if (config != null && !config.bossEnrageEnabled()) return;

        BossDefinition def = event.getDefinition();
        Location origin = event.getLocation();
        if (def == null || origin == null || origin.getWorld() == null) return;

        double radius = config != null ? config.bossEnrageRadius()
                                       : VisualsConfig.DEFAULT_BOSS_ENRAGE_RADIUS;
        World world = origin.getWorld();

        // Stage 0 (t=0): red-tinted shockwave ring + growl + title.
        // BlazeRing-style cos/sin sweep (VFX_INVENTORY.md #1): 36 points, r=5.
        Particle.DustOptions redDust = new Particle.DustOptions(Color.fromRGB(0xE53935), 1.6f);
        int points = 36;
        double r = 5.0;
        for (int i = 0; i < points; i++) {
            double ang = (Math.PI * 2 * i) / points;
            double x = Math.cos(ang) * r;
            double z = Math.sin(ang) * r;
            world.spawnParticle(Particle.DUST,
                    origin.clone().add(x, 0.9, z), 1, 0.0, 0.0, 0.0, 0.0, redDust);
            world.spawnParticle(Particle.SOUL_FIRE_FLAME,
                    origin.clone().add(x * 0.6, 0.15, z * 0.6), 1, 0.02, 0.05, 0.02, 0.0);
        }

        Component main = Component.text("ENFURECIDO", NamedTextColor.DARK_RED)
                .decorate(TextDecoration.BOLD);
        Component sub = legacy.deserialize(def.displayName)
                .color(NamedTextColor.RED);
        Title titleCard = Title.title(main, sub, Title.Times.times(
                Duration.ofMillis(150),
                Duration.ofMillis(1_400),
                Duration.ofMillis(350)));

        for (Player nearby : world.getNearbyPlayers(origin, radius)) {
            nearby.showTitle(titleCard);
            nearby.playSound(nearby.getLocation(),
                    Sound.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.HOSTILE, 0.6f, 0.85f);
            nearby.playSound(nearby.getLocation(),
                    Sound.ENTITY_RAVAGER_ROAR, SoundCategory.HOSTILE, 0.5f, 0.9f);
        }

        // Stage 1 (t=6 ticks): second, wider pulse to sell the "escalation".
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!origin.getWorld().equals(world)) return;
            double r2 = 8.0;
            for (int i = 0; i < points; i++) {
                double ang = (Math.PI * 2 * i) / points;
                double x = Math.cos(ang) * r2;
                double z = Math.sin(ang) * r2;
                world.spawnParticle(Particle.DUST,
                        origin.clone().add(x, 0.4, z), 1, 0.0, 0.0, 0.0, 0.0, redDust);
            }
            world.playSound(origin, Sound.ENTITY_BLAZE_SHOOT,
                    SoundCategory.HOSTILE, 1.0f, 0.6f);
        }, 6L);
    }
}
