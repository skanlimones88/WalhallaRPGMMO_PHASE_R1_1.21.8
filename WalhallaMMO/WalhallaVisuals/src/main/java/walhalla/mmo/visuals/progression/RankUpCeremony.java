package walhalla.mmo.visuals.progression;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.visuals.config.VisualsConfig;

import java.time.Duration;
import java.util.UUID;

/**
 * Rank-up (every 10 levels) ceremony: global broadcast, title, firework
 * chain, sound stack and a long-range ender-dragon growl for nearby players.
 *
 * <p>This is not a listener — it is invoked from {@link LevelUpCelebration}
 * when {@code newLevel % 10 == 0}.</p>
 */
public class RankUpCeremony {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private final JavaPlugin plugin;
    private final VisualsConfig config;

    public RankUpCeremony(JavaPlugin plugin, VisualsConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void trigger(Player player, Branch branch, int newLevel) {
        if (player == null || branch == null) return;

        String rankName = RankNames.forLevel(newLevel);
        String branchColor = BranchColorUtil.legacyColor(branch);
        Color branchFx = BranchColorUtil.fireworkColor(branch);

        // Broadcast — either global or limited to players inside broadcast_radius
        // of the hero. Negative radius = global (legacy behaviour).
        String msg = "§6⚔ §e" + player.getName()
                + " §7alcanzó rango §6" + rankName
                + " §7en " + branchColor + branch.getDisplayName();
        Component broadcast = LEGACY.deserialize(msg);
        double broadcastRadius = config != null
                ? config.rankUpBroadcastRadius()
                : VisualsConfig.DEFAULT_RANKUP_BROADCAST_RADIUS;
        if (broadcastRadius < 0.0D || player.getLocation().getWorld() == null) {
            Bukkit.getServer().broadcast(broadcast);
        } else {
            double radiusSq = broadcastRadius * broadcastRadius;
            Location origin = player.getLocation();
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.getWorld() != origin.getWorld()) continue;
                if (online.getLocation().distanceSquared(origin) <= radiusSq) {
                    online.sendMessage(broadcast);
                }
            }
        }

        // Title for the hero
        Title title = Title.title(
                LEGACY.deserialize("§6§l¡RANGO ÉPICO!"),
                LEGACY.deserialize("§e" + rankName),
                Title.Times.times(
                        Duration.ofMillis(250),   //  5 ticks
                        Duration.ofMillis(3000),  // 60 ticks
                        Duration.ofMillis(500)    // 10 ticks
                )
        );
        player.showTitle(title);

        // Personal sound stack
        Location at = player.getLocation();
        player.playSound(at, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
        player.playSound(at, Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.0f);

        // Ambient growl for nearby players (not the hero — already above).
        boolean growlEnabled = config == null || config.rankUpGrowlEnabled();
        if (growlEnabled) {
            double growlRadius = config != null ? config.rankUpGrowlRadius() : VisualsConfig.DEFAULT_RANKUP_GROWL_RADIUS;
            double growlRadiusSq = growlRadius * growlRadius;
            UUID heroId = player.getUniqueId();
            if (at.getWorld() != null) {
                for (Player nearby : at.getWorld().getPlayers()) {
                    if (nearby.getUniqueId().equals(heroId)) continue;
                    Location near = nearby.getLocation();
                    if (near.getWorld() != at.getWorld()) continue;
                    if (near.distanceSquared(at) > growlRadiusSq) continue;
                    nearby.playSound(near, Sound.ENTITY_ENDER_DRAGON_GROWL, 0.35f, 1.2f);
                }
            }
        }

        // Dual-axis orbital particle swirl around the hero — ProjectKorra
        // Lightning.java pattern (VFX_INVENTORY.md — two independent angular
        // velocities, 0.157 XZ + 0.063 Y, produces a bouncing-orbit look far
        // more "magical" than a flat halo). 30-tick burst, 2 points/tick =
        // 60 branch-coloured dust particles wrapping the rank-up hero.
        final Particle.DustOptions orbitDust = new Particle.DustOptions(branchFx, 1.2f);
        final int[] ticks = {0};
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            if (ticks[0] >= 30 || !player.isOnline()) { task.cancel(); return; }
            Location center = player.getLocation();
            if (center.getWorld() == null) { task.cancel(); return; }
            long t = ticks[0];
            for (int lead = 0; lead < 2; lead++) {
                double th = 0.157D * (t + lead * 3L);
                double phi = 0.063D * (t + lead * 3L);
                double r = 1.6D;
                double dx = r * Math.cos(th) * Math.cos(phi);
                double dy = 1.0D + 0.6D * Math.sin(phi);
                double dz = r * Math.sin(th) * Math.cos(phi);
                center.getWorld().spawnParticle(Particle.DUST,
                        center.clone().add(dx, dy, dz), 1, 0.0, 0.0, 0.0, 0.0, orbitDust);
            }
            ticks[0]++;
        }, 1L, 1L);

        // Huge firework chain — one big firework per entry, 6-tick spacing.
        boolean fireworkEnabled = config == null || config.rankUpFireworkEnabled();
        int fireworkCount = config != null
                ? Math.max(0, config.rankUpFireworkCount())
                : VisualsConfig.DEFAULT_RANKUP_FIREWORK_COUNT;
        if (fireworkEnabled && fireworkCount > 0) {
            final FireworkEffect.Type[] cycle = {
                    FireworkEffect.Type.BALL_LARGE,
                    FireworkEffect.Type.BURST,
                    FireworkEffect.Type.STAR
            };
            for (int i = 0; i < fireworkCount; i++) {
                final int idx = i;
                long delay = 1L + (long) i * 6L;
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                    if (!player.isOnline()) return;
                    Location spawnAt = player.getLocation().add(0, 1, 0);
                    spawnBigFirework(spawnAt, cycle[idx % cycle.length], branchFx);
                }, delay);
            }
        }
    }

    private void spawnBigFirework(Location location, FireworkEffect.Type type, Color branchColor) {
        if (location.getWorld() == null) return;
        Firework fw = location.getWorld().spawn(location, Firework.class);
        FireworkMeta meta = fw.getFireworkMeta();
        meta.addEffect(FireworkEffect.builder()
                .with(type)
                .withColor(branchColor, Color.YELLOW)
                .withFade(Color.WHITE)
                .trail(true)
                .flicker(true)
                .build());
        meta.setPower(1);
        fw.setFireworkMeta(meta);
    }
}
