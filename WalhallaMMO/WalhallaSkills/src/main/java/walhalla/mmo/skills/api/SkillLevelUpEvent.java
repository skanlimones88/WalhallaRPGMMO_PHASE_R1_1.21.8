package walhalla.mmo.skills.api;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired when a player's individual skill reaches a new level.
 * Cancelling prevents the level-up title/sound notification.
 */
public class SkillLevelUpEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final String skillId;
    private final int newLevel;
    private boolean cancelled = false;

    public SkillLevelUpEvent(Player player, String skillId, int newLevel) {
        this.player = player;
        this.skillId = skillId;
        this.newLevel = newLevel;
    }

    public Player getPlayer()  { return player; }
    public String getSkillId() { return skillId; }
    public int getNewLevel()   { return newLevel; }

    @Override public boolean isCancelled()           { return cancelled; }
    @Override public void setCancelled(boolean c)    { cancelled = c; }
    @Override public HandlerList getHandlers()       { return HANDLERS; }
    public static HandlerList getHandlerList()       { return HANDLERS; }
}
