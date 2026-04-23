package walhalla.mmo.visuals.progression;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.events.BranchSelectionEvent;
import walhalla.mmo.core.api.player.Branch;

import java.time.Duration;
import java.util.Set;

/**
 * Identity-beat ceremony when a player commits a branch selection. Branch-coloured
 * firework burst + dust swirl + a "¡RAMA ELEGIDA!" title. Intentionally
 * personal (no global broadcast) so dual-branch swaps mid-session don't spam
 * chat. Listener fires at MONITOR so we run after the core actually commits
 * the selection.
 */
public final class BranchSelectionCeremony implements Listener {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private final JavaPlugin plugin;

    public BranchSelectionCeremony(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBranchSelect(BranchSelectionEvent event) {
        Player player = event.getPlayer();
        Set<Branch> branches = event.getBranches();
        if (player == null || branches == null || branches.isEmpty()) return;

        // Defer one tick so the profile has committed.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            Branch primary = branches.iterator().next();
            String branchLegacy = BranchColorUtil.legacyColor(primary);
            Color fwColor = BranchColorUtil.fireworkColor(primary);

            StringBuilder nameLine = new StringBuilder();
            int i = 0;
            for (Branch b : branches) {
                if (i++ > 0) nameLine.append("§7 + ");
                nameLine.append(BranchColorUtil.legacyColor(b)).append(b.getDisplayName());
            }
            Component main = Component.text("¡RAMA ELEGIDA!", NamedTextColor.GOLD)
                    .decorate(TextDecoration.BOLD);
            Component sub = LEGACY.deserialize(nameLine.toString());
            player.showTitle(Title.title(main, sub, Title.Times.times(
                    Duration.ofMillis(200),
                    Duration.ofMillis(2_200),
                    Duration.ofMillis(450))));

            Location at = player.getLocation();
            player.playSound(at, Sound.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 1.0f, 1.0f);
            player.playSound(at, Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.PLAYERS, 0.8f, 0.9f);
            player.playSound(at, Sound.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 0.8f, 1.3f);

            // Branch-coloured dust burst (single pulse, 24 points, r=1.4 at eye height)
            Particle.DustOptions dust = new Particle.DustOptions(fwColor, 1.4f);
            int points = 24;
            double r = 1.4;
            for (int k = 0; k < points; k++) {
                double ang = (Math.PI * 2 * k) / points;
                double dx = Math.cos(ang) * r;
                double dz = Math.sin(ang) * r;
                player.getWorld().spawnParticle(Particle.DUST,
                        at.clone().add(dx, 1.1, dz), 1, 0.0, 0.0, 0.0, 0.0, dust);
            }

            // One branch-coloured firework, small power, flicker + trail.
            if (at.getWorld() != null) {
                Firework fw = at.getWorld().spawn(at.clone().add(0, 1, 0), Firework.class);
                FireworkMeta meta = fw.getFireworkMeta();
                meta.addEffect(FireworkEffect.builder()
                        .with(FireworkEffect.Type.STAR)
                        .withColor(fwColor, Color.WHITE)
                        .withFade(Color.fromRGB(0xFFD54F))
                        .withFlicker()
                        .withTrail()
                        .build());
                meta.setPower(0);
                fw.setFireworkMeta(meta);
            }
        }, 1L);
    }
}
