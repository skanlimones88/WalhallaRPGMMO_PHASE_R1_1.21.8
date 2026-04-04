package walhalla.mmo.events.commands;

import walhalla.mmo.events.gloria.GloriaManager;
import walhalla.mmo.events.gloria.GloriaRank;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * /gloria [player]        — show gloria and rank
 * /gloria leaderboard     — top-10 leaderboard
 * /gloria reset           — [admin] seasonal reset
 */
public class GloriaCommand implements CommandExecutor, TabCompleter {

    private final GloriaManager gloriaManager;

    public GloriaCommand(GloriaManager gloriaManager) {
        this.gloriaManager = gloriaManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) showGloria(sender, p.getUniqueId(), p.getName());
            else sender.sendMessage("§eUsage: /gloria <player|leaderboard|reset>");
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "leaderboard", "top" -> cmdLeaderboard(sender);
            case "reset" -> {
                if (!sender.hasPermission("walhalla.admin")) { sender.sendMessage("§cNo permission."); return true; }
                gloriaManager.seasonalReset();
                sender.sendMessage("§aSeasonal gloria reset complete.");
            }
            default -> {
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null) { sender.sendMessage("§cPlayer not online."); return true; }
                showGloria(sender, target.getUniqueId(), target.getName());
            }
        }
        return true;
    }

    private void showGloria(CommandSender sender, UUID uuid, String name) {
        long gloria = gloriaManager.getGloria(uuid);
        GloriaRank rank = gloriaManager.getRank(uuid);
        String prefix = rank == GloriaRank.SIN_TITULO ? "§7No rank" : rank.formatPrefix().trim();
        sender.sendMessage("§6=== Gloria: §e" + name + " §6===");
        sender.sendMessage("§7Total: §e" + gloria + " §7— Rank: " + prefix);

        GloriaRank next = nextRank(rank);
        if (next != null && next != GloriaRank.WALHALLA) {
            long needed = next.threshold - gloria;
            sender.sendMessage("§7Next rank (§f" + next.displayName + "§7): §e" + needed + " §7gloria away.");
        }
    }

    private void cmdLeaderboard(CommandSender sender) {
        var top10 = gloriaManager.getTop10();
        sender.sendMessage("§6=== Gloria Leaderboard (Top 10) ===");
        int i = 1;
        for (Map.Entry<UUID, Long> e : top10) {
            Player online = Bukkit.getPlayer(e.getKey());
            String name = online != null ? online.getName() : e.getKey().toString().substring(0, 8) + "...";
            GloriaRank rank = GloriaRank.fromGloria(e.getValue());
            String prefix = rank == GloriaRank.SIN_TITULO ? "" : rank.color + "[" + rank.displayName + "] §r";
            sender.sendMessage("§e#" + i + " §f" + prefix + name + " §7— §e" + e.getValue());
            i++;
        }
        if (top10.isEmpty()) sender.sendMessage("§7No data yet.");
    }

    private GloriaRank nextRank(GloriaRank current) {
        GloriaRank[] all = GloriaRank.values();
        for (int i = 0; i < all.length - 1; i++)
            if (all[i] == current) return all[i + 1];
        return null;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) {
            List<String> list = new ArrayList<>(List.of("leaderboard", "top"));
            if (sender.hasPermission("walhalla.admin")) list.add("reset");
            return list;
        }
        return Collections.emptyList();
    }
}
