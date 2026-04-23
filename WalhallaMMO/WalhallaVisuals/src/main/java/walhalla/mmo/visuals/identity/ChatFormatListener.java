package walhalla.mmo.visuals.identity;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import walhalla.mmo.core.api.GuildsAPI;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.managers.PlayerDataManager;
import walhalla.mmo.core.managers.XPManager;
import walhalla.mmo.visuals.config.VisualsConfig;

/**
 * Rewrites the chat line via {@link AsyncChatEvent#renderer} to prefix each
 * message with the speaker's primary branch icon, level, and (optionally) guild tag.
 *
 * <p>The message body itself is never mutated — only the rendered wrapper changes.</p>
 */
public final class ChatFormatListener implements Listener {

    private final VisualsConfig config;

    public ChatFormatListener(VisualsConfig config) {
        this.config = config;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (config != null && !config.chatEnabled()) return;
        // Snapshot what we need on the async thread — reading the PlayerProfile
        // cache is safe (ConcurrentHashMap + volatile fields inside the profile).
        // We must NOT touch Bukkit world/entity state here.
        Player sender = event.getPlayer();
        PrefixSnapshot snap = buildSnapshot(sender);

        event.renderer((source, sourceDisplayName, message, viewer) ->
                compose(snap, sender.getName(), message));
    }

    private Component compose(PrefixSnapshot snap, String playerName, Component message) {
        Component line = Component.empty();

        if (snap.guildTag != null && !snap.guildTag.isEmpty()) {
            line = line.append(Component.text("[" + snap.guildTag + "] ", NamedTextColor.GRAY));
        }

        line = line.append(Component.text("[", NamedTextColor.GRAY))
                .append(Component.text("lvl " + snap.level, NamedTextColor.WHITE))
                .append(Component.text("] ", NamedTextColor.GRAY));

        if (snap.branch != null) {
            line = line.append(Component.text(BranchStyle.icon(snap.branch) + " ",
                    BranchStyle.color(snap.branch)));
        }

        return line
                .append(Component.text(playerName, NamedTextColor.WHITE))
                .append(Component.text(": ", NamedTextColor.GRAY))
                .append(message.colorIfAbsent(NamedTextColor.WHITE));
    }

    private PrefixSnapshot buildSnapshot(Player player) {
        WalhallaAPI api;
        try {
            api = WalhallaAPI.get();
        } catch (IllegalStateException ex) {
            return new PrefixSnapshot(null, 0, null);
        }

        PlayerDataManager data = api.getPlayerData();
        XPManager xp = api.getXP();
        PlayerProfile profile = data != null ? data.get(player.getUniqueId()) : null;

        Branch primary = NameplateRenderer.resolvePrimaryBranch(profile, xp);
        int level = profile != null && primary != null ? xp.getBranchLevel(profile, primary) : 0;

        String guildTag = null;
        GuildsAPI guilds = api.getGuilds();
        if (guilds != null) {
            guildTag = guilds.getPlayerGuildTag(player.getUniqueId());
        }
        return new PrefixSnapshot(primary, level, guildTag);
    }

    private record PrefixSnapshot(Branch branch, int level, String guildTag) {}
}
