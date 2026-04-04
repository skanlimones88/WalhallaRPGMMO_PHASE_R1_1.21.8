package walhalla.mmo.core.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import walhalla.mmo.core.api.player.Branch;

import java.util.Set;

public class BranchSelectionEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final Set<Branch> branches;
    private boolean cancelled = false;

    public BranchSelectionEvent(Player player, Set<Branch> branches) {
        this.player = player;
        this.branches = branches;
    }

    public Player getPlayer() { return player; }
    public Set<Branch> getBranches() { return branches; }

    @Override public boolean isCancelled() { return cancelled; }
    @Override public void setCancelled(boolean cancel) { this.cancelled = cancel; }
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
