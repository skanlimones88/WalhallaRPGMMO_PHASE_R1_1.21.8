package walhalla.mmo.party;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.party.model.Party;

import java.util.UUID;

/**
 * Shares kill XP with nearby party members through the integration event bus.
 */
public class PartyMobKillListener implements Listener {

    private final PartyManager partyManager;
    private final JavaPlugin plugin;

    public PartyMobKillListener(PartyManager partyManager, JavaPlugin plugin) {
        this.partyManager = partyManager;
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobKill(WalhallaMobKillEvent event) {
        if (!plugin.getConfig().getBoolean("integration.mob-kill.share-xp.enabled", true)) return;

        Branch branch = event.getBranch();
        if (branch == null) return;

        long baseXp = event.getBranchXpReward();
        if (baseXp <= 0) return;

        Party party = partyManager.getParty(event.getKiller().getUniqueId());
        if (party == null || party.size() <= 1) return;

        double ratio = clamp(
            plugin.getConfig().getDouble("integration.mob-kill.share-xp.ratio", 0.35D),
            0.0D, 1.0D
        );
        long sharedXp = Math.round(baseXp * ratio);
        if (sharedXp <= 0) return;

        int radius = plugin.getConfig().getInt("integration.mob-kill.share-xp.radius", 48);
        int radiusSq = radius * radius;

        Player killer = event.getKiller();
        Location killerLoc = killer.getLocation();
        int recipients = 0;

        for (UUID memberId : party.getMembers()) {
            if (memberId.equals(killer.getUniqueId())) continue;
            Player member = Bukkit.getPlayer(memberId);
            if (member == null || !member.isOnline()) continue;
            if (!member.getWorld().equals(killer.getWorld())) continue;
            if (member.getLocation().distanceSquared(killerLoc) > radiusSq) continue;
            PlayerProfile memberProfile = WalhallaAPI.get().getPlayerData().get(member);
            if (memberProfile == null || !memberProfile.hasBranch(branch)) continue;

            boolean applied = WalhallaAPI.get().getBranch().grantXPChecked(member, branch, sharedXp);
            if (applied) {
                member.sendActionBar(Component.text(
                    "§b[Party] §f+" + sharedXp + " XP §7[§e" + branch.getDisplayName() + "§7]"
                ));
                recipients++;
            }
        }

        // Killer reward feedback is handled by combat/visual systems.
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
