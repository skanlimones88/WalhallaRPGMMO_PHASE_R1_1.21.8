package walhalla.mmo.visuals.spells;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import walhalla.mmo.spells.SpellCooldownManager;
import walhalla.mmo.spells.SpellRegistry;
import walhalla.mmo.spells.model.SpellDefinition;
import walhalla.mmo.visuals.config.VisualsConfig;
import walhalla.mmo.visuals.hud.ActionBarCoordinator;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Spell cooldown ticker — posts a short "✦ {Spell} ready" action-bar line the
 * instant a spell transitions off cooldown. Since WalhallaMMO spells are cast
 * instantly (no cast time), a traditional cast bar is pointless; instead we
 * surface the much more actionable signal: <em>your spell is back</em>.
 *
 * <p>Implementation: on every tick interval, snapshot the current active
 * cooldowns for each online player via {@link SpellCooldownManager#getActiveCooldowns(UUID)}
 * and diff against the previous snapshot. Any spell IDs that were active
 * before but aren't now fire a READY notification through the action-bar
 * coordinator at {@link ActionBarCoordinator.Priority#CAST} priority.</p>
 *
 * <p>Only constructed when WalhallaSpells is present — the caller must gate
 * instantiation so the spells package never resolves on servers without it.</p>
 */
public final class SpellCooldownTicker implements Listener {

    private static final int READY_TTL_TICKS = 40;

    private final JavaPlugin plugin;
    private final VisualsConfig config;
    private final ActionBarCoordinator actionBar;
    private final SpellCooldownManager cooldownManager;
    private final SpellRegistry spellRegistry;

    /** Previous tick's active-cooldown spell IDs per player. */
    private final Map<UUID, Set<String>> lastActive = new HashMap<>();

    private BukkitTask task;

    public SpellCooldownTicker(JavaPlugin plugin,
                               VisualsConfig config,
                               ActionBarCoordinator actionBar,
                               SpellCooldownManager cooldownManager,
                               SpellRegistry spellRegistry) {
        this.plugin          = plugin;
        this.config          = config;
        this.actionBar       = actionBar;
        this.cooldownManager = cooldownManager;
        this.spellRegistry   = spellRegistry;
    }

    public void start() {
        if (task != null) return;
        if (config != null && !config.spellCooldownTickerEnabled()) return;
        long period = config != null ? config.spellCooldownTickerInterval() : 10L;
        if (period <= 0L) period = 10L;
        task = plugin.getServer().getScheduler()
                .runTaskTimer(plugin, this::tick, period, period);
    }

    public void stop() {
        if (task != null) {
            try { task.cancel(); } catch (IllegalStateException ignored) {}
            task = null;
        }
        lastActive.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        lastActive.remove(event.getPlayer().getUniqueId());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Tick
    // ─────────────────────────────────────────────────────────────────────────

    private void tick() {
        if (config != null && !config.spellCooldownTickerEnabled()) return;
        if (cooldownManager == null || actionBar == null) return;

        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            Map<String, Long> active = cooldownManager.getActiveCooldowns(uuid);
            Set<String> current = active.isEmpty() ? Set.of() : new HashSet<>(active.keySet());
            Set<String> previous = lastActive.getOrDefault(uuid, Set.of());

            // Anything in previous but not in current finished cooling down.
            for (String spellId : previous) {
                if (!current.contains(spellId)) {
                    postReady(player, spellId);
                }
            }

            if (current.isEmpty()) {
                lastActive.remove(uuid);
            } else {
                lastActive.put(uuid, current);
            }
        }
    }

    private void postReady(Player player, String spellId) {
        String name = spellRegistry != null
                ? spellRegistry.get(spellId).map(d -> d.displayName).orElse(spellId)
                : spellId;
        Component line = Component.text("✦ ", NamedTextColor.AQUA)
                .append(Component.text(name, NamedTextColor.WHITE))
                .append(Component.text(" ready", NamedTextColor.GRAY));
        actionBar.post(player, ActionBarCoordinator.Priority.CAST, line, READY_TTL_TICKS);
    }
}
