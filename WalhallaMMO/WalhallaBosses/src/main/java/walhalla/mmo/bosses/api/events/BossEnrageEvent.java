package walhalla.mmo.bosses.api.events;

import org.bukkit.Location;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import walhalla.mmo.bosses.model.ActiveBoss;
import walhalla.mmo.bosses.model.BossDefinition;

/**
 * Fired on the main thread the tick a boss flips to its enraged state (when
 * {@code aliveSeconds >= definition.enrageAfterSeconds}). Cross-module consumers
 * (e.g. {@code WalhallaVisuals}) use this to drive an enrage cinematic — red
 * shockwave ring, growl, brief title flash — without reaching back into the
 * bosses module.
 */
public final class BossEnrageEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final ActiveBoss activeBoss;

    public BossEnrageEvent(ActiveBoss activeBoss) {
        this.activeBoss = activeBoss;
    }

    public ActiveBoss getActiveBoss() { return activeBoss; }
    public BossDefinition getDefinition() { return activeBoss.definition; }
    public Location getLocation() { return activeBoss.entity.getLocation(); }

    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
