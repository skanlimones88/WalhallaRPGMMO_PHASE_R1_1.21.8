package walhalla.mmo.core.stats.listeners;

import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.core.api.events.BranchXPGainEvent;
import walhalla.mmo.core.api.events.WalhallaStatsRecomputedEvent;
import walhalla.mmo.core.stats.AccumulativeStatManager;
import walhalla.mmo.core.stats.Stat;

import java.util.Set;

/**
 * Bukkit listener that wipes the {@link AccumulativeStatManager} cache whenever
 * anything that could change an entity's computed stats happens, then fires a
 * {@link WalhallaStatsRecomputedEvent} one tick later so downstream listeners
 * (HUD, action-bar) can re-read fresh values.
 *
 * <p>Handled signals:</p>
 * <ul>
 *   <li>{@link PlayerItemHeldEvent} — hotbar slot switch (changes mainhand stats)</li>
 *   <li>{@link PlayerInventorySlotChangeEvent} — Paper event, fires for armor swaps and
 *       inventory moves (covers our PDC-stat equipment source)</li>
 *   <li>{@link EntityPotionEffectEvent} — adding, removing or refreshing effects</li>
 *   <li>{@link BranchXPGainEvent} on MONITOR — branch XP gain may have triggered a
 *       level-up, and level-dependent sources change.</li>
 *   <li>{@link PlayerRespawnEvent} — equipment reset after respawn</li>
 *   <li>{@link PlayerJoinEvent} — profile reload; stats need a fresh compute</li>
 * </ul>
 *
 * <p>All handlers run on the main thread (Bukkit dispatch). The "1-tick deferred
 * recompute event" pattern matches Athlaeos's {@code ValhallaUpdatedStatsEvent} — it
 * lets listeners (including XP/level) finish their own MONITOR pass before the HUD
 * re-reads.</p>
 */
public final class StatsInvalidationListener implements Listener {

    private final Plugin plugin;
    private final AccumulativeStatManager statManager;

    public StatsInvalidationListener(Plugin plugin, AccumulativeStatManager statManager) {
        this.plugin = plugin;
        this.statManager = statManager;
    }

    // ── Equipment ──────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeldSlotChange(PlayerItemHeldEvent event) {
        scheduleInvalidate(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventorySlotChange(PlayerInventorySlotChangeEvent event) {
        // Fires for armor/hotbar/etc. Paper-specific.
        scheduleInvalidate(event.getPlayer());
    }

    // ── Potion effects ─────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPotionEffect(EntityPotionEffectEvent event) {
        if (event.getEntity() instanceof LivingEntity le) {
            scheduleInvalidate(le);
        }
    }

    // ── Branch XP → possible level-up ──────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBranchXpGain(BranchXPGainEvent event) {
        // Deferred 1 tick anyway, but also let XPManager finish mutating the profile.
        scheduleInvalidate(event.getPlayer());
    }

    // ── Lifecycle ──────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        scheduleInvalidate(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        scheduleInvalidate(event.getPlayer());
    }

    // ── Internals ──────────────────────────────────────────────────────────

    private void scheduleInvalidate(LivingEntity entity) {
        if (entity == null) return;
        // Invalidate immediately — cheap, and callers on the same tick after this
        // listener would otherwise read stale cached values.
        Set<Stat> dirty = statManager.invalidate(entity);
        if (!entity.isValid()) return;
        // Fire recomputed-event one tick later so MONITOR handlers on the same source
        // event can finish mutating the profile / equipment first.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!entity.isValid()) return;
            // Cancel wakeup if the entity despawned/left between scheduling and run.
            if (entity instanceof Player p && !p.isOnline()) return;
            plugin.getServer().getPluginManager().callEvent(
                new WalhallaStatsRecomputedEvent(entity, dirty));
        });
    }
}
