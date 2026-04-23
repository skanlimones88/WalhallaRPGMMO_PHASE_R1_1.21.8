package walhalla.mmo.bosses.api.events;

import org.bukkit.Location;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import walhalla.mmo.bosses.model.ActiveBoss;
import walhalla.mmo.bosses.model.BossDefinition;

/**
 * Fired on the main thread immediately after a boss has been spawned and
 * registered with {@code BossManager}. Cross-module consumers (e.g.
 * WalhallaVisuals) use this to drive boss intro cinematics, boss bars, or
 * telemetry without reaching back into the bosses module.
 */
public final class BossSpawnEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final ActiveBoss activeBoss;

    public BossSpawnEvent(ActiveBoss activeBoss) {
        this.activeBoss = activeBoss;
    }

    public ActiveBoss getActiveBoss() { return activeBoss; }
    public BossDefinition getDefinition() { return activeBoss.definition; }
    public Location getLocation() { return activeBoss.entity.getLocation(); }

    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
