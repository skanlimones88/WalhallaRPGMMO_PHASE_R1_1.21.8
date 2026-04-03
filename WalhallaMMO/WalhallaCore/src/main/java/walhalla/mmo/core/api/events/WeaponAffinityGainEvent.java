package walhalla.mmo.core.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

public class WeaponAffinityGainEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final String weaponKey;
    private int amount;
    private boolean cancelled = false;

    public WeaponAffinityGainEvent(Player player, String weaponKey, int amount) {
        this.player = player;
        this.weaponKey = weaponKey;
        this.amount = amount;
    }

    public Player getPlayer() { return player; }
    public String getWeaponKey() { return weaponKey; }
    public int getAmount() { return amount; }
    public void setAmount(int amount) { this.amount = Math.max(0, amount); }

    @Override public boolean isCancelled() { return cancelled; }
    @Override public void setCancelled(boolean cancel) { this.cancelled = cancel; }
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
