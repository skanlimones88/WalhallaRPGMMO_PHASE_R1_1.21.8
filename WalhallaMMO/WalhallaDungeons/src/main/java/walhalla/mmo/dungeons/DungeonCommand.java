package walhalla.mmo.dungeons;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import walhalla.mmo.dungeons.model.DungeonDefinition;
import walhalla.mmo.dungeons.model.DungeonKey;
import walhalla.mmo.dungeons.model.DungeonSession;
import walhalla.mmo.dungeons.model.DungeonType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * /dungeon list|info|start|status|exit|worldcheck|tokens|complete|key|portal
 */
public class DungeonCommand implements CommandExecutor, TabCompleter {

    private final DungeonManager dungeonManager;
    private final TokenManager tokenManager;
    private final DungeonPortalManager portalManager;

    public DungeonCommand(
        DungeonManager dungeonManager,
        TokenManager tokenManager,
        DungeonPortalManager portalManager
    ) {
        this.dungeonManager = dungeonManager;
        this.tokenManager = tokenManager;
        this.portalManager = portalManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player player) {
                sendHelp(player);
            } else {
                sender.sendMessage("Usage: /dungeon <start|complete> ...");
            }
            return true;
        }

        if (!(sender instanceof Player player)) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "start" -> cmdStartConsole(sender, args);
                case "complete" -> cmdCompleteConsole(sender, args);
                default -> sender.sendMessage("\u00A7cConsole supports: /dungeon start <id> <player>, /dungeon complete <player>");
            }
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "list" -> cmdList(player);
            case "info" -> cmdInfo(player, args);
            case "start" -> cmdStart(player, args);
            case "status", "instancestatus" -> cmdStatus(player);
            case "exit" -> cmdExit(player);
            case "worldcheck" -> cmdWorldCheck(player);
            case "tokens" -> cmdTokens(player, args);
            case "complete" -> cmdComplete(player);
            case "key" -> cmdKey(player, args);
            case "portal" -> cmdPortal(player, args);
            default -> sendHelp(player);
        }
        return true;
    }

    private void cmdList(Player player) {
        Collection<DungeonDefinition> definitions = dungeonManager.getAllDefinitions();
        player.sendMessage("\u00A76=== Dungeons (" + definitions.size() + ") ===");
        for (DungeonDefinition definition : definitions) {
            String tier = "\u00A7" + tierColor(definition.getType()) + definition.getType().name();
            player.sendMessage("\u00A7e" + definition.getId() + " \u00A77- "
                + definition.getDisplayName() + " [" + tier + "\u00A77]");
        }
    }

    private void cmdInfo(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage("\u00A7eUsage: /dungeon info <id>");
            return;
        }
        DungeonDefinition definition = dungeonManager.getDefinition(args[1]);
        if (definition == null) {
            player.sendMessage("\u00A7cUnknown dungeon: " + args[1]);
            return;
        }

        player.sendMessage("\u00A76=== " + definition.getDisplayName() + " ===");
        player.sendMessage("\u00A77ID: \u00A7f" + definition.getId());
        player.sendMessage("\u00A77Tier: \u00A7f" + definition.getType().name());
        player.sendMessage("\u00A77Players: \u00A7f" + definition.getType().minPlayers + "-" + definition.getType().maxPlayers);
        player.sendMessage("\u00A77Reward: \u00A7e" + definition.getType().baseWcoin
            + " WCOIN \u00A77+ \u00A7b" + definition.getType().baseTokens + " tokens");
        player.sendMessage("\u00A77Entry: \u00A7f" + definition.getWorldName() + " \u00A77("
            + fmt(definition.getEntryX()) + ", " + fmt(definition.getEntryY()) + ", " + fmt(definition.getEntryZ()) + ")");
        player.sendMessage("\u00A77Encounter: \u00A7f" + definition.getEncounterMobCount() + " mobs");
        player.sendMessage("\u00A77Boss: \u00A7f" + (definition.getBossId() == null ? "-" : definition.getBossId()));
        if (definition.getType().weeklyBonus) {
            player.sendMessage("\u00A76First weekly clear = x2 tokens");
        }
    }

    private void cmdStart(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage("\u00A7eUsage: /dungeon start <id>");
            return;
        }
        String dungeonId = args[1];
        boolean adminBypass = player.hasPermission("walhalla.admin") || player.isOp();
        List<Player> party = dungeonManager.resolvePartyMembers(player);

        if (adminBypass && !dungeonManager.hasKey(player, dungeonId)) {
            player.sendMessage("\u00A77Admin bypass active: starting without a key.");
        }

        DungeonManager.StartResult result = dungeonManager.startSession(player, dungeonId, party, adminBypass);
        switch (result) {
            case OK -> {
                String names = party.stream().map(Player::getName).reduce((a, b) -> a + ", " + b).orElse(player.getName());
                for (Player member : party) {
                    member.sendMessage("\u00A7aDungeon started: \u00A7e" + dungeonId + " \u00A77- party: " + names);
                    member.sendMessage("\u00A77Objective: defeat all dungeon mobs to clear and get rewards.");
                }
            }
            case DUNGEON_NOT_FOUND -> player.sendMessage("\u00A7cUnknown dungeon: " + dungeonId);
            case WORLD_NOT_FOUND -> player.sendMessage("\u00A7cDungeon world is not loaded. Ask an admin to run /dungeon worldcheck.");
            case ALREADY_IN_DUNGEON -> player.sendMessage("\u00A7cYou are already in a dungeon session.");
            case NOT_ENOUGH_PLAYERS -> {
                DungeonDefinition definition = dungeonManager.getDefinition(dungeonId);
                int minPlayers = definition != null ? definition.getType().minPlayers : 1;
                player.sendMessage("\u00A7cNeed at least " + minPlayers + " players for this dungeon.");
            }
            case TOO_MANY_PLAYERS -> {
                DungeonDefinition definition = dungeonManager.getDefinition(dungeonId);
                int maxPlayers = definition != null ? definition.getType().maxPlayers : 1;
                player.sendMessage("\u00A7cYour party is too large for this dungeon (max " + maxPlayers + ").");
            }
            case NO_KEY -> player.sendMessage("\u00A7cYou do not have a key for dungeon \u00A7e" + dungeonId + "\u00A7c.");
        }
    }

    private void cmdStatus(Player player) {
        String status = dungeonManager.getSessionStatusLine(player);
        if (status == null) {
            player.sendMessage("\u00A77No active dungeon session.");
            return;
        }
        player.sendMessage("\u00A76Dungeon status: \u00A7f" + status);
    }

    private void cmdExit(Player player) {
        if (dungeonManager.exitPlayer(player)) {
            player.sendMessage("\u00A7aYou left the dungeon.");
        } else {
            player.sendMessage("\u00A77You are not in an active dungeon.");
        }
    }

    private void cmdWorldCheck(Player player) {
        if (!player.hasPermission("walhalla.admin")) {
            player.sendMessage("\u00A7cNo permission.");
            return;
        }
        boolean warmed = dungeonManager.warmupInstanceWorld();
        if (warmed) {
            player.sendMessage("\u00A7aInstance world OK: \u00A7f" + dungeonManager.getInstanceWorldStatusLine());
        } else {
            player.sendMessage("\u00A7cInstance world failed to load: \u00A7f" + dungeonManager.getInstanceWorldStatusLine());
        }
    }

    private void cmdTokens(Player player, String[] args) {
        UUID target = player.getUniqueId();
        String name = player.getName();
        if (args.length >= 2 && player.hasPermission("walhalla.admin")) {
            Player targetPlayer = Bukkit.getPlayerExact(args[1]);
            if (targetPlayer != null) {
                target = targetPlayer.getUniqueId();
                name = targetPlayer.getName();
            }
        }
        String finalName = name;
        tokenManager.getTokensAsync(target, tokens ->
            player.sendMessage("\u00A7b" + finalName + " \u00A77has \u00A7b" + tokens + " dungeon tokens\u00A77.")
        );
    }

    private void cmdComplete(Player player) {
        if (!player.hasPermission("walhalla.admin")) {
            player.sendMessage("\u00A7cNo permission.");
            return;
        }
        DungeonSession session = dungeonManager.getSessionOf(player.getUniqueId());
        if (session == null) {
            player.sendMessage("\u00A7cYou are not in an active session.");
            return;
        }
        dungeonManager.completeSession(session.getSessionId());
        player.sendMessage("\u00A7aSession completed and rewards distributed.");
    }

    /**
     * /dungeon key give <type> <dungeon_id> [player]
     */
    private void cmdKey(Player player, String[] args) {
        if (!player.hasPermission("walhalla.admin")) {
            player.sendMessage("\u00A7cNo permission.");
            return;
        }
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon key give <type> <id> [player]");
            return;
        }

        DungeonType type;
        try {
            type = DungeonType.valueOf(args[2].toUpperCase(Locale.ROOT));
        } catch (Exception ignored) {
            player.sendMessage("\u00A7cInvalid type. Use: CONTESTED, DANGEROUS, BLACK, CORRUPTED");
            return;
        }

        String dungeonId = args[3];
        Player target = args.length >= 5 ? Bukkit.getPlayerExact(args[4]) : player;
        if (target == null) {
            player.sendMessage("\u00A7cPlayer not online.");
            return;
        }

        target.getInventory().addItem(DungeonKey.create(type, dungeonId));
        target.sendMessage("\u00A7aYou received a \u00A7e" + type.name() + " \u00A7adungeon key for \u00A7f" + dungeonId + "\u00A7a.");
        if (!target.getUniqueId().equals(player.getUniqueId())) {
            player.sendMessage("\u00A7aKey given to " + target.getName() + ".");
        }
    }

    /**
     * /dungeon portal rebuild [id|all]
     */
    private void cmdPortal(Player player, String[] args) {
        if (!player.hasPermission("walhalla.admin")) {
            player.sendMessage("\u00A7cNo permission.");
            return;
        }
        if (args.length < 2 || !args[1].equalsIgnoreCase("rebuild")) {
            player.sendMessage("\u00A7eUsage: /dungeon portal rebuild [id|all]");
            return;
        }

        if (args.length >= 3 && !args[2].equalsIgnoreCase("all")) {
            String dungeonId = args[2];
            if (portalManager.rebuildPortal(dungeonId)) {
                player.sendMessage("\u00A7aPortal rebuilt for dungeon \u00A7e" + dungeonId + "\u00A7a.");
            } else {
                player.sendMessage("\u00A7cCould not rebuild portal. Unknown dungeon id or missing world.");
            }
            return;
        }

        int count = portalManager.rebuildConfiguredPortals();
        player.sendMessage("\u00A7aRebuilt \u00A7e" + count + "\u00A7a dungeon portals.");
    }

    private char tierColor(DungeonType type) {
        return switch (type) {
            case CONTESTED -> 'a';
            case DANGEROUS -> 'e';
            case BLACK -> 'c';
            case CORRUPTED -> '5';
        };
    }

    private String fmt(double number) {
        return String.format(Locale.US, "%.1f", number);
    }

    private void sendHelp(Player player) {
        player.sendMessage("\u00A76=== /dungeon commands ===");
        player.sendMessage("\u00A7e/dungeon list              \u00A77- list all dungeons");
        player.sendMessage("\u00A7e/dungeon info <id>         \u00A77- dungeon details");
        player.sendMessage("\u00A7e/dungeon start <id>        \u00A77- start with your current party (need key)");
        player.sendMessage("\u00A7e/dungeon status            \u00A77- show your active dungeon state");
        player.sendMessage("\u00A7e/dungeon exit              \u00A77- leave current dungeon run");
        player.sendMessage("\u00A7e/dungeon tokens [player]   \u00A77- check dungeon tokens");
        if (player.hasPermission("walhalla.admin")) {
            player.sendMessage("\u00A77Admin bypass: \u00A7e/dungeon start \u00A77does not require a key.");
            player.sendMessage("\u00A7e/dungeon worldcheck        \u00A77- [OP] verify/load instance world");
            player.sendMessage("\u00A7e/dungeon complete          \u00A77- [OP] force-complete session");
            player.sendMessage("\u00A7e/dungeon key give <type> <id> [player] \u00A77- [OP] give key");
            player.sendMessage("\u00A7e/dungeon portal rebuild [id|all] \u00A77- [OP] rebuild cave portals");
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
            sender.sendMessage("\u00A7cPlayer not online: " + args[2]);
            return;
        }

        List<Player> party = dungeonManager.resolvePartyMembers(target);
        DungeonManager.StartResult result = dungeonManager.startSession(target, dungeonId, party, true);
        switch (result) {
            case OK -> {
                sender.sendMessage("\u00A7aDungeon started for " + target.getName() + " (console bypass active).");
                target.sendMessage("\u00A7eDungeon started by console/admin.");
            }
            case DUNGEON_NOT_FOUND -> sender.sendMessage("\u00A7cUnknown dungeon: " + dungeonId);
            case WORLD_NOT_FOUND -> sender.sendMessage("\u00A7cDungeon world is not loaded. Try /dungeon worldcheck.");
            case ALREADY_IN_DUNGEON -> sender.sendMessage("\u00A7cTarget is already in an active dungeon session.");
            case NOT_ENOUGH_PLAYERS -> sender.sendMessage("\u00A7cParty requirements are not met for this dungeon.");
            case TOO_MANY_PLAYERS -> sender.sendMessage("\u00A7cParty size exceeds this dungeon limit.");
            case NO_KEY -> sender.sendMessage("\u00A7cUnexpected key check failure.");
        }
    }

    private void cmdCompleteConsole(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("Usage: /dungeon complete <player>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage("\u00A7cPlayer not online: " + args[1]);
            return;
        }
        DungeonSession session = dungeonManager.getSessionOf(target.getUniqueId());
        if (session == null) {
            sender.sendMessage("\u00A7cPlayer is not in an active dungeon session.");
            return;
        }
        dungeonManager.completeSession(session.getSessionId());
        sender.sendMessage("\u00A7aDungeon session force-completed for " + target.getName() + ".");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) {
            return List.of("list", "info", "start", "status", "instancestatus", "exit", "worldcheck", "tokens", "complete", "key", "portal");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("info")) {
            return new ArrayList<>(dungeonManager.getAllDefinitions().stream().map(DungeonDefinition::getId).toList());
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("start")) {
            return new ArrayList<>(dungeonManager.getAllDefinitions().stream().map(DungeonDefinition::getId).toList());
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("key")) {
            return List.of("give");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("portal")) {
            return List.of("rebuild");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("key")) {
            return List.of("CONTESTED", "DANGEROUS", "BLACK", "CORRUPTED");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("portal")) {
            List<String> ids = new ArrayList<>();
            ids.add("all");
            ids.addAll(dungeonManager.getAllDefinitions().stream().map(DungeonDefinition::getId).toList());
            return ids;
        }
        return Collections.emptyList();
    }
}
