package walhalla.mmo.visuals.progression;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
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
import walhalla.mmo.core.api.events.GloriaAwardEvent;
import walhalla.mmo.visuals.config.VisualsConfig;
import walhalla.mmo.visuals.hud.ActionBarCoordinator;

import java.util.UUID;

/**
 * Posts a short gold action-bar "✦ +N Gloria" line (COMBAT priority so it
 * beats XP gains but loses to level-ups) plus a subtle ding + golden dust
 * puff when {@link GloriaAwardEvent} fires. Gloria is the end-game loop
 * per CONCEPT_UPGRADE_v2 — a visible beat per award keeps the progress
 * legible.
 */
public final class GloriaAwardToast implements Listener {

    private static final int TTL_TICKS = 40;
    private static final int PARTICLE_COUNT = 12;
    private static final Color GOLD = Color.fromRGB(0xFFD54F);

    private final ActionBarCoordinator coordinator;
    private final VisualsConfig config;

    public GloriaAwardToast(ActionBarCoordinator coordinator, VisualsConfig config) {
        this.coordinator = coordinator;
        this.config = config;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGloria(GloriaAwardEvent event) {
        if (config != null && !config.xpTickerEnabled()) return;
        if (event.getAmount() <= 0L) return;

        UUID uuid = event.getPlayerUuid();
        if (uuid == null) return;
        Player player = Bukkit.getPlayer(uuid);
        if (player == null || !player.isOnline()) return;

        Component line = Component.text("✦ ", NamedTextColor.GOLD)
                .decorate(TextDecoration.BOLD)
                .append(Component.text("+" + event.getAmount() + " Gloria", NamedTextColor.GOLD));
        coordinator.post(player, ActionBarCoordinator.Priority.COMBAT, line, TTL_TICKS);

        Location at = player.getLocation();
        player.playSound(at, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 0.7f, 1.4f);

        Particle.DustOptions dust = new Particle.DustOptions(GOLD, 1.0f);
        player.getWorld().spawnParticle(Particle.DUST,
                at.clone().add(0, 1.6, 0), PARTICLE_COUNT,
                0.4, 0.3, 0.4, 0.0, dust);
    }
}
