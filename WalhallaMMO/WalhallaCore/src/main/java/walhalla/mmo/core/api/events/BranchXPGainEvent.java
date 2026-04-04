package walhalla.mmo.core.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import walhalla.mmo.core.api.player.Branch;

public class BranchXPGainEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final Branch branch;
    private long amount;
    private boolean cancelled = false;

    public BranchXPGainEvent(Player player, Branch branch, long amount) {
        this.player = player;
        this.branch = branch;
        this.amount = amount;
    }

    public Player getPlayer() { return player; }
    public Branch getBranch() { return branch; }
    public long getAmount() { return amount; }
    public void setAmount(long amount) { this.amount = Math.max(0, amount); }

    @Override public boolean isCancelled() { return cancelled; }
    @Override public void setCancelled(boolean cancel) { this.cancelled = cancel; }
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
