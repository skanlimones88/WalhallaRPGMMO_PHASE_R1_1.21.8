package walhalla.mmo.events.ambient;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Meteor Shower ambient event.
 *
 * <p>Every N minutes, if there are ≥ minPlayers online, picks a random player,
 * selects 6-10 impact points in an 80-120 block ring around them (on the surface),
 * spawns invisible ArmorStand meteors high above, gives them downward velocity
 * with flame/lava particle trails, and fires a contained explosion + loot drop
 * on impact.
 *
 * <p>All Bukkit mutations happen on the main thread via the scheduler.
 */
public final class MeteorShowerManager {

    // Loot table for meteor drops
    private static final Material[] METEOR_LOOT = new Material[] {
        Material.DIAMOND,
        Material.EMERALD,
        Material.NETHERITE_SCRAP,
        Material.GOLD_INGOT,
        Material.ANCIENT_DEBRIS
    };

    private static final int MIN_METEORS       = 6;
    private static final int MAX_METEORS       = 10;
    private static final int MIN_RING_RADIUS   = 80;
    private static final int MAX_RING_RADIUS   = 120;
    private static final int METEOR_SPAWN_Y    = 200;
    private static final double METEOR_FALL_VY = -0.85;
    private static final double IMPACT_DIST    = 2.0; // blocks above ground
    private static final int METEOR_MAX_LIFE_TICKS = 20 * 30;

    private final Plugin plugin;
    private final AmbientEventsConfig config;
    private final Random rng = new Random();
    private final AtomicBoolean showerActive = new AtomicBoolean(false);

    private int taskId = -1;

    public MeteorShowerManager(Plugin plugin, AmbientEventsConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void start() {
        long periodTicks = (long) config.getMeteorIntervalMinutes() * 60L * 20L;
        taskId = Bukkit.getScheduler().runTaskTimer(plugin, this::tryStartShower, periodTicks, periodTicks).getTaskId();
    }

    public void stop() {
        if (taskId != -1) {
            Bukkit.getScheduler().cancelTask(taskId);
            taskId = -1;
        }
    }

    // ── Trigger ────────────────────────────────────────────────────────────────

    private void tryStartShower() {
        if (showerActive.get()) return;

        List<? extends Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        if (online.size() < config.getMeteorMinPlayers()) return;

        Player anchor = online.get(rng.nextInt(online.size()));
        World world = anchor.getWorld();
        if (world == null) return;

        int count = MIN_METEORS + rng.nextInt(MAX_METEORS - MIN_METEORS + 1);
        List<Location> impacts = new ArrayList<>(count);
        Location center = anchor.getLocation();

        for (int i = 0; i < count; i++) {
            double angle = rng.nextDouble() * Math.PI * 2.0;
            double dist  = MIN_RING_RADIUS + rng.nextDouble() * (MAX_RING_RADIUS - MIN_RING_RADIUS);
            int x = (int) (center.getX() + Math.cos(angle) * dist);
            int z = (int) (center.getZ() + Math.sin(angle) * dist);
            int y = world.getHighestBlockYAt(x, z) + 1;
            impacts.add(new Location(world, x + 0.5, y, z + 0.5));
        }

        showerActive.set(true);

        String zoneName = anchor.getName() + "'s region";
        Component bar = Component.text("☄ Lluvia de meteoros sobre " + zoneName);
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendActionBar(bar);
        }

        // Spawn meteors with slight stagger so they don't all impact simultaneously
        for (int i = 0; i < impacts.size(); i++) {
            Location target = impacts.get(i);
            long delay = (long) i * 8L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> spawnMeteor(world, target), delay);
        }

        // Mark shower inactive after the longest possible meteor lifetime
        Bukkit.getScheduler().runTaskLater(plugin,
            () -> showerActive.set(false),
            (long) impacts.size() * 8L + METEOR_MAX_LIFE_TICKS + 20L);
    }

    // ── Meteor mechanics ───────────────────────────────────────────────────────

    private void spawnMeteor(World world, Location impact) {
        Location spawn = new Location(world, impact.getX(), METEOR_SPAWN_Y, impact.getZ());
        ArmorStand stand = world.spawn(spawn, ArmorStand.class, as -> {
            as.setInvisible(true);
            as.setGravity(false);
            as.setInvulnerable(true);
            as.setMarker(false);
            as.setSmall(true);
            as.setCustomNameVisible(false);
        });
        stand.setVelocity(new Vector(0.0, METEOR_FALL_VY, 0.0));

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!stand.isValid() || stand.isDead()) {
                    cancel();
                    return;
                }
                if (ticks++ > METEOR_MAX_LIFE_TICKS) {
                    stand.remove();
                    cancel();
                    return;
                }

                Location loc = stand.getLocation();
                // Keep it falling (setVelocity gets reset periodically for non-gravity entities)
                stand.setVelocity(new Vector(0.0, METEOR_FALL_VY, 0.0));

                // Trail
                world.spawnParticle(Particle.FLAME, loc, 10, 0.25, 0.25, 0.25, 0.02);
                world.spawnParticle(Particle.LAVA,  loc, 2,  0.15, 0.15, 0.15, 0.0);

                // Impact detection
                int groundY = world.getHighestBlockYAt(loc.getBlockX(), loc.getBlockZ());
                if (loc.getY() - groundY <= IMPACT_DIST || loc.getY() < world.getMinHeight() + 4) {
                    Location explosionAt = new Location(world, loc.getX(), groundY + 1.0, loc.getZ());
                    stand.remove();
                    cancel();
                    impact(world, explosionAt);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void impact(World world, Location loc) {
        // Non-destructive explosion — no block breaking, no fire
        world.createExplosion(loc, 3.5f, false, false);
        world.spawnParticle(Particle.EXPLOSION_EMITTER, loc, 1);
        world.playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.7f);

        Material loot = METEOR_LOOT[rng.nextInt(METEOR_LOOT.length)];
        world.dropItemNaturally(loc, new ItemStack(loot, 1));
    }
}
