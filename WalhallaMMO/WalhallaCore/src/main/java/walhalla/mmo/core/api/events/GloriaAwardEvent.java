package walhalla.mmo.core.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

/**
 * Cross-module signal for awarding Gloria.
 */
public class GloriaAwardEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID playerUuid;
    private final long amount;
    private final String reason;

    public GloriaAwardEvent(UUID playerUuid, long amount, String reason) {
        this.playerUuid = playerUuid;
        this.amount = Math.max(0L, amount);
        this.reason = reason == null ? "unspecified" : reason;
    }

    public UUID getPlayerUuid() {
        return playerUuid;
    }

    public long getAmount() {
        return amount;
    }

    public String getReason() {
        return reason;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
