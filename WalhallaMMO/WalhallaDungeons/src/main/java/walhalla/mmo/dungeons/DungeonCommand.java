package walhalla.mmo.dungeons;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.dungeons.model.DungeonBlueprint;
import walhalla.mmo.dungeons.model.DungeonDefinition;
import walhalla.mmo.dungeons.model.DungeonKey;
import walhalla.mmo.dungeons.model.DungeonMode;
import walhalla.mmo.dungeons.model.DungeonSession;
import walhalla.mmo.dungeons.model.DungeonType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * /dungeon list|maps|mapinfo|instancestatus|info|start|tokens|continue|exit|buykey|sellkeys|setportal|settier|setplayers|setmap|complete|key
 */
public class DungeonCommand implements CommandExecutor, TabCompleter {

    private static final int KEY_PRICE_CONTESTED = 500;
    private static final int KEY_PRICE_DANGEROUS = 1200;
    private static final int KEY_PRICE_BLACK = 3500;
    private static final int KEY_PRICE_CORRUPTED = 8000;

    private final WalhallaDungeonsPlugin plugin;
    private final DungeonManager dungeonManager;
    private final TokenManager tokenManager;
    private final DungeonPortalManager portalManager;
    private final DungeonBlueprintManager blueprintManager;

    public DungeonCommand(
        WalhallaDungeonsPlugin plugin,
        DungeonManager dungeonManager,
        TokenManager tokenManager,
        DungeonPortalManager portalManager
    ) {
        this.plugin = plugin;
        this.dungeonManager = dungeonManager;
        this.tokenManager = tokenManager;
        this.portalManager = portalManager;
        this.blueprintManager = plugin.getBlueprintManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) {
                sendHelp(p);
            } else {
                sender.sendMessage("Usage: /dungeon <start|complete> ...");
            }
            return true;
        }

        if (!(sender instanceof Player p)) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "start" -> cmdStartConsole(sender, args);
                case "complete" -> cmdCompleteConsole(sender, args);
                case "cleanup" -> {
                    int sessionsClosed = dungeonManager.adminCleanupSessions();
                    int mobsPurged = dungeonManager.adminPurgeTaggedDungeonMobs();
                    sender.sendMessage("Dungeon cleanup completed. sessions=" + sessionsClosed + ", taggedMobs=" + mobsPurged);
                }
                default -> sender.sendMessage("Console: /dungeon start <id> <player> | /dungeon complete <player> | /dungeon cleanup");
            }
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "list" -> cmdList(p);
            case "maps" -> cmdMaps(p);
            case "mapinfo" -> cmdMapInfo(p, args);
            case "instancestatus" -> cmdInstanceStatus(p);
            case "info" -> cmdInfo(p, args);
            case "start" -> cmdStart(p, args);
            case "tokens" -> cmdTokens(p, args);
            case "continue" -> cmdContinue(p);
            case "exit" -> cmdExit(p);
            case "complete" -> cmdComplete(p);
            case "cleanup" -> cmdCleanup(p);
            case "key" -> cmdKey(p, args);
            case "buykey" -> cmdBuyKey(p, args);
            case "sellkeys" -> cmdSellKeys(p);
            case "setportal" -> cmdSetPortal(p, args);
            case "settier" -> cmdSetTier(p, args);
            case "setplayers" -> cmdSetPlayers(p, args);
            case "setmap" -> cmdSetMap(p, args);
            default -> sendHelp(p);
        }
        return true;
    }

    private void cmdList(Player p) {
        Collection<DungeonDefinition> defs = dungeonManager.getAllDefinitions();
        p.sendMessage("\u00A76=== Dungeons (" + defs.size() + ") ===");
        for (DungeonDefinition d : defs) {
            String tier = "\u00A7" + tierColor(d.getType()) + d.getType().name();
            p.sendMessage("\u00A7e" + d.getId() + " \u00A77- " + d.getDisplayName()
                + " \u00A78[" + d.getMode().name() + "] \u00A77[" + tier + "\u00A77]"
                + " \u00A7f(" + d.getMinPlayers() + "-" + d.getMaxPlayers() + "p)");
        }
    }

    private void cmdMaps(Player p) {
        Collection<DungeonBlueprint> all = blueprintManager.getAll();
        if (all.isEmpty()) {
            p.sendMessage("\u00A77No dungeon blueprints loaded.");
            return;
        }
        p.sendMessage("\u00A76=== Dungeon Blueprints (" + all.size() + ") ===");
        for (DungeonBlueprint blueprint : all) {
            p.sendMessage("\u00A7e" + blueprint.id() + " \u00A77- " + blueprint.displayName()
                + " \u00A78[" + blueprint.category() + "] \u00A77T" + blueprint.tier()
                + " \u00A7f(" + blueprint.minPlayers() + "-" + blueprint.maxPlayers() + "p)");
        }
    }

    private void cmdMapInfo(Player p, String[] args) {
        if (args.length < 2) {
            p.sendMessage("\u00A7eUsage: /dungeon mapinfo <blueprint_id>");
            return;
        }
        DungeonBlueprint blueprint = blueprintManager.get(args[1]);
        if (blueprint == null) {
            p.sendMessage("\u00A7cUnknown blueprint: " + args[1]);
            return;
        }
        p.sendMessage("\u00A76=== Blueprint: " + blueprint.id() + " ===");
        p.sendMessage("\u00A77Name: \u00A7f" + blueprint.displayName());
        p.sendMessage("\u00A77Category: \u00A7f" + blueprint.category());
        p.sendMessage("\u00A77Biome: \u00A7f" + blueprint.biome());
        p.sendMessage("\u00A77Tier: \u00A7fT" + blueprint.tier());
        p.sendMessage("\u00A77Players: \u00A7f" + blueprint.minPlayers() + "-" + blueprint.maxPlayers());
        p.sendMessage("\u00A77Sections: \u00A7f" + blueprint.sections());
        p.sendMessage("\u00A77Boss Arena Radius: \u00A7f" + fmt(blueprint.bossArenaRadius()));
        p.sendMessage("\u00A77Schematic: \u00A7f" + blueprint.schematicPath());
    }

    private void cmdInstanceStatus(Player p) {
        if (!p.hasPermission("walhalla.admin")) {
            p.sendMessage("\u00A7cNo permission.");
            return;
        }
        DungeonInstanceManager manager = plugin.getInstanceManager();
        if (manager == null) {
            p.sendMessage("\u00A7cInstance engine not available.");
            return;
        }
        p.sendMessage("\u00A76Instance engine: \u00A7f" + manager.debugStatus());
    }

    private void cmdInfo(Player p, String[] args) {
        if (args.length < 2) {
            p.sendMessage("\u00A7eUsage: /dungeon info <id>");
            return;
        }
        DungeonDefinition d = dungeonManager.getDefinition(args[1]);
        if (d == null) {
            p.sendMessage("\u00A7cUnknown dungeon: " + args[1]);
            return;
        }
        p.sendMessage("\u00A76=== " + d.getDisplayName() + " ===");
        p.sendMessage("\u00A77ID: \u00A7f" + d.getId());
        p.sendMessage("\u00A77Mode: \u00A7f" + d.getMode().name());
        p.sendMessage("\u00A77Tier: \u00A7f" + d.getType().name());
        p.sendMessage("\u00A77Players: \u00A7f" + d.getMinPlayers() + "-" + d.getMaxPlayers());
        p.sendMessage("\u00A77Blueprint: \u00A7f" + d.getBlueprintId());
        p.sendMessage("\u00A77Waves: \u00A7f" + d.getWaveCount() + " \u00A77Boss: \u00A7f" + d.getBossType().name());
        if (d.getMode() == DungeonMode.CITY_TOWER) {
            p.sendMessage("\u00A77Rewards: \u00A7eWCOIN stash per floor (scales each round).");
        } else {
            p.sendMessage("\u00A77Rewards base: \u00A7e" + d.getType().baseWcoin + " WCOIN \u00A77+ \u00A7b" + d.getType().baseTokens + " tokens");
        }
        p.sendMessage("\u00A77Entry: \u00A7f" + d.getWorldName() + " \u00A77(" + fmt(d.getEntryX()) + ", " + fmt(d.getEntryY()) + ", " + fmt(d.getEntryZ()) + ")");
        if (d.isKeyRequired()) {
            p.sendMessage("\u00A77Needs key: \u00A7aYes");
        }
    }

    private void cmdStart(Player p, String[] args) {
        if (args.length < 2) {
            p.sendMessage("\u00A7eUsage: /dungeon start <id>");
            return;
        }
        String dungeonId = args[1];
        boolean adminBypass = p.hasPermission("walhalla.admin") || p.isOp();
        List<Player> party = dungeonManager.resolvePartyMembers(p);
        if (adminBypass && !dungeonManager.hasKey(p, dungeonId)) {
            p.sendMessage("\u00A77Admin bypass active: starting without key.");
        }

        switch (dungeonManager.startSession(p, dungeonId, party, adminBypass)) {
            case OK -> {
                String names = party.stream().map(Player::getName).reduce((a, b) -> a + ", " + b).orElse(p.getName());
                for (Player m : party) {
                    m.sendMessage("\u00A7aDungeon started: \u00A7e" + dungeonId + " \u00A77party: " + names);
                }
            }
            case DUNGEON_NOT_FOUND -> p.sendMessage("\u00A7cUnknown dungeon: " + dungeonId);
            case WORLD_NOT_FOUND -> p.sendMessage("\u00A7cDungeon world is not loaded.");
            case ALREADY_IN_DUNGEON -> p.sendMessage("\u00A7cA party member is already in dungeon.");
            case NOT_ENOUGH_PLAYERS -> {
                DungeonDefinition d = dungeonManager.getDefinition(dungeonId);
                int min = dungeonManager.getEffectivePartyRange(d).minPlayers();
                p.sendMessage("\u00A7cNeed at least " + min + " players.");
            }
            case TOO_MANY_PLAYERS -> {
                DungeonDefinition d = dungeonManager.getDefinition(dungeonId);
                int max = dungeonManager.getEffectivePartyRange(d).maxPlayers();
                p.sendMessage("\u00A7cParty too large for this dungeon. Max: " + max);
            }
            case NO_KEY -> p.sendMessage("\u00A7cMissing key for dungeon \u00A7e" + dungeonId + "\u00A7c.");
            case INSTANCE_UNAVAILABLE -> p.sendMessage("\u00A7cInstance engine unavailable for this dungeon. No mobs were spawned.");
        }
    }

    private void cmdTokens(Player p, String[] args) {
        UUID target = p.getUniqueId();
        String name = p.getName();
        if (args.length >= 2 && p.hasPermission("walhalla.admin")) {
            Player t = Bukkit.getPlayerExact(args[1]);
            if (t != null) {
                target = t.getUniqueId();
                name = t.getName();
            }
        }
        String finalName = name;
        tokenManager.getTokensAsync(target, tokens ->
            p.sendMessage("\u00A7b" + finalName + " \u00A77has \u00A7b" + tokens + " dungeon tokens\u00A77."));
    }

    private void cmdContinue(Player p) {
        if (!dungeonManager.decideTower(p.getUniqueId(), true)) {
            p.sendMessage("\u00A7cNo tower decision pending or you are not the leader.");
        } else {
            p.sendMessage("\u00A7aTower continued.");
        }
    }

    private void cmdExit(Player p) {
        if (!dungeonManager.decideTower(p.getUniqueId(), false)) {
            DungeonSession session = dungeonManager.getSessionOf(p.getUniqueId());
            if (session == null) {
                p.sendMessage("\u00A7cYou are not in an active dungeon.");
                return;
            }
            if (session.getDef().getMode() == DungeonMode.CITY_TOWER
                && (p.hasPermission("walhalla.admin") || p.isOp())) {
                dungeonManager.forceTowerExit(session.getSessionId());
                p.sendMessage("\u00A7aTower force-exit executed.");
                return;
            }
            p.sendMessage("\u00A7cNo tower decision pending.");
        } else {
            p.sendMessage("\u00A7eTower exited. Pending rewards paid.");
        }
    }

    private void cmdComplete(Player p) {
        if (!p.hasPermission("walhalla.admin")) {
            p.sendMessage("\u00A7cNo permission.");
            return;
        }
        DungeonSession session = dungeonManager.getSessionOf(p.getUniqueId());
        if (session == null) {
            p.sendMessage("\u00A7cYou are not in an active session.");
            return;
        }
        dungeonManager.completeSession(session.getSessionId());
        p.sendMessage("\u00A7aSession completed and rewards processed.");
    }

    private void cmdCleanup(Player p) {
        if (!p.hasPermission("walhalla.admin")) {
            p.sendMessage("\u00A7cNo permission.");
            return;
        }
        int sessionsClosed = dungeonManager.adminCleanupSessions();
        int mobsPurged = dungeonManager.adminPurgeTaggedDungeonMobs();
        p.sendMessage("\u00A7aDungeon cleanup completed. \u00A77sessions=" + sessionsClosed + ", taggedMobs=" + mobsPurged);
    }

    private void cmdKey(Player p, String[] args) {
        if (!p.hasPermission("walhalla.admin")) {
            p.sendMessage("\u00A7cNo permission.");
            return;
        }
        if (args.length < 4 || !"give".equalsIgnoreCase(args[1])) {
            p.sendMessage("\u00A7eUsage: /dungeon key give <type> <id> [player]");
            return;
        }
        DungeonType type;
        try {
            type = DungeonType.valueOf(args[2].toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            p.sendMessage("\u00A7cInvalid type. Use: CONTESTED, DANGEROUS, BLACK, CORRUPTED");
            return;
        }

        String dungeonId = args[3];
        Player target = args.length >= 5 ? Bukkit.getPlayerExact(args[4]) : p;
        if (target == null) {
            p.sendMessage("\u00A7cPlayer not online.");
            return;
        }
        target.getInventory().addItem(DungeonKey.create(type, dungeonId));
        target.sendMessage("\u00A7aYou received a \u00A7e" + type.name() + " \u00A7akey for \u00A7f" + dungeonId + "\u00A7a.");
        if (target != p) {
            p.sendMessage("\u00A7aKey given to " + target.getName() + ".");
        }
    }

    private void cmdBuyKey(Player p, String[] args) {
        if (args.length < 2) {
            p.sendMessage("\u00A7eUsage: /dungeon buykey <CONTESTED|DANGEROUS|BLACK|CORRUPTED>");
            return;
        }
        DungeonType type;
        try {
            type = DungeonType.valueOf(args[1].toUpperCase(Locale.ROOT));
        } catch (Exception ex) {
            p.sendMessage("\u00A7cInvalid type.");
            return;
        }

        String dungeonId = dungeonManager.randomDungeonIdForTier(type);
        if (dungeonId == null) {
            p.sendMessage("\u00A7cNo dungeon definitions for tier " + type.name());
            return;
        }
        int price = keyPrice(type);
        if (!WalhallaAPI.get().getEconomy().withdrawWcoin(p, price)) {
            p.sendMessage("\u00A7cNot enough WCOIN. Price: " + price);
            return;
        }
        p.getInventory().addItem(DungeonKey.create(type, dungeonId));
        p.sendMessage("\u00A7aCartographer sold key: \u00A7e" + type.name() + " \u00A77for \u00A76" + price + " WCOIN");
    }

    private void cmdSellKeys(Player p) {
        int sold = 0;
        int total = 0;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            var stack = inv.getItem(i);
            if (!DungeonKey.isKey(stack)) {
                continue;
            }
            DungeonType type = DungeonKey.getType(stack);
            if (type == null) {
                continue;
            }
            int amount = stack.getAmount();
            sold += amount;
            total += Math.max(1, keyPrice(type) / 4) * amount;
            inv.setItem(i, null);
        }
        if (sold <= 0) {
            p.sendMessage("\u00A77No dungeon keys to sell.");
            return;
        }
        WalhallaAPI.get().getEconomy().awardWcoin(p, total, "cartographer_key_sell");
        p.sendMessage("\u00A7aSold " + sold + " keys for \u00A76" + total + " WCOIN");
    }

    private void cmdSetPortal(Player p, String[] args) {
        if (!p.hasPermission("walhalla.admin")) {
            p.sendMessage("\u00A7cNo permission.");
            return;
        }
        if (args.length < 2) {
            p.sendMessage("\u00A7eUsage: /dungeon setportal <dungeon_id>");
            return;
        }
        String dungeonId = args[1];
        DungeonDefinition def = dungeonManager.getDefinition(dungeonId);
        if (def == null) {
            p.sendMessage("\u00A7cUnknown dungeon id: " + dungeonId);
            return;
        }
        Location loc = p.getLocation();
        plugin.getConfig().set("dungeons." + dungeonId + ".world", loc.getWorld() == null ? "world" : loc.getWorld().getName());
        plugin.getConfig().set("dungeons." + dungeonId + ".entry.x", loc.getX());
        plugin.getConfig().set("dungeons." + dungeonId + ".entry.y", loc.getY());
        plugin.getConfig().set("dungeons." + dungeonId + ".entry.z", loc.getZ());
        plugin.getConfig().set("dungeons." + dungeonId + ".entry.yaw", loc.getYaw());
        plugin.getConfig().set("dungeons." + dungeonId + ".entry.pitch", loc.getPitch());
        if (def.getMode() != DungeonMode.WORLD_RIFT) {
            plugin.getConfig().set("dungeons." + dungeonId + ".portal.permanent", true);
        }
        plugin.saveConfig();
        plugin.reloadDungeonRuntime();
        p.sendMessage("\u00A7aPortal/entry updated for \u00A7e" + dungeonId + " \u00A7aat your location.");
    }

    private void cmdSetTier(Player p, String[] args) {
        if (!p.hasPermission("walhalla.admin")) {
            p.sendMessage("\u00A7cNo permission.");
            return;
        }
        if (args.length < 3) {
            p.sendMessage("\u00A7eUsage: /dungeon settier <dungeon_id> <CONTESTED|DANGEROUS|BLACK|CORRUPTED>");
            return;
        }
        String dungeonId = args[1];
        if (dungeonManager.getDefinition(dungeonId) == null) {
            p.sendMessage("\u00A7cUnknown dungeon id: " + dungeonId);
            return;
        }
        DungeonType tier;
        try {
            tier = DungeonType.valueOf(args[2].toUpperCase(Locale.ROOT));
        } catch (Exception ex) {
            p.sendMessage("\u00A7cInvalid tier.");
            return;
        }
        plugin.getConfig().set("dungeons." + dungeonId + ".type", tier.name());
        plugin.saveConfig();
        plugin.reloadDungeonRuntime();
        p.sendMessage("\u00A7aTier updated: \u00A7e" + dungeonId + " -> " + tier.name());
    }

    private void cmdSetPlayers(Player p, String[] args) {
        if (!p.hasPermission("walhalla.admin")) {
            p.sendMessage("\u00A7cNo permission.");
            return;
        }
        if (args.length < 4) {
            p.sendMessage("\u00A7eUsage: /dungeon setplayers <dungeon_id> <min> <max>");
            return;
        }
        String dungeonId = args[1];
        if (dungeonManager.getDefinition(dungeonId) == null) {
            p.sendMessage("\u00A7cUnknown dungeon id: " + dungeonId);
            return;
        }
        int min;
        int max;
        try {
            min = Math.max(1, Integer.parseInt(args[2]));
            max = Math.max(min, Integer.parseInt(args[3]));
        } catch (Exception ex) {
            p.sendMessage("\u00A7cInvalid numbers.");
            return;
        }
        plugin.getConfig().set("dungeons." + dungeonId + ".min-players", min);
        plugin.getConfig().set("dungeons." + dungeonId + ".max-players", max);
        plugin.saveConfig();
        plugin.reloadDungeonRuntime();
        p.sendMessage("\u00A7aPlayers updated: \u00A7e" + dungeonId + " \u00A77(" + min + "-" + max + ")");
    }

    private void cmdSetMap(Player p, String[] args) {
        if (!p.hasPermission("walhalla.admin")) {
            p.sendMessage("\u00A7cNo permission.");
            return;
        }
        if (args.length < 3) {
            p.sendMessage("\u00A7eUsage: /dungeon setmap <dungeon_id> <blueprint_id>");
            return;
        }
        String dungeonId = args[1];
        DungeonDefinition definition = dungeonManager.getDefinition(dungeonId);
        if (definition == null) {
            p.sendMessage("\u00A7cUnknown dungeon id: " + dungeonId);
            return;
        }

        String blueprintId = args[2].toLowerCase(Locale.ROOT);
        DungeonBlueprint blueprint = blueprintManager.get(blueprintId);
        if (blueprint == null) {
            p.sendMessage("\u00A7cUnknown blueprint: " + blueprintId + " \u00A77(use \u00A7e/dungeon maps\u00A77).");
            return;
        }

        plugin.getConfig().set("dungeons." + dungeonId + ".layout.blueprint", blueprint.id());
        plugin.getConfig().set("dungeons." + dungeonId + ".layout.map-preset", blueprint.id());
        plugin.getConfig().set("dungeons." + dungeonId + ".layout.biome", blueprint.biome());
        plugin.getConfig().set("dungeons." + dungeonId + ".layout.sections", blueprint.sections());
        plugin.getConfig().set("dungeons." + dungeonId + ".layout.boss-arena-radius", blueprint.bossArenaRadius());
        if (definition.getMode() == DungeonMode.ADMIN_CAVE) {
            plugin.getConfig().set("dungeons." + dungeonId + ".layout.indestructible", true);
        }
        plugin.saveConfig();
        plugin.reloadDungeonRuntime();
        p.sendMessage("\u00A7aBlueprint updated: \u00A7e" + dungeonId + " -> " + blueprint.id());
    }

    private int keyPrice(DungeonType type) {
        return switch (type) {
            case CONTESTED -> KEY_PRICE_CONTESTED;
            case DANGEROUS -> KEY_PRICE_DANGEROUS;
            case BLACK -> KEY_PRICE_BLACK;
            case CORRUPTED -> KEY_PRICE_CORRUPTED;
        };
    }

    private char tierColor(DungeonType type) {
        return switch (type) {
            case CONTESTED -> 'a';
            case DANGEROUS -> 'e';
            case BLACK -> 'c';
            case CORRUPTED -> '5';
        };
    }

    private String fmt(double n) {
        return String.format(Locale.US, "%.1f", n);
    }

    private void sendHelp(Player p) {
        p.sendMessage("\u00A76=== /dungeon ===");
        p.sendMessage("\u00A7e/dungeon list \u00A77- list dungeons");
        p.sendMessage("\u00A7e/dungeon maps \u00A77- list map blueprints");
        p.sendMessage("\u00A7e/dungeon mapinfo <blueprint_id> \u00A77- show map blueprint details");
        p.sendMessage("\u00A7e/dungeon instancestatus \u00A77- show visual instance engine status");
        p.sendMessage("\u00A7e/dungeon info <id> \u00A77- show dungeon details");
        p.sendMessage("\u00A7e/dungeon start <id> \u00A77- start with current party");
        p.sendMessage("\u00A7e/dungeon continue \u00A77- tower leader continues next floor");
        p.sendMessage("\u00A7e/dungeon exit \u00A77- tower leader exits and cashes out");
        p.sendMessage("\u00A7e/dungeon buykey <tier> \u00A77- buy key from cartographer");
        p.sendMessage("\u00A7e/dungeon sellkeys \u00A77- sell all keys to cartographer");
        p.sendMessage("\u00A7e/dungeon tokens [player] \u00A77- token balance");
        if (p.hasPermission("walhalla.admin")) {
            p.sendMessage("\u00A7e/dungeon setportal <id> \u00A77- set portal/entry at your position");
            p.sendMessage("\u00A7e/dungeon settier <id> <tier> \u00A77- change dungeon tier");
            p.sendMessage("\u00A7e/dungeon setplayers <id> <min> <max> \u00A77- change allowed party size");
            p.sendMessage("\u00A7e/dungeon setmap <id> <blueprint_id> \u00A77- assign dungeon map blueprint");
            p.sendMessage("\u00A7e/dungeon complete \u00A77- force complete current session");
            p.sendMessage("\u00A7e/dungeon cleanup \u00A77- close all sessions + purge tagged mobs");
            p.sendMessage("\u00A7e/dungeon key give <tier> <id> [player] \u00A77- grant key");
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
            sender.sendMessage("Player not online: " + args[2]);
            return;
        }
        List<Player> party = dungeonManager.resolvePartyMembers(target);
        switch (dungeonManager.startSession(target, dungeonId, party, true)) {
            case OK -> sender.sendMessage("Dungeon started for " + target.getName());
            case DUNGEON_NOT_FOUND -> sender.sendMessage("Unknown dungeon: " + dungeonId);
            case WORLD_NOT_FOUND -> sender.sendMessage("Dungeon world is not loaded.");
            case ALREADY_IN_DUNGEON -> sender.sendMessage("Target or party member already in dungeon.");
            case NOT_ENOUGH_PLAYERS -> sender.sendMessage("Party requirements not met.");
            case TOO_MANY_PLAYERS -> sender.sendMessage("Party is too large.");
            case NO_KEY -> sender.sendMessage("Unexpected key check failure.");
            case INSTANCE_UNAVAILABLE -> sender.sendMessage("Instance engine unavailable; run aborted.");
        }
    }

    private void cmdCompleteConsole(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("Usage: /dungeon complete <player>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage("Player not online: " + args[1]);
            return;
        }
        DungeonSession session = dungeonManager.getSessionOf(target.getUniqueId());
        if (session == null) {
            sender.sendMessage("Player is not in an active dungeon session.");
            return;
        }
        dungeonManager.completeSession(session.getSessionId());
        sender.sendMessage("Session force-completed for " + target.getName());
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) {
            return List.of("list", "maps", "mapinfo", "instancestatus", "info", "start", "tokens", "continue", "exit",
                "complete", "cleanup", "key", "buykey", "sellkeys", "setportal", "settier", "setplayers", "setmap");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("mapinfo")) {
            return blueprintIds();
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("info")
            || args[0].equalsIgnoreCase("start")
            || args[0].equalsIgnoreCase("setportal")
            || args[0].equalsIgnoreCase("settier")
            || args[0].equalsIgnoreCase("setplayers")
            || args[0].equalsIgnoreCase("setmap"))) {
            return new ArrayList<>(dungeonManager.getAllDefinitions().stream().map(DungeonDefinition::getId).toList());
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("setmap")) {
            return blueprintIds();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("buykey")) {
            return List.of("CONTESTED", "DANGEROUS", "BLACK", "CORRUPTED");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("key")) {
            return List.of("give");
        }
        if (args.length == 3 && (args[0].equalsIgnoreCase("key") || args[0].equalsIgnoreCase("settier"))) {
            return List.of("CONTESTED", "DANGEROUS", "BLACK", "CORRUPTED");
        }
        return Collections.emptyList();
    }

    private List<String> blueprintIds() {
        return blueprintManager.getAll().stream().map(DungeonBlueprint::id).toList();
    }
}
