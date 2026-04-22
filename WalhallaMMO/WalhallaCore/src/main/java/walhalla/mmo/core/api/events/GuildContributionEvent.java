package walhalla.mmo.core.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

/**
 * Fired when a guild member performs an action that awards GEXP to their guild.
 * Consumed by WalhallaGuilds' GuildXPListener.
 */
public class GuildContributionEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID contributorUuid;
    private final String contributionKind;

    public GuildContributionEvent(UUID contributorUuid, String contributionKind) {
        this.contributorUuid = contributorUuid;
        this.contributionKind = contributionKind;
    }

    public UUID getContributorUuid()    { return contributorUuid; }
    public String getContributionKind() { return contributionKind; }

    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
