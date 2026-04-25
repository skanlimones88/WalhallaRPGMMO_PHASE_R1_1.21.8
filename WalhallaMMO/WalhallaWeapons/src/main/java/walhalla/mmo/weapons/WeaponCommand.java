package walhalla.mmo.weapons;

import walhalla.mmo.weapons.model.WeaponDefinition;
import walhalla.mmo.weapons.model.WeaponQuality;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.stream.Collectors;

/**
 * /weapon list [tier]     — list all weapons (optional tier filter)
 * /weapon info <id>       — detailed info
 * /weapon give <id> [player] — [admin] give weapon
 * /weapon inspect         — inspect held weapon
 */
public class WeaponCommand implements CommandExecutor, TabCompleter {

    private final WeaponRegistry registry;
    private final WeaponItem     weaponItem;

    @SuppressFBWarnings(value = "EI_EXPOSE_REP2",
        justification = "Command handlers share plugin-owned services for the plugin lifetime.")
    public WeaponCommand(WeaponRegistry registry, WeaponItem weaponItem) {
        this.registry   = registry;
        this.weaponItem = weaponItem;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) { sendHelp(sender); return true; }
        switch (args[0].toLowerCase()) {
            case "list"    -> cmdList(sender, args);
            case "info"    -> cmdInfo(sender, args);
            case "give"    -> cmdGive(sender, args);
            case "inspect" -> cmdInspect(sender);
            default        -> sendHelp(sender);
        }
        return true;
    }

    private void cmdList(CommandSender s, String[] args) {
        List<WeaponDefinition> weapons;
        if (args.length >= 2) {
            WeaponQuality quality;
            try { quality = WeaponQuality.valueOf(args[1].toUpperCase()); }
            catch (IllegalArgumentException e) { s.sendMessage("§cQuality desconocida: §e" + args[1]); return; }
            weapons = registry.getByQuality(quality);
            s.sendMessage("§6=== Armas " + quality.color + quality.displayName + " §6===");
        } else {
            weapons = registry.getAll();
            s.sendMessage("§6=== Todas las armas (" + weapons.size() + ") ===");
        }
        for (WeaponDefinition w : weapons) {
            s.sendMessage(w.quality.color + "[T" + w.itemLevel + " · " + w.quality.displayName + "] §f" + w.displayName
                + " §8(" + w.weaponKey + ") §8— §7" + w.id + " §8IP:" + w.itemPower());
        }
    }

    private void cmdInfo(CommandSender s, String[] args) {
        if (args.length < 2) { s.sendMessage("§eUso: /weapon info <id>"); return; }
        WeaponDefinition w = registry.get(args[1]).orElse(null);
        if (w == null) { s.sendMessage("§cArma no encontrada: §e" + args[1]); return; }

        s.sendMessage(w.quality.color + "══ " + w.displayName + " ══");
        s.sendMessage("§7ID: §f"        + w.id);
        s.sendMessage("§7Tipo: §f"      + w.weaponKey);
        s.sendMessage("§7Item Level: §fT" + w.itemLevel);
        s.sendMessage("§7Quality: "     + w.quality.color + w.quality.displayName);
        s.sendMessage("§7IP base: §f"   + w.itemPower());
        s.sendMessage("§7Daño base: §f" + String.format("%.1f", w.baseDamage)
            + " §8→ efectivo: §f" + String.format("%.1f", w.effectiveDamage()));
        if (w.baseSpeed != 0) s.sendMessage("§7Vel offset: §f" + w.baseSpeed);
        s.sendMessage("§7XP/kill: §e+"  + w.affinityXpPerKill);
        if (!w.extraLore.isEmpty()) w.extraLore.forEach(l -> s.sendMessage("§7" + l));
    }

    private void cmdGive(CommandSender s, String[] args) {
        if (!s.hasPermission("walhalla.admin")) { s.sendMessage("§cSin permiso."); return; }
        if (args.length < 2) { s.sendMessage("§eUso: /weapon give <id> [jugador]"); return; }

        WeaponDefinition def = registry.get(args[1]).orElse(null);
        if (def == null) { s.sendMessage("§cArma no encontrada: §e" + args[1]); return; }

        Player target;
        if (args.length >= 3) {
            target = org.bukkit.Bukkit.getPlayerExact(args[2]);
            if (target == null || !target.isOnline()) {
                s.sendMessage("§cJugador no encontrado: §e" + args[2]);
                return;
            }
        } else {
            if (!(s instanceof Player p)) {
                s.sendMessage("§cEspecifica un jugador: /weapon give <id> <jugador>");
                return;
            }
            target = p;
        }
        var leftover = target.getInventory().addItem(weaponItem.create(def));
        if (!leftover.isEmpty()) {
            leftover.values().forEach(it -> target.getWorld().dropItemNaturally(target.getLocation(), it));
            s.sendMessage("§eInventario lleno — arma dejada en el suelo.");
        }
        target.sendMessage("§aRecibiste: " + def.quality.color + def.displayName);
        if (!target.equals(s)) s.sendMessage("§aArma entregada a §f" + target.getName() + "§a.");
    }

    private void cmdInspect(CommandSender s) {
        if (!(s instanceof Player p)) { s.sendMessage("§cSolo jugadores."); return; }
        var held = p.getInventory().getItemInMainHand();
        var wId = weaponItem.getWeaponId(held);
        if (wId.isEmpty()) { p.sendMessage("§7No tienes un arma Walhalla en mano."); return; }
        registry.get(wId.get()).ifPresentOrElse(
            w -> {
                p.sendMessage("§6=== " + w.displayName + " ===");
                p.sendMessage("§7ID: §f" + w.id + " §8| §7T" + w.itemLevel + " " + w.quality.color + w.quality.displayName
                    + " §8| IP: §f" + WeaponItem.getItemPower(held));
                p.sendMessage("§7Daño efectivo: §f" + String.format("%.1f", w.effectiveDamage()));
                p.sendMessage("§7XP/kill: §e+" + w.affinityXpPerKill);
            },
            () -> p.sendMessage("§cArma con ID desconocido: §e" + wId.get())
        );
    }

    private void sendHelp(CommandSender s) {
        s.sendMessage("§6/weapon list [tier] §8| §6/weapon info <id> §8| §6/weapon inspect");
        if (s.hasPermission("walhalla.admin"))
            s.sendMessage("§6/weapon give <id> [jugador]");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) {
            List<String> opts = new ArrayList<>(List.of("list", "info", "inspect"));
            if (sender.hasPermission("walhalla.admin")) opts.add("give");
            return opts;
        }
        if (args.length == 2) {
            return switch (args[0].toLowerCase()) {
                case "list" -> Arrays.stream(WeaponQuality.values()).map(q -> q.name().toLowerCase())
                    .collect(Collectors.toList());
                case "info", "give" -> registry.getAll().stream().map(w -> w.id)
                    .collect(Collectors.toList());
                default -> Collections.emptyList();
            };
        }
        return Collections.emptyList();
    }
}
