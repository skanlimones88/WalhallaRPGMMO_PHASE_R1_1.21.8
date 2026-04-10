package walhalla.mmo.party;

import walhalla.mmo.party.model.Party;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public class PartyListener implements Listener {

    private final PartyManager partyManager;

    public PartyListener(PartyManager partyManager) {
        this.partyManager = partyManager;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        partyManager.onPlayerJoin(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Party party = partyManager.onPlayerQuit(event.getPlayer().getUniqueId());
        if (party == null) return;

        String name = event.getPlayer().getName();
        if (party.size() == 0) {
            // Party was disbanded (everyone gone or last member left)
            return;
        }
        partyManager.broadcast(party, "§7[Party] §e" + name + " §7has left the party.");
        // Announce new leader if changed
        Player newLeader = Bukkit.getPlayer(party.getLeader());
        if (newLeader != null && !newLeader.getUniqueId().equals(event.getPlayer().getUniqueId())) {
            partyManager.broadcast(party, "§7[Party] §e" + newLeader.getName() + " §7is now the party leader.");
        }
    }

    /**
     * Intercept chat for party chat mode.
     * If a player has party chat on, redirect message to party only.
     */
    @SuppressWarnings("deprecation")
    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        Player p = event.getPlayer();
        Party party = partyManager.getParty(p.getUniqueId());
        if (party == null || !party.isPartyChatOn(p.getUniqueId())) return;

        event.setCancelled(true);
        String msg = "§7[Party] §e" + p.getName() + "§7: §f" + event.getMessage();
        partyManager.broadcast(party, msg);
    }
}
