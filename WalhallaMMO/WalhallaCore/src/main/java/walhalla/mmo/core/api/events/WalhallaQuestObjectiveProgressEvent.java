package walhalla.mmo.core.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

/**
 * Fired when a quest objective is advanced for a player.
 */
public class WalhallaQuestObjectiveProgressEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID playerUuid;
    private final String questId;
    private final int objectiveIndex;
    private final String objectiveType;
    private final String targetId;
    private final int progress;
    private final int required;
    private final boolean questCompleted;

    public WalhallaQuestObjectiveProgressEvent(
        UUID playerUuid,
        String questId,
        int objectiveIndex,
        String objectiveType,
        String targetId,
        int progress,
        int required,
        boolean questCompleted
    ) {
        this.playerUuid = playerUuid;
        this.questId = questId;
        this.objectiveIndex = objectiveIndex;
        this.objectiveType = objectiveType;
        this.targetId = targetId;
        this.progress = progress;
        this.required = required;
        this.questCompleted = questCompleted;
    }

    public UUID getPlayerUuid() {
        return playerUuid;
    }

    public String getQuestId() {
        return questId;
    }

    public int getObjectiveIndex() {
        return objectiveIndex;
    }

    public String getObjectiveType() {
        return objectiveType;
    }

    public String getTargetId() {
        return targetId;
    }

    public int getProgress() {
        return progress;
    }

    public int getRequired() {
        return required;
    }

    public boolean isQuestCompleted() {
        return questCompleted;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
