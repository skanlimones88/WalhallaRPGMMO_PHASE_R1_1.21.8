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
        if (args[0].equalsIgnoreCase("reroll")) {
            int slot = 1;
            if (args.length >= 2) {
                try {
                    slot = Integer.parseInt(args[1]);
                } catch (NumberFormatException ex) {
                    p.sendMessage("§cUsage: /daily reroll <slot>");
                    return true;
                }
            }
            int finalSlot = slot;
            dailyManager.rerollAsync(p, finalSlot, result -> {
                switch (result) {
                    case SUCCESS -> p.sendMessage("§a[Daily] Slot #" + finalSlot + " rerolled.");
                    case ALREADY_USED_TODAY -> p.sendMessage("§c[Daily] Reroll already used today.");
                    case SLOT_ALREADY_CLAIMED -> p.sendMessage("§c[Daily] That slot is already claimed.");
                    case SLOT_INVALID, SLOT_NOT_FOUND -> p.sendMessage("§c[Daily] Invalid slot.");
                    case INSUFFICIENT_FUNDS -> p.sendMessage("§c[Daily] Not enough WCOIN for reroll.");
                    default -> p.sendMessage("§c[Daily] Reroll failed.");
                }
            });
            return true;
        }
        p.sendMessage("§eUsage: /daily | /daily claim | /daily reroll <slot>");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) return List.of("claim", "reroll");
        if (args.length == 2 && args[0].equalsIgnoreCase("reroll")) return List.of("1", "2", "3");
        return Collections.emptyList();
    }
}
