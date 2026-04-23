package walhalla.mmo.bosses.api.events;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import walhalla.mmo.bosses.model.ActiveBoss;
import walhalla.mmo.bosses.model.BossDefinition;

import java.util.UUID;

/**
 * Fired on the main thread immediately after a boss has been killed and its
 * rewards distributed, but before the entity is fully despawned. Cross-module
 * consumers (e.g. {@code WalhallaVisuals}) use this to drive boss-death
 * cinematics — title card, layered explosion, server-wide announcement — without
 * reaching back into the bosses module.
 */
public final class BossDeathEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final ActiveBoss activeBoss;
    private final Location deathLocation;
    private final UUID finalKillerUuid;

    public BossDeathEvent(ActiveBoss activeBoss, Location deathLocation, UUID finalKillerUuid) {
        this.activeBoss = activeBoss;
        this.deathLocation = deathLocation;
        this.finalKillerUuid = finalKillerUuid;
    }

    public ActiveBoss getActiveBoss() { return activeBoss; }
    public BossDefinition getDefinition() { return activeBoss.definition; }
    public Location getLocation() { return deathLocation; }
    public UUID getFinalKillerUuid() { return finalKillerUuid; }

    /** Convenience — resolves the final killer if still online, else {@code null}. */
    public Player getFinalKiller() {
        if (finalKillerUuid == null) return null;
        return org.bukkit.Bukkit.getPlayer(finalKillerUuid);
    }

    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
