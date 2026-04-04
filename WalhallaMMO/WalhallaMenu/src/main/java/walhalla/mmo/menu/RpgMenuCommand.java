package walhalla.mmo.menu;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.List;

/**
 * Compatibility command migrated from WalhallaRPGMenu.
 * /rpg [skills|spells|branch]
 * /branch
 */
public class RpgMenuCommand implements CommandExecutor, TabCompleter {

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cSolo jugadores.");
            return true;
        }

        if (command.getName().equalsIgnoreCase("branch")) {
            BranchSelectionListener.openBranchGui(player);
            return true;
        }

        if (args.length > 0) {
            switch (args[0].toLowerCase()) {
                case "skills", "character", "char", "profile" -> {
                    CharacterSheetGui.build(player).open(player);
                    return true;
                }
                case "spells" -> {
                    SpellBookGui.build(player).open(player);
                    return true;
                }
                case "branch" -> {
                    BranchSelectionListener.openBranchGui(player);
                    return true;
                }
                default -> {
                }
            }
        }

        CharacterSheetGui.build(player).open(player);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && command.getName().equalsIgnoreCase("rpg")) {
            return List.of("skills", "spells", "branch", "character");
        }
        return Collections.emptyList();
    }
}
