package walhalla.mmo.events.commands;

import walhalla.mmo.events.daily.DailyObjectiveManager;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.List;

/**
 * /daily         — show today's objective
 * /daily claim   — claim reward if complete
 */
public class DailyCommand implements CommandExecutor, TabCompleter {

    private final DailyObjectiveManager dailyManager;

    public DailyCommand(DailyObjectiveManager dailyManager) {
        this.dailyManager = dailyManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("§cPlayers only."); return true; }

        if (args.length == 0 || args[0].equalsIgnoreCase("show")) {
            dailyManager.showObjective(p);
            return true;
        }
        if (args[0].equalsIgnoreCase("claim")) {
            dailyManager.claimAsync(p, claimed -> {
                if (!claimed) {
                    p.sendMessage("§cObjective not complete or already claimed today.");
                }
            });
            return true;
        }
        p.sendMessage("§eUsage: /daily | /daily claim");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) return List.of("claim");
        return Collections.emptyList();
    }
}
