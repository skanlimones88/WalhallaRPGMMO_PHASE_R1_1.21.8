package walhalla.mmo.combat.commands;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import walhalla.mmo.combat.CombatDebugManager;
import walhalla.mmo.combat.api.Element;
import walhalla.mmo.combat.api.StatusEffect;
import walhalla.mmo.combat.damage.WeaponDamageProfile;
import walhalla.mmo.combat.status.StatusEffectManager;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public class CombatCommand implements CommandExecutor, TabCompleter {

    private final WeaponDamageProfile weaponProfile;
    private final StatusEffectManager statusManager;
    private final CombatDebugManager  debugManager;

    public CombatCommand(WeaponDamageProfile weaponProfile, StatusEffectManager statusManager,
                         CombatDebugManager debugManager) {
        this.weaponProfile = weaponProfile;
        this.statusManager = statusManager;
        this.debugManager  = debugManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("walhalla.admin")) { sender.sendMessage("§cNo permission."); return true; }
        if (args.length == 0) { sendHelp(sender); return true; }

        return switch (args[0].toLowerCase()) {
            case "setelement"   -> cmdSetElement(sender, args);
            case "info"         -> cmdInfo(sender, args);
            case "applystatus"  -> cmdApplyStatus(sender, args);
            case "debugcombat"  -> cmdDebugCombat(sender, args);
            default -> { sendHelp(sender); yield true; }
        };
    }

    /** /wcombat setelement <FUEGO|HIELO|RAYO|VENENO> [FUEGO|...] — sets elements on held item */
    private boolean cmdSetElement(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage("§cPlayer only."); return true; }
        if (args.length < 2) { sender.sendMessage("§cUsage: /wcombat setelement <element> [element2]"); return true; }

        Set<Element> elements = EnumSet.noneOf(Element.class);
        for (int i = 1; i < args.length; i++) {
            try { elements.add(Element.valueOf(args[i].toUpperCase())); }
            catch (IllegalArgumentException e) { sender.sendMessage("§cUnknown element: " + args[i]); return true; }
        }

        if (player.getInventory().getItemInMainHand().getType().isAir()) {
            sender.sendMessage("§cHold a weapon in your main hand.");
            return true;
        }
        weaponProfile.setElements(player.getInventory().getItemInMainHand(), elements);
        StatusEffect combined = weaponProfile.getCombinedStatus(elements);
        sender.sendMessage("§aElements set: §f" + elements +
            (combined != null ? " §7→ Combined: §e" + combined.getDisplayName() : ""));
        return true;
    }

    /** /wcombat info — show elements on held item */
    private boolean cmdInfo(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage("§cPlayer only."); return true; }
        Set<Element> elements = weaponProfile.getElements(player.getInventory().getItemInMainHand());
        StatusEffect combined = weaponProfile.getCombinedStatus(elements);
        sender.sendMessage("§eElements: §f" + (elements.isEmpty() ? "none" : elements));
        if (combined != null) sender.sendMessage("§eCombined: §f" + combined.getDisplayName());
        return true;
    }

    /** /wcombat applystatus <player> <effect> [stacks] */
    private boolean cmdApplyStatus(CommandSender sender, String[] args) {
        if (args.length < 3) { sender.sendMessage("§cUsage: /wcombat applystatus <player> <effect> [stacks]"); return true; }
        Player target = sender.getServer().getPlayer(args[1]);
        if (target == null) { sender.sendMessage("§cPlayer not found."); return true; }

        StatusEffect effect;
        try { effect = StatusEffect.valueOf(args[2].toUpperCase()); }
        catch (IllegalArgumentException e) { sender.sendMessage("§cUnknown effect."); return true; }

        int stacks = args.length >= 4 ? Integer.parseInt(args[3]) : 1;
        statusManager.apply(target, effect, stacks);
        sender.sendMessage("§aApplied §e" + effect.getDisplayName() + " §a(x" + stacks + ") to " + target.getName());
        return true;
    }

    /**
     * /wcombat debugcombat [player]
     * Toggles per-hit damage breakdown messages for the target player (default: self).
     */
    private boolean cmdDebugCombat(CommandSender sender, String[] args) {
        Player target;
        if (args.length >= 2) {
            target = sender.getServer().getPlayerExact(args[1]);
            if (target == null) { sender.sendMessage("§cJugador no encontrado: §e" + args[1]); return true; }
        } else {
            if (!(sender instanceof Player p)) { sender.sendMessage("§cEspecifica un jugador."); return true; }
            target = p;
        }
        boolean on = debugManager.toggle(target.getUniqueId());
        String state = on ? "§aACTIVADO" : "§cDESACTIVADO";
        target.sendMessage("§e[WalhallaCombat] §7Debug de daño " + state + "§7.");
        if (!target.equals(sender))
            sender.sendMessage("§eDebug de daño " + state + " §epara §f" + target.getName() + "§e.");
        return true;
    }

    private void sendHelp(CommandSender s) {
        s.sendMessage("§6/wcombat setelement <element> [element2]");
        s.sendMessage("§6/wcombat info");
        s.sendMessage("§6/wcombat applystatus <player> <effect> [stacks]");
        s.sendMessage("§6/wcombat debugcombat [player]");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) return List.of("setelement", "info", "applystatus", "debugcombat");
        if (args.length >= 2 && args[0].equalsIgnoreCase("setelement"))
            return Arrays.stream(Element.values()).map(Element::name).toList();
        if (args.length == 3 && args[0].equalsIgnoreCase("applystatus"))
            return Arrays.stream(StatusEffect.values()).map(StatusEffect::name).toList();
        return List.of();
    }
}
