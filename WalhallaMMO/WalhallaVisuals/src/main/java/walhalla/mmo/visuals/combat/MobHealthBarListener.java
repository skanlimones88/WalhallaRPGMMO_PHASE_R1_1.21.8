package walhalla.mmo.visuals.combat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import walhalla.mmo.combat.api.events.WalhallaDamageEvent;
import walhalla.mmo.visuals.config.VisualsConfig;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Floating health bar overlay — the single most iconic MMO damage-feedback
 * signal. When a mob takes a hit, its {@code customName} becomes a bar
 * {@code ▰▰▰▱▱▱} + numeric HP, visible for a few seconds before the original
 * name is restored. Colour transitions:
 * <ul>
 *   <li>GREEN  ≥ 60% HP</li>
 *   <li>YELLOW ≥ 30% HP</li>
 *   <li>RED    &lt; 30% HP</li>
 * </ul>
 *
 * <p>Implementation notes:</p>
 * <ul>
 *   <li>Drives off {@link WalhallaDamageEvent} @MONITOR so we see the <em>final</em>
 *       post-mitigation damage — lines up exactly with the floating damage
 *       number the player already sees.</li>
 *   <li>Original {@code customName()} + visibility state are stashed per-entity
 *       keyed by UUID; the timeout reset task restores them verbatim.</li>
 *   <li>Death path clears the stash before vanilla clears the entity so the
 *       "Mob — 0/100" overlay doesn't flash for a tick before despawn.</li>
 *   <li>Player victims are skipped — we have dedicated nameplates for them.</li>
 *   <li>Every config knob (enabled, duration, length, symbols) comes from
 *       {@link VisualsConfig}; a hot reload picks up the change the next tick.</li>
 * </ul>
 *
 * <p>Inspired by the {@code damageIndicator-tom} reference implementation;
 * rewritten to plug into WalhallaDamageEvent and the typed VisualsConfig so
 * server operators get a single source of truth for every visual toggle.</p>
 */
public final class MobHealthBarListener implements Listener {

    private final JavaPlugin plugin;
    private final VisualsConfig config;

    /** Per-entity snapshot of the name to restore when the health-bar TTL elapses. */
    private final Map<UUID, NameSnapshot> snapshots = new ConcurrentHashMap<>();
    /** Active timeout task per entity, cancelled when a fresh hit extends the TTL. */
    private final Map<UUID, BukkitTask> resetTasks = new ConcurrentHashMap<>();

    public MobHealthBarListener(JavaPlugin plugin, VisualsConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Damage → refresh bar
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(WalhallaDamageEvent event) {
        if (config != null && !config.mobHealthBarEnabled()) return;

        Entity victim = event.getVictim();
        if (!(victim instanceof LivingEntity living)) return;
        if (victim instanceof Player) return; // dedicated nameplate renderer handles players

        double finalDmg = event.getFinalDamage();
        if (finalDmg <= 0.0) return;

        var maxAttr = living.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = maxAttr != null ? maxAttr.getValue() : living.getHealth();
        if (maxHp <= 0.0) return;

        double remaining = Math.max(0.0, living.getHealth() - finalDmg);
        applyBar(living, remaining, maxHp);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Cleanup
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        UUID id = event.getEntity().getUniqueId();
        NameSnapshot snap = snapshots.remove(id);
        BukkitTask pending = resetTasks.remove(id);
        if (pending != null) {
            try { pending.cancel(); } catch (IllegalStateException ignored) {}
        }
        if (snap != null) {
            // Restore original so the death drop screen doesn't show the bar.
            LivingEntity victim = event.getEntity();
            victim.customName(snap.originalName);
            victim.setCustomNameVisible(snap.originalVisible);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Internals
    // ─────────────────────────────────────────────────────────────────────────

    private void applyBar(LivingEntity entity, double current, double max) {
        UUID id = entity.getUniqueId();

        // Stash original once per hit-streak — don't overwrite if we already have one.
        snapshots.computeIfAbsent(id, k -> new NameSnapshot(
                entity.customName(), entity.isCustomNameVisible()));

        entity.customName(buildBarComponent(entity, current, max));
        entity.setCustomNameVisible(true);

        // Extend the timeout — cancel the old reset task, schedule a new one.
        BukkitTask prior = resetTasks.remove(id);
        if (prior != null) {
            try { prior.cancel(); } catch (IllegalStateException ignored) {}
        }

        long ttl = config != null ? config.mobHealthBarDurationTicks()
                                  : VisualsConfig.DEFAULT_MOB_HEALTH_BAR_DURATION_TICKS;
        if (ttl <= 0L) ttl = 80L;

        BukkitTask reset = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            NameSnapshot snap = snapshots.remove(id);
            resetTasks.remove(id);
            if (snap == null || !entity.isValid() || entity.isDead()) return;
            entity.customName(snap.originalName);
            entity.setCustomNameVisible(snap.originalVisible);
        }, ttl);
        resetTasks.put(id, reset);
    }

    private Component buildBarComponent(LivingEntity entity, double current, double max) {
        int length = config != null ? config.mobHealthBarLength()
                                    : VisualsConfig.DEFAULT_MOB_HEALTH_BAR_LENGTH;
        if (length < 4) length = 4;
        char filled = config != null ? config.mobHealthBarFilled()
                                     : VisualsConfig.DEFAULT_MOB_HEALTH_BAR_FILLED;
        char empty  = config != null ? config.mobHealthBarEmpty()
                                     : VisualsConfig.DEFAULT_MOB_HEALTH_BAR_EMPTY;

        double pct = Math.max(0.0, Math.min(1.0, current / max));
        int lit = (int) Math.round(pct * length);
        int dark = length - lit;

        TextColor barColor = pct >= 0.60 ? NamedTextColor.GREEN
                : pct >= 0.30 ? NamedTextColor.YELLOW
                : NamedTextColor.RED;

        StringBuilder bar = new StringBuilder(length);
        for (int i = 0; i < lit; i++) bar.append(filled);
        for (int i = 0; i < dark; i++) bar.append(empty);

        String label = entity.getName();
        int curHp = (int) Math.ceil(current);
        int maxHp = (int) Math.ceil(max);

        return Component.text(label, NamedTextColor.WHITE)
                .append(Component.text("  ", NamedTextColor.GRAY))
                .append(Component.text(bar.toString(), barColor))
                .append(Component.text("  " + curHp + "/" + maxHp, NamedTextColor.GRAY));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Types
    // ─────────────────────────────────────────────────────────────────────────

    private record NameSnapshot(Component originalName, boolean originalVisible) { }
}
