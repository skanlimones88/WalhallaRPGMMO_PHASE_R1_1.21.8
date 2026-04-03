package walhalla.mmo.zones.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import walhalla.mmo.zones.api.Zone;

public class ZoneChangeEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final Zone from;
    private final Zone to;

    public ZoneChangeEvent(Player player, Zone from, Zone to) {
        this.player = player;
        this.from = from;
        this.to = to;
    }

    public Player getPlayer() { return player; }
    public Zone getFrom() { return from; }
    public Zone getTo() { return to; }

    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
