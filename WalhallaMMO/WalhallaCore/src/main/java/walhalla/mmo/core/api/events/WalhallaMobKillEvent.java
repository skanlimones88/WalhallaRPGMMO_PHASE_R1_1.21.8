package walhalla.mmo.core.api.events;

import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import walhalla.mmo.core.api.player.Branch;

/**
 * Fired when a player kills a non-player living entity.
 *
 * <p>This event is the combat-to-systems integration point used by Quests,
 * Economy, Party, Zones and Visuals to react to mob kills in one place.
 */
public class WalhallaMobKillEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player killer;
    private final LivingEntity victim;
    private final EntityType victimType;
    private final Location deathLocation;
    private final String weaponKey;

    /** Combat branch inferred from weapon key (may be null). */
    private Branch branch;

    /** Mutable reward channels for downstream systems. */
    private long branchXpReward;
    private long wcoinReward;
    /** WCRAFT granted to the killer on mob death — sources the second-currency loop for combat branches. */
    private long wcraftReward;
    private final long baseBranchXpReward;
    private final long baseWcoinReward;
    private final long baseWcraftReward;

    /** Optional zone context filled by zone modules (null until resolved). */
    private String zoneId;
    private String zoneName;
    private String zoneType;

    private boolean cancelled = false;

    public WalhallaMobKillEvent(Player killer, LivingEntity victim, String weaponKey,
                                Branch branch, long branchXpReward, long wcoinReward) {
        this(killer, victim, weaponKey, branch, branchXpReward, wcoinReward, 0L);
    }

    public WalhallaMobKillEvent(Player killer, LivingEntity victim, String weaponKey,
                                Branch branch, long branchXpReward, long wcoinReward,
                                long wcraftReward) {
        this.killer = killer;
        this.victim = victim;
        this.victimType = victim.getType();
        this.deathLocation = victim.getLocation().clone();
        this.weaponKey = weaponKey;
        this.branch = branch;
        this.branchXpReward = Math.max(0L, branchXpReward);
        this.wcoinReward = Math.max(0L, wcoinReward);
        this.wcraftReward = Math.max(0L, wcraftReward);
        this.baseBranchXpReward = this.branchXpReward;
        this.baseWcoinReward = this.wcoinReward;
        this.baseWcraftReward = this.wcraftReward;
    }

    public Player getKiller() {
        return killer;
    }

    public LivingEntity getVictim() {
        return victim;
    }

    public EntityType getVictimType() {
        return victimType;
    }

    public Location getDeathLocation() {
        return deathLocation.clone();
    }

    public String getWeaponKey() {
        return weaponKey;
    }

    public Branch getBranch() {
        return branch;
    }

    public void setBranch(Branch branch) {
        this.branch = branch;
    }

    public long getBranchXpReward() {
        return branchXpReward;
    }

    public void setBranchXpReward(long branchXpReward) {
        this.branchXpReward = Math.max(0L, branchXpReward);
    }

    public long getWcoinReward() {
        return wcoinReward;
    }

    public void setWcoinReward(long wcoinReward) {
        this.wcoinReward = Math.max(0L, wcoinReward);
    }

    public long getBaseBranchXpReward() {
        return baseBranchXpReward;
    }

    public long getBaseWcoinReward() {
        return baseWcoinReward;
    }

    public long getWcraftReward() {
        return wcraftReward;
    }

    public void setWcraftReward(long wcraftReward) {
        this.wcraftReward = Math.max(0L, wcraftReward);
    }

    public long getBaseWcraftReward() {
        return baseWcraftReward;
    }

    public String getZoneId() {
        return zoneId;
    }

    public String getZoneName() {
        return zoneName;
    }

    public String getZoneType() {
        return zoneType;
    }

    public void setZoneContext(String zoneId, String zoneName, String zoneType) {
        this.zoneId = zoneId;
        this.zoneName = zoneName;
        this.zoneType = zoneType;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
