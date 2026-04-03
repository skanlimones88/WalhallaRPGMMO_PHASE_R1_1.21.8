package walhalla.mmo.events.commands;

import walhalla.mmo.events.boss.WorldBossManager;
import walhalla.mmo.events.boss.WorldBossType;

import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * /event boss spawn <type>   — spawn world boss at player location (admin)
 * /event boss list           — list active bosses
 */
public class EventCommand implements CommandExecutor, TabCompleter {

    private final WorldBossManager bossManager;

    public EventCommand(WorldBossManager bossManager) {
        this.bossManager = bossManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) { sendHelp(sender); return true; }

        switch (args[0].toLowerCase()) {
            case "boss" -> cmdBoss(sender, args);
            default     -> sendHelp(sender);
        }
        return true;
    }

    private void cmdBoss(CommandSender sender, String[] args) {
        if (args.length < 2) { sendHelp(sender); return; }
        switch (args[1].toLowerCase()) {
            case "spawn" -> {
                if (!sender.hasPermission("walhalla.admin")) { sender.sendMessage("§cNo permission."); return; }
                if (!(sender instanceof Player p)) { sender.sendMessage("§cPlayer only."); return; }
                if (args.length < 3) { sender.sendMessage("§eUsage: /event boss spawn <DANGEROUS|BLACK>"); return; }
                WorldBossType type;
                try { type = WorldBossType.valueOf(args[2].toUpperCase()); }
                catch (Exception e) { sender.sendMessage("§cInvalid type. Use DANGEROUS or BLACK."); return; }
                Location loc = p.getLocation();
                bossManager.spawnBoss(type, loc);
                sender.sendMessage("§aWorld Boss §e" + type.displayName + " §aspawned at your location.");
            }
            default -> sendHelp(sender);
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("§6=== /event commands ===");
        if (sender.hasPermission("walhalla.admin"))
            sender.sendMessage("§e/event boss spawn <DANGEROUS|BLACK> §7— spawn world boss");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) return List.of("boss");
        if (args.length == 2 && args[0].equalsIgnoreCase("boss")) return List.of("spawn");
        if (args.length == 3 && args[1].equalsIgnoreCase("spawn")) return List.of("DANGEROUS","BLACK");
        return Collections.emptyList();
    }
}
