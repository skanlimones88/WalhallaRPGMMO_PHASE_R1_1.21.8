package walhalla.mmo.dungeons;

import walhalla.mmo.dungeons.model.DungeonDefinition;
import walhalla.mmo.dungeons.model.DungeonKey;
import walhalla.mmo.dungeons.model.DungeonSession;
import walhalla.mmo.dungeons.model.DungeonType;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * /dungeon list|info|start|tokens|complete|key
 * /dungeon key give <type> <dungeon_id> [player]  (OP only)
 */
public class DungeonCommand implements CommandExecutor, TabCompleter {

    private final DungeonManager dungeonManager;
    private final TokenManager tokenManager;

    public DungeonCommand(DungeonManager dungeonManager, TokenManager tokenManager) {
        this.dungeonManager = dungeonManager;
        this.tokenManager   = tokenManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) sendHelp(p);
            else sender.sendMessage("Usage: /dungeon <start|complete> ...");
            return true;
        }

        if (!(sender instanceof Player p)) {
            switch (args[0].toLowerCase()) {
                case "start" -> cmdStartConsole(sender, args);
                case "complete" -> cmdCompleteConsole(sender, args);
                default -> sender.sendMessage("§cConsole supports: /dungeon start <id> <player>, /dungeon complete <player>");
            }
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "list"     -> cmdList(p);
            case "info"     -> cmdInfo(p, args);
            case "start"    -> cmdStart(p, args);
            case "tokens"   -> cmdTokens(p, args);
            case "complete" -> cmdComplete(p);
            case "key"      -> cmdKey(p, args);
            default         -> sendHelp(p);
        }
        return true;
    }

    // ── Subcommands ───────────────────────────────────────────────────────────

    private void cmdList(Player p) {
        Collection<DungeonDefinition> defs = dungeonManager.getAllDefinitions();
        p.sendMessage("§6=== Dungeons (" + defs.size() + ") ===");
        for (DungeonDefinition d : defs) {
            String tier = "§" + tierColor(d.getType()) + d.getType().name();
            p.sendMessage("§e" + d.getId() + " §7— " + d.getDisplayName() + " [" + tier + "§7]");
        }
    }

    private void cmdInfo(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§eUsage: /dungeon info <id>"); return; }
        DungeonDefinition d = dungeonManager.getDefinition(args[1]);
        if (d == null) { p.sendMessage("§cUnknown dungeon: " + args[1]); return; }
        p.sendMessage("§6=== " + d.getDisplayName() + " ===");
        p.sendMessage("§7ID: §f"     + d.getId());
        p.sendMessage("§7Tier: §f"   + d.getType().name());
        p.sendMessage("§7Players: §f" + d.getType().minPlayers + "–" + d.getType().maxPlayers);
        p.sendMessage("§7Reward: §e" + d.getType().baseWcoin + " WCOIN §7+ §b" + d.getType().baseTokens + " tokens");
        p.sendMessage("§7Entry: §f" + d.getWorldName() + " §7(" + fmt(d.getEntryX()) + ", " + fmt(d.getEntryY()) + ", " + fmt(d.getEntryZ()) + ")");
        p.sendMessage("§7Encounter: §f" + d.getEncounterMobCount() + " mobs");
        if (d.getType().weeklyBonus) p.sendMessage("§6  First weekly clear = x2 tokens!");
    }

    private void cmdStart(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§eUsage: /dungeon start <id>"); return; }
        String dungeonId = args[1];
        boolean adminBypass = p.hasPermission("walhalla.admin") || p.isOp();
        if (args.length > 2) {
            p.sendMessage("§7Party roster now comes from §e/party§7. Extra names are ignored.");
        }
        List<Player> party = dungeonManager.resolvePartyMembers(p);
        if (adminBypass && !dungeonManager.hasKey(p, dungeonId)) {
            p.sendMessage("§7Admin bypass active: starting without a key.");
        }

        switch (dungeonManager.startSession(p, dungeonId, party, adminBypass)) {
            case OK -> {
                String names = party.stream().map(Player::getName).reduce((a, b) -> a + ", " + b).orElse(p.getName());
                for (Player m : party) {
                    m.sendMessage("§aDungeon started: §e" + dungeonId + " §7— party: " + names);
                    m.sendMessage("§7Objective: defeat all dungeon mobs to clear and get rewards.");
                }
            }
            case DUNGEON_NOT_FOUND   -> p.sendMessage("§cUnknown dungeon: " + dungeonId);
            case WORLD_NOT_FOUND     -> p.sendMessage("§cDungeon world is not loaded. Check dungeon config world name.");
            case ALREADY_IN_DUNGEON  -> p.sendMessage("§cYou are already in a dungeon session.");
            case NOT_ENOUGH_PLAYERS  -> {
                DungeonDefinition d = dungeonManager.getDefinition(dungeonId);
                int min = d != null ? d.getType().minPlayers : 1;
                p.sendMessage("§cNeed at least " + min + " players for this dungeon.");
            }
            case NO_KEY -> p.sendMessage("§cYou don't have a key for dungeon §e" + dungeonId + "§c.");
        }
    }

    private void cmdTokens(Player p, String[] args) {
        UUID target = p.getUniqueId();
        String name = p.getName();
        if (args.length >= 2 && p.hasPermission("walhalla.admin")) {
            Player t = Bukkit.getPlayerExact(args[1]);
            if (t != null) { target = t.getUniqueId(); name = t.getName(); }
        }
        String finalName = name;
        tokenManager.getTokensAsync(target, tokens ->
            p.sendMessage("§b" + finalName + " §7has §b" + tokens + " dungeon tokens§7."));
    }

    /** OP command to manually mark current session as complete (for testing). */
    private void cmdComplete(Player p) {
        if (!p.hasPermission("walhalla.admin")) { p.sendMessage("§cNo permission."); return; }
        DungeonSession session = dungeonManager.getSessionOf(p.getUniqueId());
        if (session == null) { p.sendMessage("§cYou are not in an active session."); return; }
        dungeonManager.completeSession(session.getSessionId());
        p.sendMessage("§aSession completed and rewards distributed.");
    }

    /** OP command: give a dungeon key. /dungeon key give <type> <dungeon_id> [player] */
    private void cmdKey(Player p, String[] args) {
        if (!p.hasPermission("walhalla.admin")) { p.sendMessage("§cNo permission."); return; }
        if (args.length < 4) { p.sendMessage("§eUsage: /dungeon key give <type> <id> [player]"); return; }
        DungeonType type;
        try { type = DungeonType.valueOf(args[2].toUpperCase()); }
        catch (Exception e) { p.sendMessage("§cInvalid type. Use: CONTESTED, DANGEROUS, BLACK, CORRUPTED"); return; }

        String dungeonId = args[3];
        Player target = args.length >= 5 ? Bukkit.getPlayerExact(args[4]) : p;
        if (target == null) { p.sendMessage("§cPlayer not online."); return; }

        target.getInventory().addItem(DungeonKey.create(type, dungeonId));
        target.sendMessage("§aYou received a §e" + type.name() + " §adungeon key for §f" + dungeonId + "§a.");
        if (target != p) p.sendMessage("§aKey given to " + target.getName() + ".");
    }

    private char tierColor(DungeonType type) {
        return switch (type) {
            case CONTESTED -> 'a';
            case DANGEROUS -> 'e';
            case BLACK     -> 'c';
            case CORRUPTED -> '5';
        };
    }

    private String fmt(double n) {
        return String.format(java.util.Locale.US, "%.1f", n);
    }

    private void sendHelp(Player p) {
        p.sendMessage("§6=== /dungeon commands ===");
        p.sendMessage("§e/dungeon list              §7— list all dungeons");
        p.sendMessage("§e/dungeon info <id>         §7— dungeon details");
        p.sendMessage("§e/dungeon start <id>        §7— start with your current party (need key)");
        p.sendMessage("§e/dungeon tokens [player]   §7— check dungeon tokens");
        if (p.hasPermission("walhalla.admin")) {
            p.sendMessage("§7Admin bypass: §e/dungeon start §7does not require a key.");
            p.sendMessage("§e/dungeon complete          §7— [OP] force-complete session");
            p.sendMessage("§e/dungeon key give <type> <id> [player] §7— [OP] give key");
        }
    }

    private void cmdStartConsole(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage("Usage: /dungeon start <id> <player>");
            return;
        }
        String dungeonId = args[1];
        Player target = Bukkit.getPlayerExact(args[2]);
        if (target == null) {
            sender.sendMessage("§cPlayer not online: " + args[2]);
            return;
        }

        List<Player> party = dungeonManager.resolvePartyMembers(target);
        switch (dungeonManager.startSession(target, dungeonId, party, true)) {
            case OK -> {
                sender.sendMessage("§aDungeon started for " + target.getName() + " (console bypass active).");
                target.sendMessage("§eDungeon started by console/admin.");
            }
            case DUNGEON_NOT_FOUND   -> sender.sendMessage("§cUnknown dungeon: " + dungeonId);
            case WORLD_NOT_FOUND     -> sender.sendMessage("§cDungeon world is not loaded. Check config.");
            case ALREADY_IN_DUNGEON  -> sender.sendMessage("§cTarget is already in an active dungeon session.");
            case NOT_ENOUGH_PLAYERS  -> sender.sendMessage("§cParty requirements are not met for this dungeon.");
            case NO_KEY              -> sender.sendMessage("§cUnexpected key check failure.");
        }
    }

    private void cmdCompleteConsole(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("Usage: /dungeon complete <player>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage("§cPlayer not online: " + args[1]);
            return;
        }
        DungeonSession session = dungeonManager.getSessionOf(target.getUniqueId());
        if (session == null) {
            sender.sendMessage("§cPlayer is not in an active dungeon session.");
            return;
        }
        dungeonManager.completeSession(session.getSessionId());
        sender.sendMessage("§aDungeon session force-completed for " + target.getName() + ".");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) return List.of("list","info","start","tokens","complete","key");
        if (args.length == 2 && args[0].equalsIgnoreCase("info"))
            return new ArrayList<>(dungeonManager.getAllDefinitions().stream().map(DungeonDefinition::getId).toList());
        if (args.length == 2 && args[0].equalsIgnoreCase("start"))
            return new ArrayList<>(dungeonManager.getAllDefinitions().stream().map(DungeonDefinition::getId).toList());
        if (args.length == 2 && args[0].equalsIgnoreCase("key")) return List.of("give");
        if (args.length == 3 && args[0].equalsIgnoreCase("key"))
            return List.of("CONTESTED","DANGEROUS","BLACK","CORRUPTED");
        return Collections.emptyList();
    }
}
