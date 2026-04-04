package walhalla.mmo.professions.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.util.List;

public class ProfessionCommand implements CommandExecutor, TabCompleter {

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        Player target;
        if (args.length >= 2 && sender.hasPermission("walhalla.admin")) {
            target = Bukkit.getPlayer(args[1]);
            if (target == null) { sender.sendMessage("§cPlayer not found."); return true; }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            sender.sendMessage("§cUsage: /prof [info] [player]"); return true;
        }

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(target);
        if (profile == null) { sender.sendMessage("§cProfile not loaded."); return true; }

        sender.sendMessage("§6=== " + target.getName() + " — Professions ===");
        sender.sendMessage("§eWCRAFT: §f" + profile.getWcraft());

        boolean hasTrade = false;
        for (Branch b : profile.getBranches()) {
            if (b.isTrade()) {
                hasTrade = true;
                long xp = profile.getBranchXP(b);
                sender.sendMessage("  §a" + b.getDisplayName() + ": §f" + xp + " XP");
            }
        }
        if (!hasTrade) sender.sendMessage("  §7No trade branches selected.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        return List.of();
    }
}
