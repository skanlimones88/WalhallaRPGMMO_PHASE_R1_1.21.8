package walhalla.mmo.visuals.progression;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Firework;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.bosses.api.events.BossSpawnEvent;
import walhalla.mmo.bosses.model.ActiveBoss;
import walhalla.mmo.bosses.model.BossDefinition;
import walhalla.mmo.visuals.config.VisualsConfig;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Boss intro cinematic: when a boss spawns, nearby players get a multi-stage
 * screen sequence — darkness pulse, title card with HP readout, ENDER_DRAGON_GROWL,
 * dust shockwave, and a 4-tick firework ignition above the boss. The boss bar is
 * also painted purple and briefly raised then relaxed so the sidebar fades in.
 *
 * <p>Thread model: entirely main-thread. The event fires on the main thread from
 * {@code BossManager.spawnBoss}, every scheduled follow-up uses {@code runTaskLater}.</p>
 */
public final class BossIntroCinematic implements Listener {

    private static final int STAGE_TICK_GAP = 6; // ticks between stages

    private final JavaPlugin plugin;
    private final VisualsConfig config;
    private final LegacyComponentSerializer legacy = LegacyComponentSerializer.legacySection();

    // Active boss bar per boss UUID — removed after auto-timeout.
    private final Map<UUID, BossBar> activeBars = new HashMap<>();

    public BossIntroCinematic(JavaPlugin plugin, VisualsConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossSpawn(BossSpawnEvent event) {
        if (config != null && !config.bossIntroEnabled()) return;

        ActiveBoss boss = event.getActiveBoss();
        BossDefinition def = event.getDefinition();
        Location origin = event.getLocation();
        if (boss == null || def == null || origin == null || origin.getWorld() == null) return;

        double radius = config != null ? config.bossIntroRadius() : 48.0;
        int durationTicks = config != null ? config.bossIntroDurationTicks() : 80;

        // === Stage 0 (t=0): crack of thunder + darkness hold ===
        World world = origin.getWorld();
        world.strikeLightningEffect(origin);
        world.spawnParticle(Particle.EXPLOSION, origin.clone().add(0, 0.5, 0), 1);

        Component bossTitle = legacy.deserialize(def.displayName)
                .decorate(TextDecoration.BOLD);
        Component subtitle = Component.text(String.format("⚔  %,d HP  ⚔", (long) def.maxHp))
                .color(TextColor.color(0xFFAA55))
                .decorate(TextDecoration.ITALIC);

        Title.Times times = Title.Times.times(
                Duration.ofMillis(250),
                Duration.ofMillis(2_500),
                Duration.ofMillis(500));

        Title titleCard = Title.title(bossTitle, subtitle, times);

        for (Player nearby : world.getNearbyPlayers(origin, radius)) {
            nearby.showTitle(titleCard);
            nearby.playSound(nearby.getLocation(),
                    Sound.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.HOSTILE, 1.2f, 0.55f);
            nearby.playSound(nearby.getLocation(),
                    Sound.ENTITY_WARDEN_EMERGE, SoundCategory.HOSTILE, 0.4f, 0.8f);
        }

        // === Stage 1 (t=6 ticks): shockwave ring of soul flame at ground level ===
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!boss.entity.isValid()) return;
            Location center = boss.entity.getLocation();
            World w = center.getWorld();
            if (w == null) return;
            int points = 40;
            double ringRadius = 6.0;
            for (int i = 0; i < points; i++) {
                double ang = (Math.PI * 2 * i) / points;
                double x = Math.cos(ang) * ringRadius;
                double z = Math.sin(ang) * ringRadius;
                w.spawnParticle(Particle.SOUL_FIRE_FLAME,
                        center.clone().add(x, 0.1, z), 1, 0.02, 0.05, 0.02, 0.0);
                w.spawnParticle(Particle.LARGE_SMOKE,
                        center.clone().add(x * 0.7, 0.05, z * 0.7), 1, 0.02, 0.02, 0.02, 0.0);
            }
            w.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.HOSTILE, 0.8f, 0.6f);
        }, STAGE_TICK_GAP);

        // === Stage 2 (t=12 ticks): firework ignition above the boss ===
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!boss.entity.isValid()) return;
            igniteFirework(boss.entity.getLocation().add(0, 3.5, 0));
        }, STAGE_TICK_GAP * 2);

        // === Stage 3: attach boss bar (Adventure), auto-remove after duration ===
        attachBossBar(boss, def, radius, durationTicks);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Boss bar lifecycle
    // ─────────────────────────────────────────────────────────────────────────

    private void attachBossBar(ActiveBoss boss, BossDefinition def, double radius, int durationTicks) {
        LivingEntity entity = boss.entity;
        if (!entity.isValid()) return;

        Component barTitle = legacy.deserialize(def.displayName)
                .decorate(TextDecoration.BOLD)
                .colorIfAbsent(NamedTextColor.DARK_RED);

        BossBar bar = BossBar.bossBar(
                barTitle,
                1.0f,
                BossBar.Color.RED,
                BossBar.Overlay.NOTCHED_10);

        activeBars.put(entity.getUniqueId(), bar);

        Location origin = entity.getLocation();
        World world = origin.getWorld();
        if (world == null) return;

        // Broadcast to nearby — radius matched to the cinematic trigger.
        for (Player nearby : world.getNearbyPlayers(origin, radius)) {
            nearby.showBossBar(bar);
        }

        // Tick loop updates HP fill + drops stale viewers; auto-removes on death/timeout.
        final int ttlTicks = Math.max(40, durationTicks);
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            try {
                if (!entity.isValid() || entity.isDead()) {
                    detachBossBar(entity.getUniqueId());
                    task.cancel();
                    return;
                }
                double pct = Math.max(0f, Math.min(1f, entity.getHealth() / entity.getMaxHealth()));
                bar.progress((float) pct);

                // Keep only nearby viewers — dropping stale subscribers prevents
                // long-range leak of the boss bar after the fight moves.
                Location loc = entity.getLocation();
                World w = loc.getWorld();
                if (w == null) return;
                for (Player p : w.getPlayers()) {
                    if (p.getLocation().distanceSquared(loc) <= radius * radius) {
                        p.showBossBar(bar);
                    } else {
                        p.hideBossBar(bar);
                    }
                }
            } catch (Throwable ignored) {
                task.cancel();
            }
        }, 5L, 10L);

        // Hard safety timeout — if boss disappears without a death event, still drop the bar.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!entity.isValid() || entity.isDead()) {
                detachBossBar(entity.getUniqueId());
            }
        }, ttlTicks * 60L); // 60× the intro duration — long-lived boss bar ceiling.
    }

    private void detachBossBar(UUID bossUuid) {
        BossBar bar = activeBars.remove(bossUuid);
        if (bar == null) return;
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            p.hideBossBar(bar);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Firework
    // ─────────────────────────────────────────────────────────────────────────

    private void igniteFirework(Location at) {
        World world = at.getWorld();
        if (world == null) return;
        Firework fw = world.spawn(at, Firework.class);
        FireworkMeta meta = fw.getFireworkMeta();
        FireworkEffect effect = FireworkEffect.builder()
                .with(FireworkEffect.Type.BURST)
                .withColor(Color.fromRGB(0xB31B1B), Color.fromRGB(0x552200))
                .withFade(Color.fromRGB(0xFFA040))
                .withFlicker()
                .withTrail()
                .build();
        meta.addEffect(effect);
        meta.setPower(0);
        fw.setFireworkMeta(meta);
        // Detonate after 4 ticks so the burst happens above ground.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            try {
                if (fw.isValid()) fw.detonate();
            } catch (Throwable ignored) { /* Firework already gone */ }
        }, 4L);
    }
}
