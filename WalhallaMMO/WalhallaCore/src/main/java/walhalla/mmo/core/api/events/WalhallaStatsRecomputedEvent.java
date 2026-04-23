package walhalla.mmo.core.api.events;

import org.bukkit.entity.LivingEntity;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import walhalla.mmo.core.stats.Stat;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Fired by WalhallaCore after a mass stat invalidation for a single entity.
 *
 * <p>Listeners (HUD, action-bar coordinator, PlaceholderAPI cache, scoreboards) can
 * use this to re-read stats that may have changed. It is fired <em>after</em> the
 * cache has been wiped for the relevant stats, so listeners may freely call
 * {@code AccumulativeStatManager.get(...)} during handling.</p>
 *
 * <p>The {@link #dirty} set contains the stats that actually had a cached value and
 * were therefore dropped — an empty set means "no cached stats existed" but the
 * event still fires (e.g. after a first-time equip before the cache warms).</p>
 */
public class WalhallaStatsRecomputedEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final LivingEntity entity;
    private final Set<Stat> dirty;

    public WalhallaStatsRecomputedEvent(LivingEntity entity, Set<Stat> dirty) {
        this.entity = entity;
        this.dirty = dirty == null || dirty.isEmpty()
            ? Collections.emptySet()
            : Collections.unmodifiableSet(EnumSet.copyOf(dirty));
    }

    public LivingEntity getEntity() { return entity; }
    public Set<Stat> getDirtyStats() { return dirty; }

    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
