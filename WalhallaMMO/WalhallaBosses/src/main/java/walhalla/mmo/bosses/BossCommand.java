package walhalla.mmo.bosses;

import walhalla.mmo.bosses.model.ActiveBoss;
import walhalla.mmo.bosses.model.BossDefinition;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * /boss list               - list all boss definitions
 * /boss spawn <id>         - [admin] spawn boss at player's location
 * /boss active             - show all active bosses
 * /boss kill               - [admin] force-kill nearest active boss
 */
public class BossCommand implements CommandExecutor, TabCompleter {

    private final BossRegistry registry;
    private final BossManager bossManager;

    public BossCommand(BossRegistry registry, BossManager bossManager) {
        this.registry = registry;
        this.bossManager = bossManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) { sendHelp(sender); return true; }
        switch (args[0].toLowerCase()) {
            case "list" -> cmdList(sender);
            case "spawn" -> cmdSpawn(sender, args);
            case "active" -> cmdActive(sender);
            case "kill" -> cmdKill(sender);
            default -> sendHelp(sender);
        }
        return true;
    }

    private void cmdList(CommandSender s) {
        s.sendMessage(ChatColor.GOLD + "=== Bosses de Dungeon ===");
        for (BossDefinition def : registry.getAll()) {
            s.sendMessage(ChatColor.YELLOW + def.id + ChatColor.DARK_GRAY + " - "
                + ChatColor.WHITE + def.displayName
                + ChatColor.DARK_GRAY + " (HP:" + def.maxHp + " Fases:" + def.phases.size() + ")");
        }
    }

    private void cmdSpawn(CommandSender s, String[] args) {
        if (!s.hasPermission("walhalla.admin")) { s.sendMessage(ChatColor.RED + "Sin permiso."); return; }
        if (!(s instanceof Player p)) { s.sendMessage(ChatColor.RED + "Solo jugadores pueden usar este comando."); return; }
        if (args.length < 2) { s.sendMessage(ChatColor.YELLOW + "Uso: /boss spawn <id>"); return; }

        ActiveBoss boss = bossManager.spawnBoss(args[1], p.getLocation());
        if (boss == null) {
            s.sendMessage(ChatColor.RED + "Boss no encontrado: " + ChatColor.YELLOW + args[1]);
        } else {
            s.sendMessage(ChatColor.GREEN + "Spawneado: " + boss.definition.displayName);
        }
    }

    private void cmdActive(CommandSender s) {
        var active = bossManager.getAll();
        if (active.isEmpty()) { s.sendMessage(ChatColor.GRAY + "No hay bosses activos."); return; }
        s.sendMessage(ChatColor.GOLD + "=== Bosses Activos (" + active.size() + ") ===");
        for (ActiveBoss b : active) {
            double hpPct = b.getHpFraction() * 100;
            s.sendMessage(ChatColor.YELLOW + b.definition.id + ChatColor.DARK_GRAY + " - "
                + ChatColor.WHITE + "HP:" + String.format("%.0f%%", hpPct)
                + ChatColor.DARK_GRAY + " | " + ChatColor.GRAY + "Jugadores:" + b.getDamageMap().size()
                + ChatColor.DARK_GRAY + " | " + ChatColor.GRAY + "Fase:"
                + (b.getCurrentPhase() != null ? b.getCurrentPhaseIndex() + 2 : 1));
        }
    }

    private void cmdKill(CommandSender s) {
        if (!s.hasPermission("walhalla.admin")) { s.sendMessage(ChatColor.RED + "Sin permiso."); return; }
        if (!(s instanceof Player p)) { s.sendMessage(ChatColor.RED + "Solo jugadores."); return; }

        bossManager.getAll().stream()
            .filter(b -> b != null
                && b.entity != null
                && b.isAlive()
                && b.entity.getWorld() != null
                && b.entity.getWorld().equals(p.getWorld()))
            .min(java.util.Comparator.comparingDouble(b ->
                b.entity.getLocation().distanceSquared(p.getLocation())))
            .ifPresentOrElse(boss -> {
                try {
                    boss.entity.setHealth(0.0);
                    s.sendMessage(ChatColor.GREEN + "Kill forzado: " + boss.definition.displayName);
                } catch (IllegalArgumentException ex) {
                    s.sendMessage(ChatColor.RED + "No se pudo forzar la muerte del boss: " + ex.getMessage());
                }
            }, () -> s.sendMessage(ChatColor.GRAY + "No hay bosses cercanos en este mundo."));
    }

    private void sendHelp(CommandSender s) {
        s.sendMessage(ChatColor.GOLD + "/boss list " + ChatColor.DARK_GRAY + "| " + ChatColor.GOLD + "/boss active");
        if (s.hasPermission("walhalla.admin")) {
            s.sendMessage(ChatColor.GOLD + "/boss spawn <id> " + ChatColor.DARK_GRAY + "| " + ChatColor.GOLD + "/boss kill");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) {
            List<String> opts = new java.util.ArrayList<>(List.of("list", "active"));
            if (sender.hasPermission("walhalla.admin")) { opts.add("spawn"); opts.add("kill"); }
            return opts;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("spawn")) {
            return registry.getAll().stream().map(d -> d.id).collect(Collectors.toList());
        }
        return Collections.emptyList();
    }
}
