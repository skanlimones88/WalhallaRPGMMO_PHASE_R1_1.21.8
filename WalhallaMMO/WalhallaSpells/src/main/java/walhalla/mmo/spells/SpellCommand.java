package walhalla.mmo.spells;

import walhalla.mmo.spells.model.SpellDefinition;
import walhalla.mmo.spells.model.SpellSchool;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * /spell               — list all spells by school
 * /spell list <school> — list spells for one school
 * /spell info <id>     — detailed info
 * /spell mana          — show current mana
 * /spell give <id> [player] — [admin] give a scroll
 */
public class SpellCommand implements CommandExecutor, TabCompleter {

    private final SpellRegistry   registry;
    private final ManaManager     manaManager;
    private final SpellScrollItem scrollItem;
    private final GrimoireItem    grimoireItem;

    public SpellCommand(SpellRegistry registry, ManaManager mana,
                        SpellScrollItem scrollItem, GrimoireItem grimoireItem) {
        this.registry     = registry;
        this.manaManager  = mana;
        this.scrollItem   = scrollItem;
        this.grimoireItem = grimoireItem;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) {
            listAll(sender);
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "list" -> listSchool(sender, args);
            case "info" -> showInfo(sender, args);
            case "mana" -> showMana(sender);
            case "give" -> giveScroll(sender, args);
            default     -> listAll(sender);
        }
        return true;
    }

    private void listAll(CommandSender s) {
        s.sendMessage("§d=== Hechizos disponibles ===");
        for (SpellSchool school : SpellSchool.values()) {
            List<SpellDefinition> spells = registry.getBySchool(school);
            String names = spells.stream().map(sp -> sp.displayName).collect(Collectors.joining("§7, " + school.color));
            s.sendMessage(school.color + school.name() + " §8— " + school.color + names);
        }
        s.sendMessage("§8Usa §e/spell info <id> §8para detalles.");
    }

    private void listSchool(CommandSender s, String[] args) {
        if (args.length < 2) { s.sendMessage("§eUso: /spell list <FUEGO|HIELO|RAYO|ARCANO>"); return; }
        SpellSchool school;
        try { school = SpellSchool.valueOf(args[1].toUpperCase()); }
        catch (IllegalArgumentException e) { s.sendMessage("§cEscuela desconocida: §e" + args[1]); return; }

        s.sendMessage(school.color + "=== Hechizos de " + school.name() + " ===");
        for (SpellDefinition sp : registry.getBySchool(school)) {
            s.sendMessage(sp.formatForMenu()
                + " §8| tier≥" + sp.minAffinityTier
                + (sp.scrollable ? " §7[pergamino]" : ""));
        }
    }

    private void showInfo(CommandSender s, String[] args) {
        if (args.length < 2) { s.sendMessage("§eUso: /spell info <id>"); return; }
        SpellDefinition sp = registry.get(args[1]).orElse(null);
        if (sp == null) { s.sendMessage("§cHechizo desconocido: §e" + args[1]); return; }

        s.sendMessage(sp.school.color + "══ " + sp.displayName + " ══");
        s.sendMessage("§7ID: §f" + sp.id);
        s.sendMessage("§7Descripción: §f" + sp.description);
        s.sendMessage("§7Escuela: " + sp.school.color + sp.school.name());
        s.sendMessage("§7Coste maná: " + (sp.manaCost > 0 ? "§b" + sp.manaCost + " MP" : "§aGratis"));
        s.sendMessage("§7Cooldown: §f" + (sp.cooldownTicks / 20) + "s");
        s.sendMessage("§7Tier mínimo: §f" + sp.minAffinityTier);
        s.sendMessage("§7Pergamino: " + (sp.scrollable ? "§aSí" : "§cNo"));
    }

    private void showMana(CommandSender s) {
        if (!(s instanceof Player p)) { s.sendMessage("§cSolo jugadores."); return; }
        int cur = manaManager.getMana(p.getUniqueId());
        int max = manaManager.getMaxMana(p.getUniqueId());
        p.sendMessage("§b[Maná] §f" + cur + "§8/§b" + max + " §7— " + manaManager.buildManaBar(p.getUniqueId()));
    }

    private void giveScroll(CommandSender s, String[] args) {
        if (!s.hasPermission("walhalla.admin")) { s.sendMessage("§cSin permiso."); return; }
        if (args.length < 2) { s.sendMessage("§eUso: /spell give <id> [jugador]"); return; }

        SpellDefinition sp = registry.get(args[1]).orElse(null);
        if (sp == null) { s.sendMessage("§cHechizo desconocido: §e" + args[1]); return; }

        Player target;
        if (args.length >= 3) {
            target = org.bukkit.Bukkit.getPlayerExact(args[2]);
            if (target == null) { s.sendMessage("§cJugador no encontrado en línea: §e" + args[2]); return; }
        } else {
            if (!(s instanceof Player p)) { s.sendMessage("§cDesde consola debes especificar un jugador."); return; }
            target = p;
        }
        if (target.getInventory().firstEmpty() == -1) {
            s.sendMessage("§cInventario de " + target.getName() + " lleno — cancelado.");
            return;
        }

        if (sp.scrollable) {
            target.getInventory().addItem(scrollItem.create(sp));
            target.sendMessage("§aRecibiste un pergamino: " + sp.school.color + sp.displayName);
            if (!target.equals(s)) s.sendMessage("§aPergamino entregado a §f" + target.getName() + "§a.");
        } else {
            // Non-scrollable spells → give a persistent Grimoire instead
            target.getInventory().addItem(grimoireItem.create(sp));
            target.sendMessage("§aRecibiste un grimorio: " + sp.school.color + sp.displayName);
            if (!target.equals(s)) s.sendMessage("§aGrimorio entregado a §f" + target.getName() + "§a.");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) {
            String partial = args[0].toLowerCase();
            return Stream.of("list", "info", "mana", "give")
                .filter(s -> s.startsWith(partial))
                .collect(Collectors.toList());
        }
        if (args.length == 2) {
            String partial = args[1].toLowerCase();
            return switch (args[0].toLowerCase()) {
                case "list" -> Arrays.stream(SpellSchool.values())
                    .map(Enum::name)
                    .filter(s -> s.toLowerCase().startsWith(partial))
                    .collect(Collectors.toList());
                case "info", "give" -> registry.getAll().stream()
                    .map(s -> s.id)
                    .filter(id -> id.toLowerCase().startsWith(partial))
                    .collect(Collectors.toList());
                default -> Collections.emptyList();
            };
        }
        if (args.length == 3 && "give".equalsIgnoreCase(args[0]) && sender.hasPermission("walhalla.admin")) {
            String partial = args[2].toLowerCase();
            return org.bukkit.Bukkit.getOnlinePlayers().stream()
                .map(Player::getName)
                .filter(n -> n.toLowerCase().startsWith(partial))
                .collect(Collectors.toList());
        }
        return Collections.emptyList();
    }
}