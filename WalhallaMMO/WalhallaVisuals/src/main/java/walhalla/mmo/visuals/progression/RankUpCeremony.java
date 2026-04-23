package walhalla.mmo.visuals.progression;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.player.Branch;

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
    private static final double GROWL_RADIUS = 30.0D;
    private static final double GROWL_RADIUS_SQ = GROWL_RADIUS * GROWL_RADIUS;

    private final JavaPlugin plugin;

    public RankUpCeremony(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void trigger(Player player, Branch branch, int newLevel) {
        if (player == null || branch == null) return;

        String rankName = RankNames.forLevel(newLevel);
        String branchColor = BranchColorUtil.legacyColor(branch);
        Color branchFx = BranchColorUtil.fireworkColor(branch);

        // Global broadcast
        String msg = "§6⚔ §e" + player.getName()
                + " §7alcanzó rango §6" + rankName
                + " §7en " + branchColor + branch.getDisplayName();
        Component broadcast = LEGACY.deserialize(msg);
        Bukkit.getServer().broadcast(broadcast);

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

        // Ambient growl for nearby players (not the hero — already above)
        UUID heroId = player.getUniqueId();
        if (at.getWorld() != null) {
            for (Player nearby : at.getWorld().getPlayers()) {
                if (nearby.getUniqueId().equals(heroId)) continue;
                Location near = nearby.getLocation();
                if (near.getWorld() != at.getWorld()) continue;
                if (near.distanceSquared(at) > GROWL_RADIUS_SQ) continue;
                nearby.playSound(near, Sound.ENTITY_ENDER_DRAGON_GROWL, 0.35f, 1.2f);
            }
        }

        // Huge firework chain: 3 big fireworks, 6-tick spacing, cycling types.
        FireworkEffect.Type[] cycle = {
                FireworkEffect.Type.BALL_LARGE,
                FireworkEffect.Type.BURST,
                FireworkEffect.Type.STAR
        };

        for (int i = 0; i < cycle.length; i++) {
            final int idx = i;
            long delay = 1L + (long) i * 6L;
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline()) return;
                Location spawnAt = player.getLocation().add(0, 1, 0);
                spawnBigFirework(spawnAt, cycle[idx], branchFx);
            }, delay);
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
