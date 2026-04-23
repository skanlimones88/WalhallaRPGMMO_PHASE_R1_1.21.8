package walhalla.mmo.visuals.combat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import walhalla.mmo.combat.api.events.WalhallaDamageEvent;
import walhalla.mmo.visuals.config.VisualsConfig;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Combo counter — tracks consecutive confirmed hits by a player attacker
 * inside a rolling window and pops a {@code x{N} COMBO!} title the instant
 * the count reaches {@link VisualsConfig#comboCounterMinHits()}. The count
 * continues to tick upward with each additional hit inside the window and
 * resets the moment the window expires without a fresh hit.
 *
 * <p>Visual tier thresholds:</p>
 * <ul>
 *   <li>≥ 3  → yellow title + low-pitched ding</li>
 *   <li>≥ 6  → gold title + slightly higher ding</li>
 *   <li>≥ 10 → red bold title + high ding</li>
 * </ul>
 *
 * <p>Thread model: main thread only. WalhallaDamageEvent is main-thread.
 * {@link ConcurrentHashMap} is used for defensive safety only.</p>
 */
public final class ComboCounterListener implements Listener {

    private final VisualsConfig config;

    private final Map<UUID, ComboState> states = new ConcurrentHashMap<>();

    public ComboCounterListener(VisualsConfig config) {
        this.config = config;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWalhallaDamage(WalhallaDamageEvent event) {
        if (config != null && !config.comboCounterEnabled()) return;
        Player attacker = event.getAttacker();
        if (attacker == null) return;
        if (event.getFinalDamage() <= 0.1) return;

        long now = System.currentTimeMillis();
        long window = config != null ? config.comboCounterWindowMs()
                                     : VisualsConfig.DEFAULT_COMBO_COUNTER_WINDOW_MS;
        int minHits = config != null ? config.comboCounterMinHits()
                                     : VisualsConfig.DEFAULT_COMBO_COUNTER_MIN_HITS;

        UUID id = attacker.getUniqueId();
        ComboState st = states.computeIfAbsent(id, k -> new ComboState());
        if (now - st.lastHitMs > window) st.count = 0;
        st.count += 1;
        st.lastHitMs = now;

        if (st.count >= minHits) popTitle(attacker, st.count);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private void popTitle(Player p, int count) {
        NamedTextColor color;
        float pitch;
        if (count >= 10) {
            color = NamedTextColor.RED;
            pitch = 1.6f;
        } else if (count >= 6) {
            color = NamedTextColor.GOLD;
            pitch = 1.3f;
        } else {
            color = NamedTextColor.YELLOW;
            pitch = 1.0f;
        }

        Component titleText = Component.text("x" + count + " COMBO!", color)
                .decorate(TextDecoration.BOLD);
        Title.Times times = Title.Times.times(
                Duration.ofMillis(50),
                Duration.ofMillis(500),
                Duration.ofMillis(200));

        p.showTitle(Title.title(Component.empty(), titleText, times));
        p.playSound(p.getLocation(),
                Sound.BLOCK_NOTE_BLOCK_BELL, SoundCategory.PLAYERS, 0.5f, pitch);
    }

    private static final class ComboState {
        int count = 0;
        long lastHitMs = 0L;
    }
}
