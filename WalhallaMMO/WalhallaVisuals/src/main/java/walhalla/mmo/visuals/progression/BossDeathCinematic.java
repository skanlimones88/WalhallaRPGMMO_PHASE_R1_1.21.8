package walhalla.mmo.visuals.progression;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.bosses.api.events.BossDeathEvent;
import walhalla.mmo.bosses.model.BossDefinition;
import walhalla.mmo.visuals.config.VisualsConfig;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Boss-death cinematic: when a named boss dies, nearby players get a layered
 * explosion payoff — {@code EXPLOSION_LARGE} core, {@code FIREWORKS_SPARK}
 * shower, {@code SOUL_FIRE_FLAME} shockwave ring — plus a VICTORY title card
 * and a short chain of firework bursts above the corpse. Borrowed from the
 * ProjectKorra {@code Combustion} chained-layer pattern: stacking
 * {@code EXPLOSION + FIREWORKS_SPARK + EXPLOSION_LARGE} in the same tick sells
 * a "chunky" boom without any custom shaders or resource-pack assets.
 *
 * <p>Thread model: main thread only. The event is fired from
 * {@code BossManager.onBossDeath} after rewards are distributed, and every
 * follow-up stage uses {@code runTaskLater}.</p>
 */
public final class BossDeathCinematic implements Listener {

    private static final int STAGE_TICK_GAP = 5;

    private final JavaPlugin plugin;
    private final VisualsConfig config;
    private final LegacyComponentSerializer legacy = LegacyComponentSerializer.legacySection();

    public BossDeathCinematic(JavaPlugin plugin, VisualsConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossDeath(BossDeathEvent event) {
        if (config != null && !config.bossDeathEnabled()) return;

        BossDefinition def = event.getDefinition();
        Location origin = event.getLocation();
        if (def == null || origin == null || origin.getWorld() == null) return;

        double radius = config != null ? config.bossDeathRadius()
                                       : VisualsConfig.DEFAULT_BOSS_DEATH_RADIUS;
        int fireworkCount = config != null ? config.bossDeathFireworkCount()
                                           : VisualsConfig.DEFAULT_BOSS_DEATH_FIREWORK_COUNT;
        World world = origin.getWorld();

        // === Stage 0 (t=0): layered core explosion ===
        // Combustion-style: three particle layers in the SAME tick fuse into one
        // chunky-looking boom without a resource pack.
        world.spawnParticle(Particle.EXPLOSION_EMITTER, origin.clone().add(0, 0.8, 0), 1);
        world.spawnParticle(Particle.FIREWORK, origin.clone().add(0, 1.2, 0), 80,
                1.2, 1.2, 1.2, 0.25);
        world.spawnParticle(Particle.EXPLOSION, origin.clone().add(0, 0.5, 0), 6,
                0.5, 0.5, 0.5, 0.0);
        world.spawnParticle(Particle.FLASH, origin.clone().add(0, 1.0, 0), 2);

        // === Victory title + sound for everyone in radius ===
        Component victory = Component.text("VICTORIA", NamedTextColor.GOLD)
                .decorate(TextDecoration.BOLD);
        Component subtitle = legacy.deserialize(def.displayName)
                .append(Component.text(" §7ha caído"))
                .color(TextColor.color(0xFFE082));
        Title titleCard = Title.title(victory, subtitle, Title.Times.times(
                Duration.ofMillis(200),
                Duration.ofMillis(2_200),
                Duration.ofMillis(500)));

        for (Player nearby : world.getNearbyPlayers(origin, radius)) {
            nearby.showTitle(titleCard);
            nearby.playSound(nearby.getLocation(),
                    Sound.ENTITY_ENDER_DRAGON_DEATH, SoundCategory.HOSTILE, 0.45f, 1.1f);
            nearby.playSound(nearby.getLocation(),
                    Sound.BLOCK_ANVIL_LAND, SoundCategory.HOSTILE, 0.6f, 0.6f);
            nearby.playSound(nearby.getLocation(),
                    Sound.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 0.8f, 1.0f);
        }

        // === Stage 1 (t=5 ticks): soul-flame shockwave ring (radius 7) ===
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (world.getPlayers().isEmpty()) return;
            int points = 48;
            double r = 7.0;
            for (int i = 0; i < points; i++) {
                double ang = (Math.PI * 2 * i) / points;
                double x = Math.cos(ang) * r;
                double z = Math.sin(ang) * r;
                world.spawnParticle(Particle.SOUL_FIRE_FLAME,
                        origin.clone().add(x, 0.15, z), 1, 0.01, 0.04, 0.01, 0.0);
                world.spawnParticle(Particle.LAVA,
                        origin.clone().add(x * 0.8, 0.05, z * 0.8), 1, 0.0, 0.0, 0.0, 0.0);
            }
            world.playSound(origin, Sound.ENTITY_GENERIC_EXPLODE,
                    SoundCategory.HOSTILE, 1.2f, 0.7f);
        }, STAGE_TICK_GAP);

        // === Stage 2 (t=10..10+N*3): chain of firework ignitions above the corpse ===
        for (int i = 0; i < fireworkCount; i++) {
            final int idx = i;
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                Location at = origin.clone().add(
                        (ThreadLocalRandom.current().nextDouble() - 0.5) * 3.0,
                        3.0 + ThreadLocalRandom.current().nextDouble() * 1.5,
                        (ThreadLocalRandom.current().nextDouble() - 0.5) * 3.0);
                igniteFirework(at, idx);
            }, STAGE_TICK_GAP * 2L + i * 3L);
        }

        // === Stage 3: server-wide chat broadcast (on top of BossManager's) with
        // the final killer's name, if any. Kept short so it doesn't spam chat. ===
        Player finalKiller = event.getFinalKiller();
        String killerName = finalKiller != null ? finalKiller.getName() : null;
        if (killerName != null) {
            Bukkit.broadcastMessage("§6§l⚔ §e" + killerName
                    + " §7asestó el golpe final a §c§l" + stripLegacy(def.displayName) + " §6§l⚔");
        }
    }

    // ─────────────────────────────────────────────────────────────────────────

    private void igniteFirework(Location at, int index) {
        World world = at.getWorld();
        if (world == null) return;
        Firework fw = world.spawn(at, Firework.class);
        FireworkMeta meta = fw.getFireworkMeta();

        // Rotate primary colour per firework so the chain reads as multiple
        // waves rather than one repeating bang.
        Color primary = switch (index % 4) {
            case 0  -> Color.fromRGB(0xFFC107); // amber
            case 1  -> Color.fromRGB(0xFF5722); // deep orange
            case 2  -> Color.fromRGB(0xE91E63); // magenta
            default -> Color.fromRGB(0xFFFFFF); // white
        };

        FireworkEffect effect = FireworkEffect.builder()
                .with(index % 2 == 0 ? FireworkEffect.Type.BALL_LARGE : FireworkEffect.Type.STAR)
                .withColor(primary, Color.fromRGB(0xFFE082))
                .withFade(Color.fromRGB(0xB71C1C))
                .withFlicker()
                .withTrail()
                .build();
        meta.addEffect(effect);
        meta.setPower(0);
        fw.setFireworkMeta(meta);

        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            try { if (fw.isValid()) fw.detonate(); } catch (Throwable ignored) {}
        }, 4L);
    }

    private static String stripLegacy(String s) {
        if (s == null) return "";
        return s.replaceAll("§.", "");
    }
}
