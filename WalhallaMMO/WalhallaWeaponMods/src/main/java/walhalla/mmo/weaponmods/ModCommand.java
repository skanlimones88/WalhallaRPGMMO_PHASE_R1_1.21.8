package walhalla.mmo.weaponmods;

import walhalla.mmo.weaponmods.db.ModDatabase;
import walhalla.mmo.weaponmods.model.ModType;
import walhalla.mmo.weaponmods.model.WeaponMod;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.stream.Collectors;

/**
 * /weaponmod list [type]   — list all mods
 * /weaponmod info <id>     — detailed info
 * /weaponmod inspect       — inspect mods on held weapon
 * /weaponmod give <id> [player] — [admin] give mod chip
 */
public class ModCommand implements CommandExecutor, TabCompleter {

    private final ModRegistry registry;
    private final ModManager  modManager;
    private final ModItem     modItem;

    public ModCommand(ModRegistry registry, ModManager modManager, ModItem modItem) {
        this.registry   = registry;
        this.modManager = modManager;
        this.modItem    = modItem;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) { sendHelp(sender); return true; }
        switch (args[0].toLowerCase()) {
            case "list"    -> cmdList(sender, args);
            case "info"    -> cmdInfo(sender, args);
            case "inspect" -> cmdInspect(sender);
            case "give"    -> cmdGive(sender, args);
            default        -> sendHelp(sender);
        }
        return true;
    }

    private void cmdList(CommandSender s, String[] args) {
        List<WeaponMod> mods;
        if (args.length >= 2) {
            ModType type;
            try { type = ModType.valueOf(args[1].toUpperCase()); }
            catch (IllegalArgumentException e) { s.sendMessage("§cTipo desconocido: §e" + args[1]); return; }
            mods = registry.getByType(type);
            s.sendMessage("§6=== Mods " + type.color + type.displayName + " §6===");
        } else {
            mods = registry.getAll();
            s.sendMessage("§6=== Todos los mods (" + mods.size() + ") ===");
        }
        for (WeaponMod m : mods) {
            s.sendMessage(m.modType.color + "[" + m.modType.displayName + "] §f" + m.displayName
                + (m.weaponFilter != null ? " §8(" + m.weaponFilter + ")" : "") + " §8— §7" + m.id);
        }
    }

    private void cmdInfo(CommandSender s, String[] args) {
        if (args.length < 2) { s.sendMessage("§eUso: /weaponmod info <id>"); return; }
        WeaponMod m = registry.get(args[1]).orElse(null);
        if (m == null) { s.sendMessage("§cMod no encontrado: §e" + args[1]); return; }

        s.sendMessage(m.modType.color + "══ " + m.displayName + " ══");
        s.sendMessage("§7ID: §f"     + m.id);
        s.sendMessage("§7Tipo: "     + m.modType.color + m.modType.displayName);
        s.sendMessage("§7Efecto: §f" + m.description);
        if (m.procChance > 0) s.sendMessage("§7Proc: §f" + (int)(m.procChance*100) + "%");
        if (m.weaponFilter != null) s.sendMessage("§7Requiere: §e" + m.weaponFilter);
        else s.sendMessage("§7Compatible: §fCualquier arma");
    }

    private void cmdInspect(CommandSender s) {
        if (!(s instanceof Player p)) { s.sendMessage("§cSolo jugadores."); return; }
        var held = p.getInventory().getItemInMainHand();
        List<WeaponMod> mods = modManager.getAppliedMods(held);
        if (mods.isEmpty()) {
            var id = modManager.getInstanceId(held);
            if (id.isEmpty()) { p.sendMessage("§7Esta arma no tiene mods aplicados."); return; }
        }
        p.sendMessage("§6=== Mods en arma (" + mods.size() + "/" + ModDatabase.MAX_MODS + ") ===");
        for (WeaponMod m : mods) p.sendMessage(m.formatLoreLine());
        if (mods.size() < ModDatabase.MAX_MODS)
            p.sendMessage("§8Slots libres: §7" + (ModDatabase.MAX_MODS - mods.size()));
        else
            p.sendMessage("§8[FULLY MODDED]");
    }

    private void cmdGive(CommandSender s, String[] args) {
        if (!s.hasPermission("walhalla.admin")) { s.sendMessage("§cSin permiso."); return; }
        if (args.length < 2) { s.sendMessage("§eUso: /weaponmod give <id> [jugador]"); return; }
        WeaponMod mod = registry.get(args[1]).orElse(null);
        if (mod == null) { s.sendMessage("§cMod no encontrado: §e" + args[1]); return; }

        Player target;
        if (args.length >= 3) {
            target = s instanceof Player p ? p.getServer().getPlayerExact(args[2]) : null;
            if (target == null) { s.sendMessage("§cJugador no encontrado."); return; }
        } else {
            if (!(s instanceof Player p)) { s.sendMessage("§cEspecifica un jugador."); return; }
            target = p;
        }
        target.getInventory().addItem(modItem.create(mod));
        target.sendMessage("§aRecibiste un Mod Chip: " + mod.modType.color + mod.displayName);
        if (!target.equals(s)) s.sendMessage("§aMod Chip entregado a §f" + target.getName() + "§a.");
    }

    private void sendHelp(CommandSender s) {
        s.sendMessage("§6/weaponmod list [type] §8| §6/weaponmod info <id> §8| §6/weaponmod inspect");
        if (s.hasPermission("walhalla.admin")) s.sendMessage("§6/weaponmod give <id> [jugador]");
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
                case "list" -> Arrays.stream(ModType.values()).map(t -> t.name().toLowerCase())
                    .collect(Collectors.toList());
                case "info", "give" -> registry.getAll().stream().map(m -> m.id)
                    .collect(Collectors.toList());
                default -> Collections.emptyList();
            };
        }
        return Collections.emptyList();
    }
}
