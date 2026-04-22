package walhalla.mmo.bosses;

import walhalla.mmo.bosses.model.ActiveBoss;
import walhalla.mmo.bosses.model.BossDefinition;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * /boss list               — list all boss definitions
 * /boss spawn <id>         — [admin] spawn boss at player's location
 * /boss active             — show all active bosses
 * /boss kill               — [admin] force-kill nearest active boss
 */
public class BossCommand implements CommandExecutor, TabCompleter {

    private final BossRegistry registry;
    private final BossManager  bossManager;

    public BossCommand(BossRegistry registry, BossManager bossManager) {
        this.registry    = registry;
        this.bossManager = bossManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) { sendHelp(sender); return true; }
        switch (args[0].toLowerCase()) {
            case "list"   -> cmdList(sender);
            case "spawn"  -> cmdSpawn(sender, args);
            case "active" -> cmdActive(sender);
            case "kill"   -> cmdKill(sender);
            default       -> sendHelp(sender);
        }
        return true;
    }

    private void cmdList(CommandSender s) {
        s.sendMessage("§6=== Bosses de Dungeon ===");
        for (BossDefinition def : registry.getAll()) {
            s.sendMessage("§e" + def.id + " §8— §f" + def.displayName
                + " §8(HP:" + def.maxHp + " Fases:" + def.phases.size() + ")");
        }
    }

    private void cmdSpawn(CommandSender s, String[] args) {
        if (!s.hasPermission("walhalla.admin")) { s.sendMessage("§cSin permiso."); return; }
        if (!(s instanceof Player p)) { s.sendMessage("§cSolo jugadores pueden usar este comando."); return; }
        if (args.length < 2) { s.sendMessage("§eUso: /boss spawn <id>"); return; }

        ActiveBoss boss = bossManager.spawnBoss(args[1], p.getLocation());
        if (boss == null) {
            s.sendMessage("§cBoss no encontrado: §e" + args[1]);
        } else {
            s.sendMessage("§aSpawneado: " + boss.definition.displayName);
        }
    }

    private void cmdActive(CommandSender s) {
        var active = bossManager.getAll();
        if (active.isEmpty()) { s.sendMessage("§7No hay bosses activos."); return; }
        s.sendMessage("§6=== Bosses Activos (" + active.size() + ") ===");
        for (ActiveBoss b : active) {
            double hpPct = b.getHpFraction() * 100;
            s.sendMessage("§e" + b.definition.id + " §8— §fHP:" + String.format("%.0f%%", hpPct)
                + " §8| §7Jugadores:" + b.getDamageMap().size()
                + " §8| §7Fase:" + (b.getCurrentPhase() != null ? b.getCurrentPhaseIndex()+2 : 1));
        }
    }

    private void cmdKill(CommandSender s) {
        if (!s.hasPermission("walhalla.admin")) { s.sendMessage("§cSin permiso."); return; }
        if (!(s instanceof Player p)) { s.sendMessage("§cSolo jugadores."); return; }

        // Only bosses in the same world — Location.distanceSquared throws IAE across worlds.
        bossManager.getAll().stream()
            .filter(b -> b.isAlive()
                && b.entity.getWorld() != null
                && b.entity.getWorld().equals(p.getWorld()))
            .min(java.util.Comparator.comparingDouble(b ->
                b.entity.getLocation().distanceSquared(p.getLocation())))
            .ifPresentOrElse(boss -> {
                try {
                    boss.entity.setHealth(0);
                    s.sendMessage("§aKill forzado: " + boss.definition.displayName);
                } catch (IllegalArgumentException ex) {
                    s.sendMessage("§cNo se pudo forzar la muerte del boss: " + ex.getMessage());
                }
            }, () -> s.sendMessage("§7No hay bosses cercanos en este mundo."));
    }

    private void sendHelp(CommandSender s) {
        s.sendMessage("§6/boss list §8| §6/boss active");
        if (s.hasPermission("walhalla.admin")) {
            s.sendMessage("§6/boss spawn <id> §8| §6/boss kill");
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
