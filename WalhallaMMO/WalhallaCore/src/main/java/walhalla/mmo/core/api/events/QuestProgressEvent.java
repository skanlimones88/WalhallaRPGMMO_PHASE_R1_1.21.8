package walhalla.mmo.core.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

/**
 * Generic cross-module quest progress signal.
 *
 * <p>Type is intentionally string-based so Core stays independent from
 * WalhallaQuests enums. Quests module maps the value to its ObjectiveType.
 */
public class QuestProgressEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID playerUuid;
    private final String typeName;
    private final String targetId;
    private final int amount;

    public QuestProgressEvent(UUID playerUuid, String typeName, String targetId, int amount) {
        this.playerUuid = playerUuid;
        this.typeName = typeName;
        this.targetId = targetId == null ? "any" : targetId;
        this.amount = Math.max(0, amount);
    }

    public UUID getPlayerUuid() {
        return playerUuid;
    }

    public String getTypeName() {
        return typeName;
    }

    public String getTargetId() {
        return targetId;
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
