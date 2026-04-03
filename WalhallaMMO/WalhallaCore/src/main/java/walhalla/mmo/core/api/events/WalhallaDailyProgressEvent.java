package walhalla.mmo.core.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

/**
 * Fired when a daily objective progresses or is claimed.
 */
public class WalhallaDailyProgressEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID playerUuid;
    private final String objectiveType;
    private final int progress;
    private final int target;
    private final boolean claimed;

    public WalhallaDailyProgressEvent(UUID playerUuid, String objectiveType, int progress, int target, boolean claimed) {
        this.playerUuid = playerUuid;
        this.objectiveType = objectiveType;
        this.progress = progress;
        this.target = target;
        this.claimed = claimed;
    }

    public UUID getPlayerUuid() {
        return playerUuid;
    }

    public String getObjectiveType() {
        return objectiveType;
    }

    public int getProgress() {
        return progress;
    }

    public int getTarget() {
        return target;
    }

    public boolean isClaimed() {
        return claimed;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
