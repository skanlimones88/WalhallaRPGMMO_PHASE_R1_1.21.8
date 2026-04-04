package walhalla.mmo.core.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

/**
 * Cross-module signal for advancing a daily objective.
 *
 * <p>Objective type is string-based so Core remains decoupled from
 * WalhallaEvents enum ownership.
 */
public class DailyObjectiveIncrementEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID playerUuid;
    private final String objectiveType;
    private final int amount;

    public DailyObjectiveIncrementEvent(UUID playerUuid, String objectiveType, int amount) {
        this.playerUuid = playerUuid;
        this.objectiveType = objectiveType;
        this.amount = Math.max(0, amount);
    }

    public UUID getPlayerUuid() {
        return playerUuid;
    }

    public String getObjectiveType() {
        return objectiveType;
    }

    public int getAmount() {
        return amount;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
