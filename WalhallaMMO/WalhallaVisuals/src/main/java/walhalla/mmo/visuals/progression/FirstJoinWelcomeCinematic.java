package walhalla.mmo.visuals.progression;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.events.PlayerFirstJoinEvent;

import java.time.Duration;

/**
 * Cinematic payoff the first time a player ever joins the server. Long-fade
 * title card + ambient sound stack + gold/white dust halo + single server-wide
 * broadcast so veterans see the new arrival. Runs at MONITOR so onboarding
 * managers (menu/branch GUI) commit first, then this plays on top.
 *
 * <p>Client needs a moment to render on first connect, so everything is
 * deferred 40 ticks (2s) — without this, the title appears before the world
 * has finished loading and players miss it.</p>
 */
public final class FirstJoinWelcomeCinematic implements Listener {

    private static final long DEFER_TICKS = 40L;
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private final JavaPlugin plugin;

    public FirstJoinWelcomeCinematic(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFirstJoin(PlayerFirstJoinEvent event) {
        Player player = event.getPlayer();
        if (player == null) return;

        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;

            Component main = Component.text("¡BIENVENIDO A WALHALLA!", NamedTextColor.GOLD)
                    .decorate(TextDecoration.BOLD);
            Component sub = LEGACY.deserialize("§7Tu leyenda comienza…");
            player.showTitle(Title.title(main, sub, Title.Times.times(
                    Duration.ofMillis(500),
                    Duration.ofMillis(3_500),
                    Duration.ofMillis(700))));

            Location at = player.getLocation();
            player.playSound(at, Sound.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 1.0f, 1.0f);
            player.playSound(at, Sound.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.PLAYERS, 0.35f, 1.5f);
            player.playSound(at, Sound.BLOCK_PORTAL_TRIGGER, SoundCategory.PLAYERS, 0.4f, 1.6f);

            Particle.DustOptions gold  = new Particle.DustOptions(Color.fromRGB(0xFFD54F), 1.4f);
            Particle.DustOptions white = new Particle.DustOptions(Color.fromRGB(0xFFFFFF), 1.2f);
            int points = 40;
            double r = 2.0;
            for (int k = 0; k < points; k++) {
                double ang = (Math.PI * 2 * k) / points;
                double dx = Math.cos(ang) * r;
                double dz = Math.sin(ang) * r;
                player.getWorld().spawnParticle(Particle.DUST,
                        at.clone().add(dx, 1.0, dz), 1, 0.0, 0.0, 0.0, 0.0,
                        k % 2 == 0 ? gold : white);
            }

            Bukkit.getServer().broadcast(LEGACY.deserialize(
                    "§6⚔ §e" + player.getName() + " §7ha llegado a Walhalla §6§lpor primera vez§7. §6⚔"));
        }, DEFER_TICKS);
    }
}
