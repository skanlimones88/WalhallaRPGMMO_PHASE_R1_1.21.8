package walhalla.mmo.core.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/**
 * Fired on the main thread when a player joins for the very first time.
 * Other plugins (e.g. WalhallaMenu) listen to this to trigger onboarding flows
 * like the branch selection GUI — without creating a circular dependency on WalhallaCore.
 */
public class PlayerFirstJoinEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    public PlayerFirstJoinEvent(Player player) {
        super(player);
    }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }

    public static HandlerList getHandlerList() { return HANDLERS; }
}
