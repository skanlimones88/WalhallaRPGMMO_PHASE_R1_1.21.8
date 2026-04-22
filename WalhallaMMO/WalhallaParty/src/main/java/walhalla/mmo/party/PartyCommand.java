package walhalla.mmo.party;

import walhalla.mmo.party.model.Party;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * /party (alias /p)
 * Subcommands: invite, accept, deny, leave, kick, disband, tp, tpaccept, tpdeny, list, chat
 * Shortcut: /p <message> → sends to party chat if in party
 */
public class PartyCommand implements CommandExecutor, TabCompleter {

    private final PartyManager partyManager;

    public PartyCommand(PartyManager partyManager) {
        this.partyManager = partyManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("§cPlayers only."); return true; }

        // /p <message> shortcut
        if (label.equalsIgnoreCase("p") && args.length > 0
                && !isSubcommand(args[0])) {
            sendPartyChat(p, String.join(" ", args));
            return true;
        }

        if (args.length == 0) { showInfo(p); return true; }

        switch (args[0].toLowerCase()) {
            case "invite"  -> cmdInvite(p, args);
            case "accept"  -> cmdAccept(p);
            case "deny"    -> cmdDeny(p);
            case "leave"   -> cmdLeave(p);
            case "kick"    -> cmdKick(p, args);
            case "disband"   -> cmdDisband(p);
            case "tp"        -> cmdTp(p, args);
            case "tpaccept"  -> cmdTpAccept(p);
            case "tpdeny"    -> cmdTpDeny(p);
            case "list"      -> cmdList(p);
            case "chat"    -> cmdChat(p);
            default        -> {
                // Treat as chat message shortcut regardless of subcommand check
                sendPartyChat(p, String.join(" ", args));
            }
        }
        return true;
    }

    // ── Subcommands ───────────────────────────────────────────────────────────

    private void cmdInvite(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§eUsage: /party invite <player>"); return; }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) { p.sendMessage("§cPlayer not online."); return; }

        switch (partyManager.invite(p, target)) {
            case OK -> {
                p.sendMessage("§7[Party] Invite sent to §e" + target.getName() + "§7.");
                target.sendMessage("§7[Party] §e" + p.getName()
                    + " §7invited you to their party. §f/party accept §7or §f/party deny");
            }
            case SELF             -> p.sendMessage("§cYou can't invite yourself.");
            case ALREADY_IN_PARTY -> p.sendMessage("§cOnly the leader can invite.");
            case TARGET_IN_PARTY  -> p.sendMessage("§c" + target.getName() + " is already in a party.");
            case PARTY_FULL       -> p.sendMessage("§cParty is full (" + Party.MAX_SIZE + " max).");
        }
    }

    private void cmdAccept(Player p) {
        switch (partyManager.accept(p)) {
            case OK -> {
                Party party = partyManager.getParty(p.getUniqueId());
                partyManager.broadcast(party, "§7[Party] §e" + p.getName() + " §7joined the party.");
            }
            case NO_INVITE -> p.sendMessage("§cNo pending invite.");
            case PARTY_FULL -> p.sendMessage("§cParty is now full.");
            case ALREADY_IN_PARTY -> p.sendMessage("§cYou are already in a party.");
            case INVITER_UNAVAILABLE -> p.sendMessage("§cThe party leader is offline or unavailable.");
        }
    }

    private void cmdDeny(Player p) {
        partyManager.denyInvite(p.getUniqueId());
        p.sendMessage("§7Invite declined.");
    }

    private void cmdLeave(Player p) {
        Party party = partyManager.leave(p.getUniqueId());
        if (party == null) { p.sendMessage("§cYou are not in a party."); return; }
        p.sendMessage("§7You left the party.");
        if (party.size() > 0) {
            partyManager.broadcast(party, "§7[Party] §e" + p.getName() + " §7left the party.");
            Player newLeader = Bukkit.getPlayer(party.getLeader());
            if (newLeader != null)
                partyManager.broadcast(party, "§7[Party] §e" + newLeader.getName() + " §7is now the party leader.");
        }
    }

    private void cmdKick(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§eUsage: /party kick <player>"); return; }
        Party party = partyManager.getParty(p.getUniqueId());
        if (party == null || !party.isLeader(p.getUniqueId())) {
            p.sendMessage("§cOnly the leader can kick members."); return;
        }
        UUID target = findMemberUuid(party, args[1]);
        if (target == null) { p.sendMessage("§cPlayer not in party."); return; }
        if (target.equals(p.getUniqueId())) { p.sendMessage("§cUse /party leave to leave."); return; }

        partyManager.kick(p.getUniqueId(), target);
        partyManager.broadcast(party, "§7[Party] §e" + args[1] + " §7was kicked from the party.");
        Player kicked = Bukkit.getPlayer(target);
        if (kicked != null) kicked.sendMessage("§cYou were kicked from the party.");
    }

    private void cmdDisband(Player p) {
        Party party = partyManager.disband(p.getUniqueId());
        if (party == null) { p.sendMessage("§cYou are not the party leader."); return; }
        partyManager.broadcast(party, "§7[Party] The party has been disbanded.");
    }

    private void cmdTp(Player p, String[] args) {
        Party party = partyManager.getParty(p.getUniqueId());
        if (party == null) { p.sendMessage("§cYou are not in a party."); return; }

        // /party tp → request to leader; /party tp <member> → request to specific member
        Player target;
        if (args.length >= 2) {
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null || !party.hasMember(target.getUniqueId())) {
                p.sendMessage("§cPlayer not in your party."); return;
            }
        } else {
            target = Bukkit.getPlayer(party.getLeader());
            if (target == null || target.equals(p)) {
                p.sendMessage("§cLeader is not online or you are the leader."); return;
            }
        }
        if (target.equals(p)) { p.sendMessage("§cCannot teleport to yourself."); return; }

        // BUG-022: send consent request — target must accept
        partyManager.requestTp(p.getUniqueId(), target.getUniqueId());
        p.sendMessage("§7[Party] Teleport request sent to §e" + target.getName() + "§7. Waiting…");
        target.sendMessage("§7[Party] §e" + p.getName()
            + " §7wants to teleport to you. §f/party tpaccept §7or §f/party tpdeny");
    }

    private void cmdTpAccept(Player p) {
        UUID requesterUuid = partyManager.acceptTp(p.getUniqueId());
        if (requesterUuid == null) {
            p.sendMessage("§cNo pending teleport request (or it expired after 30s)."); return;
        }
        Player requester = Bukkit.getPlayer(requesterUuid);
        if (requester == null || !requester.isOnline()) {
            p.sendMessage("§cThe requesting player is no longer online."); return;
        }
        requester.teleport(p.getLocation());
        requester.sendMessage("§7[Party] Teleported to §e" + p.getName() + "§7.");
        p.sendMessage("§7[Party] §e" + requester.getName() + " §7has been teleported to you.");
    }

    private void cmdTpDeny(Player p) {
        UUID requesterUuid = partyManager.denyTp(p.getUniqueId());
        if (requesterUuid != null) {
            Player requester = Bukkit.getPlayer(requesterUuid);
            if (requester != null) requester.sendMessage("§c[Party] " + p.getName() + " denied your teleport request.");
        }
        p.sendMessage("§7[Party] Teleport request denied.");
    }

    private void cmdList(Player p) {
        Party party = partyManager.getParty(p.getUniqueId());
        if (party == null) { p.sendMessage("§cYou are not in a party."); return; }
        p.sendMessage("§6=== Party (" + party.size() + "/" + Party.MAX_SIZE + ") ===");
        for (UUID uuid : party.getMembers()) {
            Player member = Bukkit.getPlayer(uuid);
            String name = member != null ? member.getName() : uuid.toString().substring(0, 8) + "..";
            String role = party.isLeader(uuid) ? " §6[Leader]" : "";
            String chatTag = party.isPartyChatOn(uuid) ? " §7[PC]" : "";
            p.sendMessage("§e" + name + role + chatTag);
        }
    }

    private void cmdChat(Player p) {
        Party party = partyManager.getParty(p.getUniqueId());
        if (party == null) { p.sendMessage("§cYou are not in a party."); return; }
        partyManager.togglePartyChat(p.getUniqueId());
        boolean on = party.isPartyChatOn(p.getUniqueId());
        p.sendMessage("§7Party chat §" + (on ? "aON" : "cOFF") + "§7. "
            + (on ? "Messages will go to party." : "Messages go to global chat."));
    }

    private void sendPartyChat(Player p, String message) {
        Party party = partyManager.getParty(p.getUniqueId());
        if (party == null) { p.sendMessage("§cYou are not in a party."); return; }
        partyManager.broadcast(party, "§7[Party] §e" + p.getName() + "§7: §f" + message);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void showInfo(Player p) {
        Party party = partyManager.getParty(p.getUniqueId());
        if (party == null) {
            p.sendMessage("§7You are not in a party. Use §f/party invite <player> §7to start one.");
            return;
        }
        cmdList(p);
    }

    private UUID findMemberUuid(Party party, String name) {
        for (UUID uuid : party.getMembers()) {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null && online.getName().equalsIgnoreCase(name)) return uuid;
        }
        return null;
    }

    private boolean isSubcommand(String s) {
        return Set.of("invite","accept","deny","leave","kick","disband","tp","tpaccept","tpdeny","list","chat")
            .contains(s.toLowerCase());
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1)
            return List.of("invite","accept","deny","leave","kick","disband","tp","tpaccept","tpdeny","list","chat");
        return Collections.emptyList();
    }
}
