package walhalla.mmo.dungeons;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.dungeons.merchant.TokenMerchantGui;
import walhalla.mmo.dungeons.model.DungeonDefinition;
import walhalla.mmo.dungeons.model.DungeonKey;
import walhalla.mmo.dungeons.model.DungeonSession;
import walhalla.mmo.dungeons.model.DungeonType;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * /dungeon list|info|start|accept|deny|status|exit|worldcheck|tokens|complete|key|portal|static|tower
 */
public class DungeonCommand implements CommandExecutor, TabCompleter {

    private final DungeonManager dungeonManager;
    private final TokenManager tokenManager;
    private final DungeonPortalManager portalManager;
    private final Type2StaticDungeonManager staticDungeonManager;
    private final Type3TowerManager towerManager;
    private final JavaPlugin plugin;
    private final TokenMerchantGui merchantGui;
    private final Map<UUID, PendingPartyStart> pendingPartyStartsByLeader = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> pendingPartyStartInviteToLeader = new ConcurrentHashMap<>();

    private static final long PARTY_START_CONSENT_MS = 30_000L;

    private static final class PendingPartyStart {
        private final UUID leaderId;
        private final String dungeonId;
        private final Set<UUID> invitedMembers;
        private final Set<UUID> acceptedMembers = new HashSet<>();
        private final boolean adminBypass;
        private final long expiresAtMs;

        private PendingPartyStart(UUID leaderId, String dungeonId, Set<UUID> invitedMembers, boolean adminBypass, long expiresAtMs) {
            this.leaderId = leaderId;
            this.dungeonId = dungeonId;
            this.invitedMembers = invitedMembers;
            this.adminBypass = adminBypass;
            this.expiresAtMs = expiresAtMs;
        }

        private boolean isExpired() {
            return System.currentTimeMillis() > expiresAtMs;
        }
    }

    public DungeonCommand(
        JavaPlugin plugin,
        DungeonManager dungeonManager,
        TokenManager tokenManager,
        DungeonPortalManager portalManager,
        Type2StaticDungeonManager staticDungeonManager,
        Type3TowerManager towerManager,
        TokenMerchantGui merchantGui
    ) {
        this.plugin = plugin;
        this.dungeonManager = dungeonManager;
        this.tokenManager = tokenManager;
        this.portalManager = portalManager;
        this.staticDungeonManager = staticDungeonManager;
        this.towerManager = towerManager;
        this.merchantGui = merchantGui;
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

        cleanupExpiredPendingStarts();

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "list" -> cmdList(player);
            case "info" -> cmdInfo(player, args);
            case "start" -> cmdStart(player, args);
            case "accept" -> cmdAcceptStart(player);
            case "deny" -> cmdDenyStart(player);
            case "status", "instancestatus" -> cmdStatus(player);
            case "exit" -> cmdExit(player);
            case "worldcheck" -> cmdWorldCheck(player);
            case "tokens" -> cmdTokens(player, args);
            case "complete" -> cmdComplete(player);
            case "key" -> cmdKey(player, args);
            case "portal" -> cmdPortal(player, args);
            case "static" -> cmdStatic(player, args);
            case "tower" -> cmdTower(player, args);
            case "merchant" -> {
                merchantGui.open(player);
            }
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
        if (tryStartSpecializedDungeon(player, dungeonId, null)) {
            return;
        }
        boolean adminBypass = player.hasPermission("walhalla.admin") || player.isOp();
        List<Player> party = dungeonManager.resolvePartyMembers(player);

        if (adminBypass && !dungeonManager.hasKey(player, dungeonId)) {
            player.sendMessage("\u00A77Admin bypass active: starting without a key.");
        }

        if (!adminBypass && party.size() > 1) {
            queuePartyStartConsent(player, dungeonId, party, false);
            return;
        }

        DungeonManager.StartResult result = dungeonManager.startSession(player, dungeonId, party, adminBypass);
        notifyStartResult(player, dungeonId, party, result);
    }

    private boolean tryStartSpecializedDungeon(Player player, String dungeonId, CommandSender consoleSender) {
        if (player == null || dungeonId == null || dungeonId.isBlank()) {
            return false;
        }

        if (towerManager != null && towerManager.isTowerDungeon(dungeonId)) {
            boolean handled = towerManager.handlePortalEnter(player, dungeonId);
            if (!handled) {
                if (consoleSender != null) {
                    consoleSender.sendMessage("\u00A7cCould not start tower dungeon: " + dungeonId);
                } else {
                    player.sendMessage("\u00A7cCould not start this tower right now.");
                }
            } else if (consoleSender != null) {
                consoleSender.sendMessage("\u00A7aTower dungeon started for " + player.getName() + ": " + dungeonId);
            }
            return true;
        }

        if (staticDungeonManager != null && staticDungeonManager.isStaticDungeon(dungeonId)) {
            boolean handled = staticDungeonManager.handlePortalEnter(player, dungeonId);
            if (!handled) {
                if (consoleSender != null) {
                    consoleSender.sendMessage("\u00A7cCould not start static dungeon: " + dungeonId);
                } else {
                    player.sendMessage("\u00A7cCould not start this static dungeon right now.");
                }
            } else if (consoleSender != null) {
                consoleSender.sendMessage("\u00A7aStatic dungeon started for " + player.getName() + ": " + dungeonId);
            }
            return true;
        }
        return false;
    }

    private void queuePartyStartConsent(Player leader, String dungeonId, List<Player> party, boolean adminBypass) {
        UUID leaderId = leader.getUniqueId();
        clearPendingPartyStart(leaderId, false);

        Set<UUID> invited = new HashSet<>();
        for (Player member : party) {
            if (member != null && member.isOnline()) {
                invited.add(member.getUniqueId());
            }
        }
        if (!invited.contains(leaderId)) {
            invited.add(leaderId);
        }

        PendingPartyStart pending = new PendingPartyStart(
            leaderId,
            dungeonId,
            invited,
            adminBypass,
            System.currentTimeMillis() + PARTY_START_CONSENT_MS
        );
        pending.acceptedMembers.add(leaderId);
        pendingPartyStartsByLeader.put(leaderId, pending);

        for (UUID memberId : invited) {
            if (!memberId.equals(leaderId)) {
                pendingPartyStartInviteToLeader.put(memberId, leaderId);
            }
        }

        leader.sendMessage("\u00A7eParty consent requested for dungeon \u00A7f" + dungeonId + "\u00A7e.");
        leader.sendMessage("\u00A77Waiting \u00A7f30s\u00A77 for all party members to type \u00A7a/dungeon accept\u00A77.");

        for (UUID memberId : invited) {
            if (memberId.equals(leaderId)) continue;
            Player member = Bukkit.getPlayer(memberId);
            if (member == null) continue;
            member.sendMessage("\u00A7e" + leader.getName() + "\u00A77 wants to start dungeon \u00A7f" + dungeonId + "\u00A77.");
            member.sendMessage("\u00A7a/dungeon accept \u00A77to join, or \u00A7c/dungeon deny \u00A77to cancel.");
        }
    }

    private void cmdAcceptStart(Player player) {
        UUID playerId = player.getUniqueId();
        UUID leaderId = pendingPartyStartInviteToLeader.remove(playerId);
        if (leaderId == null) {
            player.sendMessage("\u00A77You have no pending dungeon invite.");
            return;
        }

        PendingPartyStart pending = pendingPartyStartsByLeader.get(leaderId);
        if (pending == null || pending.isExpired()) {
            clearPendingPartyStart(leaderId, false);
            player.sendMessage("\u00A7cDungeon invite expired.");
            return;
        }
        if (!pending.invitedMembers.contains(playerId)) {
            player.sendMessage("\u00A7cThis invite is no longer valid.");
            return;
        }

        pending.acceptedMembers.add(playerId);
        player.sendMessage("\u00A7aYou accepted the dungeon invite.");
        Player leader = Bukkit.getPlayer(leaderId);
        if (leader != null) {
            leader.sendMessage("\u00A7a" + player.getName() + " accepted \u00A77("
                + pending.acceptedMembers.size() + "/" + pending.invitedMembers.size() + ").");
        }

        if (!pending.acceptedMembers.containsAll(pending.invitedMembers)) {
            return;
        }

        if (leader == null || !leader.isOnline()) {
            clearPendingPartyStart(leaderId, true);
            player.sendMessage("\u00A7cLeader went offline. Invite canceled.");
            return;
        }

        List<Player> launchParty = pending.invitedMembers.stream()
            .map(Bukkit::getPlayer)
            .filter(p -> p != null && p.isOnline())
            .toList();

        if (launchParty.size() != pending.invitedMembers.size()) {
            clearPendingPartyStart(leaderId, true);
            leader.sendMessage("\u00A7cSome party members are offline. Start canceled.");
            return;
        }

        DungeonManager.StartResult result = dungeonManager.startSession(
            leader,
            pending.dungeonId,
            launchParty,
            pending.adminBypass
        );
        clearPendingPartyStart(leaderId, true);
        notifyStartResult(leader, pending.dungeonId, launchParty, result);
    }

    private void cmdDenyStart(Player player) {
        UUID leaderId = pendingPartyStartInviteToLeader.remove(player.getUniqueId());
        if (leaderId == null) {
            player.sendMessage("\u00A77You have no pending dungeon invite.");
            return;
        }
        PendingPartyStart pending = pendingPartyStartsByLeader.get(leaderId);
        if (pending == null) {
            player.sendMessage("\u00A77Dungeon invite is already closed.");
            return;
        }

        Player leader = Bukkit.getPlayer(leaderId);
        if (leader != null) {
            leader.sendMessage("\u00A7c" + player.getName() + " denied the dungeon invite.");
        }
        clearPendingPartyStart(leaderId, true);
        player.sendMessage("\u00A7eDungeon invite declined.");
    }

    private void notifyStartResult(Player initiator, String dungeonId, List<Player> party, DungeonManager.StartResult result) {
        switch (result) {
            case OK -> {
                String names = party.stream().map(Player::getName).reduce((a, b) -> a + ", " + b).orElse(initiator.getName());
                for (Player member : party) {
                    member.sendMessage("\u00A7aDungeon started: \u00A7e" + dungeonId + " \u00A77- party: " + names);
                    member.sendMessage("\u00A77Objective: defeat all dungeon mobs to clear and get rewards.");
                }
            }
            case DUNGEON_NOT_FOUND -> initiator.sendMessage("\u00A7cUnknown dungeon: " + dungeonId);
            case WORLD_NOT_FOUND -> initiator.sendMessage("\u00A7cDungeon world is not loaded. Ask an admin to run /dungeon worldcheck.");
            case ALREADY_IN_DUNGEON -> initiator.sendMessage("\u00A7cYou are already in a dungeon session.");
            case NOT_ENOUGH_PLAYERS -> {
                DungeonDefinition definition = dungeonManager.getDefinition(dungeonId);
                int minPlayers = definition != null ? definition.getType().minPlayers : 1;
                initiator.sendMessage("\u00A7cNeed at least " + minPlayers + " players for this dungeon.");
            }
            case TOO_MANY_PLAYERS -> {
                DungeonDefinition definition = dungeonManager.getDefinition(dungeonId);
                int maxPlayers = definition != null ? definition.getType().maxPlayers : 1;
                initiator.sendMessage("\u00A7cYour party is too large for this dungeon (max " + maxPlayers + ").");
            }
            case NO_KEY -> initiator.sendMessage("\u00A7cYou do not have a key for dungeon \u00A7e" + dungeonId + "\u00A7c.");
        }
    }

    private void cleanupExpiredPendingStarts() {
        for (Map.Entry<UUID, PendingPartyStart> entry : pendingPartyStartsByLeader.entrySet()) {
            PendingPartyStart pending = entry.getValue();
            if (pending != null && pending.isExpired()) {
                clearPendingPartyStart(entry.getKey(), true);
            }
        }
    }

    private void clearPendingPartyStart(UUID leaderId, boolean notifyMembers) {
        PendingPartyStart removed = pendingPartyStartsByLeader.remove(leaderId);
        if (removed == null) return;

        pendingPartyStartInviteToLeader.entrySet().removeIf(e -> e.getValue().equals(leaderId));

        if (notifyMembers) {
            for (UUID memberId : removed.invitedMembers) {
                Player member = Bukkit.getPlayer(memberId);
                if (member != null && !memberId.equals(leaderId)) {
                    member.sendMessage("\u00A77Dungeon invite canceled.");
                }
            }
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
        } else if (staticDungeonManager != null && staticDungeonManager.forceExit(player)) {
            player.sendMessage("\u00A7aYou left the static dungeon.");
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
     * /dungeon portal clear [id|all]
     */
    private void cmdPortal(Player player, String[] args) {
        if (!player.hasPermission("walhalla.admin")) {
            player.sendMessage("\u00A7cNo permission.");
            return;
        }
        if (args.length < 2) {
            player.sendMessage("\u00A7eUsage: /dungeon portal <rebuild|clear> [id|all]");
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        if (!action.equals("rebuild") && !action.equals("clear")) {
            player.sendMessage("\u00A7eUsage: /dungeon portal <rebuild|clear> [id|all]");
            return;
        }

        if (args.length >= 3 && !args[2].equalsIgnoreCase("all")) {
            String dungeonId = args[2];
            boolean changed = action.equals("rebuild")
                ? portalManager.rebuildPortal(dungeonId)
                : portalManager.clearConfiguredPortal(dungeonId);
            if (changed) {
                if (action.equals("rebuild")) {
                    player.sendMessage("\u00A7aPortal rebuilt for dungeon \u00A7e" + dungeonId + "\u00A7a.");
                } else {
                    player.sendMessage("\u00A7aPortal structure cleared for dungeon \u00A7e" + dungeonId + "\u00A7a.");
                }
            } else {
                player.sendMessage("\u00A7cCould not " + action + " portal. Unknown dungeon id or missing world.");
            }
            return;
        }

        if (action.equals("rebuild")) {
            int count = portalManager.rebuildConfiguredPortals();
            player.sendMessage("\u00A7aRebuilt \u00A7e" + count + "\u00A7a dungeon portals.");
        } else {
            int count = portalManager.clearConfiguredPortals();
            player.sendMessage("\u00A7aCleared \u00A7e" + count + "\u00A7a dungeon portal structures.");
        }
    }

    /**
     * /dungeon static install <id> [zone_mode] [map_key]
     * /dungeon static setboss <id> <boss_id> [boss_type]
     * /dungeon static setreward <id> <wcoin> <tokens>
     * /dungeon static setportal <id>
     * /dungeon static setmap <id> <map_key>
     * /dungeon static setentry <id>
     * /dungeon static setexit <id>
     * /dungeon static setbossspawn <id>
     * /dungeon static setspawnradius <id> <radius>
     * /dungeon static setzone <id> <safe_pve|orange_pvp_no_loss|red_pvp|black_pvp>
     * /dungeon static setdifficulty <id> <easy|normal|hard|elite>
     * /dungeon static mobspawn <add|list|remove|clear> <id> [index]
     * /dungeon static chest <save|list|remove|clear> <id> [index]
     * /dungeon static list
     * /dungeon static uninstall <id>
     */
    private void cmdStatic(Player player, String[] args) {
        if (!player.hasPermission("walhalla.admin")) {
            player.sendMessage("\u00A7cNo permission.");
            return;
        }
        if (args.length < 2) {
            player.sendMessage("\u00A7eUsage: /dungeon static <list|install|uninstall|setboss|setreward|setportal|setmap|setentry|setexit|setbossspawn|setspawnradius|setzone|setdifficulty|mobspawn|chest> ...");
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "list" -> cmdStaticList(player);
            case "install" -> cmdStaticInstall(player, args);
            case "uninstall", "delete", "remove" -> cmdStaticUninstall(player, args);
            case "setboss" -> cmdStaticSetBoss(player, args);
            case "setreward" -> cmdStaticSetReward(player, args);
            case "setportal" -> cmdStaticSetPortal(player, args);
            case "setmap" -> cmdStaticSetMap(player, args);
            case "setentry" -> cmdStaticSetEntry(player, args);
            case "setexit" -> cmdStaticSetExit(player, args);
            case "setbossspawn" -> cmdStaticSetBossSpawn(player, args);
            case "setspawnradius" -> cmdStaticSetSpawnRadius(player, args);
            case "setzone" -> cmdStaticSetZone(player, args);
            case "setdifficulty" -> cmdStaticSetDifficulty(player, args);
            case "mobspawn" -> cmdStaticMobSpawn(player, args);
            case "chest" -> cmdStaticChest(player, args);
            default -> player.sendMessage("\u00A7cUnknown static action.");
        }
    }

    private void cmdStaticList(Player player) {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("type2.dungeons");
        if (section == null || section.getKeys(false).isEmpty()) {
            player.sendMessage("\u00A77No Type2 static dungeons configured.");
            return;
        }
        player.sendMessage("\u00A76Type2 static dungeons:");
        for (String dungeonId : section.getKeys(false)) {
            String root = "type2.dungeons." + dungeonId;
            boolean enabled = plugin.getConfig().getBoolean(root + ".enabled", true);
            String world = plugin.getConfig().getString(root + ".world", "?");
            String zone = plugin.getConfig().getString(root + ".zone-mode", "safe_pve");
            String difficulty = plugin.getConfig().getString(root + ".difficulty", "normal");
            player.sendMessage("\u00A7e- " + dungeonId
                + "\u00A77 | " + (enabled ? "\u00A7aENABLED" : "\u00A7cDISABLED")
                + "\u00A77 | world=\u00A7f" + world
                + "\u00A77 | zone=\u00A7f" + zone
                + "\u00A77 | diff=\u00A7f" + difficulty);
        }
    }

    private void cmdStaticUninstall(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage("\u00A7eUsage: /dungeon static uninstall <id>");
            return;
        }
        String dungeonId = args[2].toLowerCase(Locale.ROOT);
        String root = "type2.dungeons." + dungeonId;
        if (!plugin.getConfig().contains(root) && dungeonManager.getDefinition(dungeonId) == null) {
            player.sendMessage("\u00A7cUnknown static dungeon: " + dungeonId);
            return;
        }

        int forcedOut = staticDungeonManager == null ? 0 : staticDungeonManager.forceExitPlayers(dungeonId);
        boolean portalCleared = portalManager.clearConfiguredPortal(dungeonId);

        plugin.getConfig().set(root, null);
        plugin.getConfig().set("dungeons." + dungeonId, null);
        plugin.saveConfig();

        dungeonManager.loadDefinitions(plugin.getConfig());
        if (staticDungeonManager != null) {
            staticDungeonManager.reload(plugin.getConfig());
        }
        if (towerManager != null) {
            towerManager.reload(plugin.getConfig());
        }
        portalManager.rebuildConfiguredPortals();

        player.sendMessage("\u00A7aStatic dungeon removed: \u00A7e" + dungeonId
            + "\u00A7a. Forced exits: \u00A7f" + forcedOut
            + "\u00A7a. Portal cleared: \u00A7f" + portalCleared);
    }

    private void cmdStaticInstall(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage("\u00A7eUsage: /dungeon static install <id> [zone_mode] [map_key]");
            return;
        }
        String dungeonId = args[2].toLowerCase(Locale.ROOT);
        String zoneMode = args.length >= 4 ? normalizeStaticZoneMode(args[3]) : "safe_pve";
        if (zoneMode == null) {
            player.sendMessage("\u00A7cUnknown zone mode.");
            return;
        }

        String mapPath = "";
        if (args.length >= 5) {
            mapPath = plugin.getConfig().getString("type2.map-library." + args[4] + ".schematic", "");
            if (mapPath == null || mapPath.isBlank()) {
                player.sendMessage("\u00A7cUnknown map key: " + args[4]);
                player.sendMessage("\u00A77Available map keys: \u00A7f" + String.join(", ", staticMapKeys()));
                return;
            }
        }

        Location portal = player.getLocation();
        Location entry = portal.clone().add(0.0, 1.0, 0.0);
        Location exit = entry.clone().add(2.0, 0.0, 0.0);
        Location boss = entry.clone().add(10.0, 0.0, 0.0);
        Location origin = entry.clone().add(-24.0, -6.0, -24.0);

        String dungeonType = switch (zoneMode) {
            case "black_pvp" -> "CORRUPTED";
            case "red_pvp" -> "BLACK";
            default -> "DANGEROUS";
        };

        int rewardWcoin = switch (zoneMode) {
            case "safe_pve" -> 120;
            case "orange_pvp_no_loss" -> 180;
            case "red_pvp" -> 260;
            case "black_pvp" -> 360;
            default -> 120;
        };
        int rewardTokens = switch (zoneMode) {
            case "safe_pve" -> 20;
            case "orange_pvp_no_loss" -> 28;
            case "red_pvp" -> 40;
            case "black_pvp" -> 55;
            default -> 20;
        };

        String displayName = "Static " + dungeonId.replace('_', ' ');
        String bossId = "guardian_" + dungeonId;
        String worldName = portal.getWorld() == null ? "world" : portal.getWorld().getName();

        String root = "type2.dungeons." + dungeonId;
        plugin.getConfig().set(root + ".enabled", true);
        plugin.getConfig().set(root + ".zone-mode", zoneMode);
        plugin.getConfig().set(root + ".difficulty", "normal");
        plugin.getConfig().set(root + ".world", worldName);
        writeLocation(root + ".entry", entry);
        writeLocation(root + ".exit", exit);
        plugin.getConfig().set(root + ".boss.id", bossId);
        plugin.getConfig().set(root + ".boss.type", "VINDICATOR");
        writeLocation(root + ".boss.spawn", boss);
        plugin.getConfig().set(root + ".boss.respawn-seconds", 300);
        plugin.getConfig().set(root + ".reward.wcoin", rewardWcoin);
        plugin.getConfig().set(root + ".reward.tokens", rewardTokens);
        plugin.getConfig().set(root + ".spawn-radius", 30);
        plugin.getConfig().set(root + ".protect-radius", 120);
        plugin.getConfig().set(root + ".leave-radius", 168);
        if (!mapPath.isBlank()) {
            plugin.getConfig().set(root + ".map.schematic", mapPath);
            writeLocation(root + ".map.origin", origin);
        }

        String dungeonRoot = "dungeons." + dungeonId;
        plugin.getConfig().set(dungeonRoot + ".display-name", displayName);
        plugin.getConfig().set(dungeonRoot + ".type", dungeonType);
        plugin.getConfig().set(dungeonRoot + ".world", worldName);
        writeLocation(dungeonRoot + ".entry", portal);
        plugin.getConfig().set(dungeonRoot + ".encounter.boss-id", bossId);
        plugin.getConfig().set(dungeonRoot + ".encounter.mobs", List.of(
            Map.of("type", "HUSK", "count", 8),
            Map.of("type", "SPIDER", "count", 6)
        ));

        saveAndReloadStatic(player, dungeonId, "\u00A7aType2 static dungeon installed: \u00A7e" + dungeonId + "\u00A7a.");
    }

    private void cmdStaticSetBoss(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon static setboss <id> <boss_id> [boss_type]");
            return;
        }
        String dungeonId = args[2];
        if (!ensureStaticDungeonExists(player, dungeonId)) return;
        String bossId = args[3];

        plugin.getConfig().set("type2.dungeons." + dungeonId + ".enabled", true);
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".boss.id", bossId);
        if (args.length >= 5) {
            plugin.getConfig().set("type2.dungeons." + dungeonId + ".boss.type", args[4].toUpperCase(Locale.ROOT));
        }
        saveAndReloadStatic(player, dungeonId, "\u00A7aStatic boss updated for \u00A7e" + dungeonId + "\u00A7a.");
    }

    private void cmdStaticSetReward(Player player, String[] args) {
        if (args.length < 5) {
            player.sendMessage("\u00A7eUsage: /dungeon static setreward <id> <wcoin> <tokens>");
            return;
        }
        String dungeonId = args[2];
        if (!ensureStaticDungeonExists(player, dungeonId)) return;
        int wcoin;
        int tokens;
        try {
            wcoin = Integer.parseInt(args[3]);
            tokens = Integer.parseInt(args[4]);
        } catch (Exception ignored) {
            player.sendMessage("\u00A7cInvalid numbers. Example: /dungeon static setreward " + dungeonId + " 250 40");
            return;
        }

        plugin.getConfig().set("type2.dungeons." + dungeonId + ".enabled", true);
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".reward.wcoin", Math.max(0, wcoin));
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".reward.tokens", Math.max(0, tokens));
        saveAndReloadStatic(player, dungeonId, "\u00A7aStatic rewards updated for \u00A7e" + dungeonId + "\u00A7a.");
    }

    private void cmdStaticSetPortal(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage("\u00A7eUsage: /dungeon static setportal <id>");
            return;
        }
        String dungeonId = args[2];
        if (!ensureStaticDungeonExists(player, dungeonId)) return;

        Location loc = player.getLocation();
        plugin.getConfig().set("dungeons." + dungeonId + ".world", loc.getWorld().getName());
        plugin.getConfig().set("dungeons." + dungeonId + ".entry.x", loc.getX());
        plugin.getConfig().set("dungeons." + dungeonId + ".entry.y", loc.getY());
        plugin.getConfig().set("dungeons." + dungeonId + ".entry.z", loc.getZ());
        plugin.getConfig().set("dungeons." + dungeonId + ".entry.yaw", loc.getYaw());
        plugin.getConfig().set("dungeons." + dungeonId + ".entry.pitch", loc.getPitch());
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".enabled", true);
        plugin.saveConfig();
        dungeonManager.loadDefinitions(plugin.getConfig());
        if (staticDungeonManager != null) {
            staticDungeonManager.reload(plugin.getConfig());
        }
        if (portalManager.rebuildPortal(dungeonId)) {
            player.sendMessage("\u00A7aPortal moved for \u00A7e" + dungeonId + "\u00A7a.");
        } else {
            player.sendMessage("\u00A7cPortal config saved, but rebuild failed. Verify world is loaded.");
        }
    }

    private void cmdStaticSetMap(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon static setmap <id> <map_key>");
            player.sendMessage("\u00A77Available map keys: \u00A7f" + String.join(", ", staticMapKeys()));
            return;
        }
        String dungeonId = args[2];
        String mapKey = args[3];
        if (!ensureStaticDungeonExists(player, dungeonId)) return;

        String mapPath = plugin.getConfig().getString("type2.map-library." + mapKey + ".schematic", "");
        if (mapPath == null || mapPath.isBlank()) {
            player.sendMessage("\u00A7cUnknown map key: " + mapKey);
            player.sendMessage("\u00A77Available map keys: \u00A7f" + String.join(", ", staticMapKeys()));
            return;
        }

        plugin.getConfig().set("type2.dungeons." + dungeonId + ".enabled", true);
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".map.schematic", mapPath);
        saveAndReloadStatic(player, dungeonId, "\u00A7aStatic map updated for \u00A7e" + dungeonId + "\u00A7a -> \u00A7b" + mapKey);
    }

    private void cmdStaticSetEntry(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage("\u00A7eUsage: /dungeon static setentry <id>");
            return;
        }
        String dungeonId = args[2];
        if (!ensureStaticDungeonExists(player, dungeonId)) return;
        Location loc = player.getLocation();
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".enabled", true);
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".world", loc.getWorld().getName());
        writeLocation("type2.dungeons." + dungeonId + ".entry", loc);
        saveAndReloadStatic(player, dungeonId, "\u00A7aType2 entry updated for \u00A7e" + dungeonId + "\u00A7a.");
    }

    private void cmdStaticSetExit(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage("\u00A7eUsage: /dungeon static setexit <id>");
            return;
        }
        String dungeonId = args[2];
        if (!ensureStaticDungeonExists(player, dungeonId)) return;
        Location loc = player.getLocation();
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".enabled", true);
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".world", loc.getWorld().getName());
        writeLocation("type2.dungeons." + dungeonId + ".exit", loc);
        saveAndReloadStatic(player, dungeonId, "\u00A7aType2 exit updated for \u00A7e" + dungeonId + "\u00A7a.");
    }

    private void cmdStaticSetBossSpawn(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage("\u00A7eUsage: /dungeon static setbossspawn <id>");
            return;
        }
        String dungeonId = args[2];
        if (!ensureStaticDungeonExists(player, dungeonId)) return;
        Location loc = player.getLocation();
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".enabled", true);
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".world", loc.getWorld().getName());
        writeLocation("type2.dungeons." + dungeonId + ".boss.spawn", loc);
        saveAndReloadStatic(player, dungeonId, "\u00A7aType2 boss spawn updated for \u00A7e" + dungeonId + "\u00A7a.");
    }

    private void cmdStaticSetSpawnRadius(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon static setspawnradius <id> <radius>");
            return;
        }
        String dungeonId = args[2];
        if (!ensureStaticDungeonExists(player, dungeonId)) return;
        int radius;
        try {
            radius = Integer.parseInt(args[3]);
        } catch (Exception ignored) {
            player.sendMessage("\u00A7cInvalid radius.");
            return;
        }
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".enabled", true);
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".spawn-radius", Math.max(8, radius));
        saveAndReloadStatic(player, dungeonId, "\u00A7aType2 spawn radius updated for \u00A7e" + dungeonId + "\u00A7a.");
    }

    private void cmdStaticSetZone(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon static setzone <id> <safe_pve|orange_pvp_no_loss|red_pvp|black_pvp>");
            return;
        }
        String dungeonId = args[2];
        if (!ensureStaticDungeonExists(player, dungeonId)) return;
        String mode = normalizeStaticZoneMode(args[3]);
        if (mode == null) {
            player.sendMessage("\u00A7cUnknown zone mode.");
            return;
        }
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".enabled", true);
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".zone-mode", mode);
        saveAndReloadStatic(player, dungeonId, "\u00A7aType2 zone mode updated for \u00A7e" + dungeonId + "\u00A7a -> \u00A7f" + mode);
    }

    private void cmdStaticSetDifficulty(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon static setdifficulty <id> <easy|normal|hard|elite>");
            return;
        }
        String dungeonId = args[2];
        if (!ensureStaticDungeonExists(player, dungeonId)) return;
        String difficulty = normalizeStaticDifficulty(args[3]);
        if (difficulty == null) {
            player.sendMessage("\u00A7cUnknown difficulty.");
            return;
        }
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".enabled", true);
        plugin.getConfig().set("type2.dungeons." + dungeonId + ".difficulty", difficulty);
        saveAndReloadStatic(player, dungeonId, "\u00A7aType2 difficulty updated for \u00A7e" + dungeonId + "\u00A7a -> \u00A7f" + difficulty);
    }

    private void cmdStaticMobSpawn(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon static mobspawn <add|list|remove|clear> <id> [index]");
            return;
        }
        String sub = args[2].toLowerCase(Locale.ROOT);
        String dungeonId = args[3];
        if (!ensureStaticDungeonExists(player, dungeonId)) return;
        String path = "type2.dungeons." + dungeonId + ".mob-spawns";

        switch (sub) {
            case "add" -> {
                List<Map<?, ?>> existing = plugin.getConfig().getMapList(path);
                List<Map<String, Object>> spawns = new ArrayList<>();
                for (Map<?, ?> map : existing) {
                    spawns.add(toStringKeyMap(map));
                }
                spawns.add(locationMap(player.getLocation()));
                plugin.getConfig().set(path, spawns);
                saveAndReloadStatic(player, dungeonId, "\u00A7aMob spawn added to \u00A7e" + dungeonId + "\u00A7a.");
            }
            case "list" -> {
                List<Map<?, ?>> spawns = plugin.getConfig().getMapList(path);
                if (spawns.isEmpty()) {
                    player.sendMessage("\u00A77No manual mob spawns configured.");
                    return;
                }
                player.sendMessage("\u00A76Manual mob spawns for \u00A7e" + dungeonId + "\u00A76:");
                for (int i = 0; i < spawns.size(); i++) {
                    player.sendMessage("\u00A77" + (i + 1) + ". \u00A7f" + formatLocationMap(spawns.get(i)));
                }
            }
            case "remove" -> {
                if (args.length < 5) {
                    player.sendMessage("\u00A7eUsage: /dungeon static mobspawn remove <id> <index>");
                    return;
                }
                int index;
                try {
                    index = Integer.parseInt(args[4]) - 1;
                } catch (Exception ignored) {
                    player.sendMessage("\u00A7cInvalid index.");
                    return;
                }
                List<Map<?, ?>> existing = plugin.getConfig().getMapList(path);
                if (index < 0 || index >= existing.size()) {
                    player.sendMessage("\u00A7cIndex out of range.");
                    return;
                }
                List<Map<String, Object>> spawns = new ArrayList<>();
                for (Map<?, ?> map : existing) {
                    spawns.add(toStringKeyMap(map));
                }
                spawns.remove(index);
                plugin.getConfig().set(path, spawns);
                saveAndReloadStatic(player, dungeonId, "\u00A7aMob spawn removed from \u00A7e" + dungeonId + "\u00A7a.");
            }
            case "clear" -> {
                plugin.getConfig().set(path, List.of());
                saveAndReloadStatic(player, dungeonId, "\u00A7aAll manual mob spawns cleared for \u00A7e" + dungeonId + "\u00A7a.");
            }
            default -> player.sendMessage("\u00A7eUsage: /dungeon static mobspawn <add|list|remove|clear> <id> [index]");
        }
    }

    private void cmdStaticChest(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon static chest <save|list|remove|clear> <id> [index]");
            return;
        }
        String sub = args[2].toLowerCase(Locale.ROOT);
        String dungeonId = args[3];
        if (!ensureStaticDungeonExists(player, dungeonId)) return;
        String path = "type2.dungeons." + dungeonId + ".chests";

        switch (sub) {
            case "save", "add" -> {
                Block target = player.getTargetBlockExact(6);
                if (target == null || !(target.getState() instanceof Container container)) {
                    player.sendMessage("\u00A7cLook at a chest/container within 6 blocks.");
                    return;
                }
                List<Map<?, ?>> existing = plugin.getConfig().getMapList(path);
                List<Map<String, Object>> chests = new ArrayList<>();
                for (Map<?, ?> map : existing) {
                    chests.add(toStringKeyMap(map));
                }

                Map<String, Object> chest = locationMap(target.getLocation());
                List<Map<String, Object>> items = new ArrayList<>();
                ItemStack[] contents = container.getInventory().getContents();
                for (int slot = 0; slot < contents.length; slot++) {
                    ItemStack item = contents[slot];
                    if (item == null || item.getType().isAir()) continue;
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("slot", slot);
                    row.put("item", item.clone());
                    items.add(row);
                }
                chest.put("items", items);
                chests.add(chest);
                plugin.getConfig().set(path, chests);
                saveAndReloadStatic(player, dungeonId, "\u00A7aChest template saved for \u00A7e" + dungeonId + "\u00A7a.");
            }
            case "list" -> {
                List<Map<?, ?>> chests = plugin.getConfig().getMapList(path);
                if (chests.isEmpty()) {
                    player.sendMessage("\u00A77No chest templates configured.");
                    return;
                }
                player.sendMessage("\u00A76Chest templates for \u00A7e" + dungeonId + "\u00A76:");
                for (int i = 0; i < chests.size(); i++) {
                    Map<?, ?> row = chests.get(i);
                    int slots = 0;
                    Object rawItems = row.get("items");
                    if (rawItems instanceof List<?> list) {
                        slots = list.size();
                    }
                    player.sendMessage("\u00A77" + (i + 1) + ". \u00A7f" + formatLocationMap(row) + " \u00A78(" + slots + " slot entries)");
                }
            }
            case "remove" -> {
                if (args.length < 5) {
                    player.sendMessage("\u00A7eUsage: /dungeon static chest remove <id> <index>");
                    return;
                }
                int index;
                try {
                    index = Integer.parseInt(args[4]) - 1;
                } catch (Exception ignored) {
                    player.sendMessage("\u00A7cInvalid index.");
                    return;
                }
                List<Map<?, ?>> existing = plugin.getConfig().getMapList(path);
                if (index < 0 || index >= existing.size()) {
                    player.sendMessage("\u00A7cIndex out of range.");
                    return;
                }
                List<Map<String, Object>> chests = new ArrayList<>();
                for (Map<?, ?> map : existing) {
                    chests.add(toStringKeyMap(map));
                }
                chests.remove(index);
                plugin.getConfig().set(path, chests);
                saveAndReloadStatic(player, dungeonId, "\u00A7aChest template removed from \u00A7e" + dungeonId + "\u00A7a.");
            }
            case "clear" -> {
                plugin.getConfig().set(path, List.of());
                saveAndReloadStatic(player, dungeonId, "\u00A7aAll chest templates cleared for \u00A7e" + dungeonId + "\u00A7a.");
            }
            default -> player.sendMessage("\u00A7eUsage: /dungeon static chest <save|list|remove|clear> <id> [index]");
        }
    }

    private Map<String, Object> locationMap(Location location) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("world", location.getWorld() == null ? "" : location.getWorld().getName());
        map.put("x", location.getX());
        map.put("y", location.getY());
        map.put("z", location.getZ());
        map.put("yaw", location.getYaw());
        map.put("pitch", location.getPitch());
        return map;
    }

    private String formatLocationMap(Map<?, ?> map) {
        Object rawWorld = map.get("world");
        String world = rawWorld == null ? "?" : String.valueOf(rawWorld);
        double x = readMapDouble(map, "x", 0.0);
        double y = readMapDouble(map, "y", 0.0);
        double z = readMapDouble(map, "z", 0.0);
        return world + " @ " + fmt(x) + ", " + fmt(y) + ", " + fmt(z);
    }

    private double readMapDouble(Map<?, ?> map, String key, double fallback) {
        Object raw = map.get(key);
        if (raw instanceof Number number) return number.doubleValue();
        try {
            return raw == null ? fallback : Double.parseDouble(String.valueOf(raw));
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private Map<String, Object> toStringKeyMap(Map<?, ?> raw) {
        Map<String, Object> mapped = new LinkedHashMap<>();
        if (raw == null) return mapped;
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            mapped.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return mapped;
    }

    private boolean ensureStaticDungeonExists(Player player, String dungeonId) {
        if (dungeonManager.getDefinition(dungeonId) != null) return true;
        player.sendMessage("\u00A7cUnknown dungeon: " + dungeonId);
        return false;
    }

    private String normalizeStaticZoneMode(String raw) {
        if (raw == null) return null;
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "safe", "safe_pve" -> "safe_pve";
            case "orange", "orange_pvp_no_loss", "contested" -> "orange_pvp_no_loss";
            case "red", "red_pvp", "dangerous" -> "red_pvp";
            case "black", "black_pvp", "corrupted" -> "black_pvp";
            default -> null;
        };
    }

    private String normalizeStaticDifficulty(String raw) {
        if (raw == null) return null;
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "easy", "facil", "f\u00E1cil" -> "easy";
            case "normal", "medium", "medio" -> "normal";
            case "hard", "dificil", "dif\u00EDcil" -> "hard";
            case "elite", "extreme", "extremo" -> "elite";
            default -> null;
        };
    }

    private void saveAndReloadStatic(Player player, String dungeonId, String message) {
        plugin.saveConfig();
        dungeonManager.loadDefinitions(plugin.getConfig());
        if (staticDungeonManager != null) {
            staticDungeonManager.reload(plugin.getConfig());
        }
        if (portalManager.rebuildPortal(dungeonId)) {
            player.sendMessage(message);
        } else {
            player.sendMessage(message + " \u00A78(Portal rebuild skipped)");
        }
    }

    private List<String> staticMapKeys() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("type2.map-library");
        if (section == null) return List.of();
        return new ArrayList<>(section.getKeys(false));
    }

    private List<String> staticDungeonIds() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("type2.dungeons");
        if (section == null) return List.of();
        return new ArrayList<>(section.getKeys(false));
    }

    private void cmdTower(Player player, String[] args) {
        if (towerManager == null) {
            player.sendMessage("\u00A7cTower system is not available.");
            return;
        }
        if (args.length < 2) {
            player.sendMessage("\u00A7eUsage: /dungeon tower <vote|abandon|list|install|uninstall|pastemap|setentry|setarena|setorigin|setmap|setplayers|setwaves|setrewards|settimers|setradius|setzone|setinstanced|stagelist|stagesetmap|stagesetorigin|stagesetspawn|stagesetboss|stagesetdoor|stagesetradius|stagemobspawn|adminnext|enable|reload|reset> ...");
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        if (switch (action) {
            case "list", "install", "autoinstall", "autoconfig", "uninstall", "pastemap", "setentry", "setarena", "setorigin", "setmap", "setplayers", "setwaves",
                 "setrewards", "settimers", "setradius", "setzone", "setinstanced",
                 "stagelist", "stagesetmap", "stagesetorigin", "stagesetspawn", "stagesetboss", "stagesetdoor", "stagesetradius", "stagemobspawn", "adminnext",
                 "enable", "reload", "reset" -> true;
            default -> false;
        }) {
            if (!player.hasPermission("walhalla.admin")) {
                player.sendMessage("\u00A7cNo permission.");
                return;
            }
            switch (action) {
                case "list" -> cmdTowerList(player);
                case "install" -> cmdTowerInstall(player, args);
                case "autoinstall" -> cmdTowerAutoinstall(player, args);
                case "autoconfig" -> cmdTowerAutoconfig(player, args);
                case "uninstall", "delete", "remove" -> cmdTowerUninstall(player, args);
                case "pastemap" -> cmdTowerPasteMap(player, args);
                case "setentry" -> cmdTowerSetEntry(player, args);
                case "setarena" -> cmdTowerSetArena(player, args);
                case "setorigin" -> cmdTowerSetOrigin(player, args);
                case "setmap" -> cmdTowerSetMap(player, args);
                case "setplayers" -> cmdTowerSetPlayers(player, args);
                case "setwaves" -> cmdTowerSetWaves(player, args);
                case "setrewards" -> cmdTowerSetRewards(player, args);
                case "settimers" -> cmdTowerSetTimers(player, args);
                case "setradius" -> cmdTowerSetRadius(player, args);
                case "setzone" -> cmdTowerSetZone(player, args);
                case "setinstanced" -> cmdTowerSetInstanced(player, args);
                case "stagelist" -> cmdTowerStageList(player, args);
                case "stagesetmap" -> cmdTowerStageSetMap(player, args);
                case "stagesetorigin" -> cmdTowerStageSetOrigin(player, args);
                case "stagesetspawn" -> cmdTowerStageSetSpawn(player, args);
                case "stagesetboss" -> cmdTowerStageSetBoss(player, args);
                case "stagesetdoor" -> cmdTowerStageSetDoor(player, args);
                case "stagesetradius" -> cmdTowerStageSetRadius(player, args);
                case "stagemobspawn" -> cmdTowerStageMobSpawn(player, args);
                case "adminnext" -> cmdTowerAdminNext(player, args);
                case "enable" -> cmdTowerEnable(player, args);
                case "reload" -> cmdTowerReload(player, args);
                case "reset" -> cmdTowerReset(player, args);
                default -> player.sendMessage("\u00A7cUnknown tower action.");
            }
            return;
        }

        switch (action) {
            case "vote" -> {
                if (args.length < 3) {
                    player.sendMessage("\u00A7eUsage: /dungeon tower vote <continue|exit>");
                    return;
                }
                boolean handled = towerManager.handleVote(player, args[2]);
                if (!handled) {
                    player.sendMessage("\u00A7cYou are not in a tower run.");
                }
            }
            case "abandon" -> {
                boolean handled = towerManager.handleAbandon(player);
                if (!handled) {
                    player.sendMessage("\u00A7cYou are not in a tower run.");
                }
            }
            default -> player.sendMessage("\u00A7cUnknown tower action.");
        }
    }

    private void cmdTowerList(Player player) {
        List<Type3TowerManager.TowerAdminStatus> statuses = towerManager.getTowerAdminStatuses();
        if (statuses.isEmpty()) {
            player.sendMessage("\u00A77No Type3 towers enabled.");
            return;
        }
        player.sendMessage("\u00A76Type3 towers:");
        for (Type3TowerManager.TowerAdminStatus status : statuses) {
            String state = status.active() ? "\u00A7aACTIVE" : "\u00A77IDLE";
            String phase = status.active() ? status.phase() : "-";
            String timer = status.active() ? (status.secondsToNextPhase() + "s") : "-";
            player.sendMessage("\u00A7e- " + status.towerId()
                + "\u00A77 (\u00A7f" + status.dungeonId() + "\u00A77) "
                + state
                + "\u00A77 | run=\u00A7f" + status.runId()
                + "\u00A77 | phase=\u00A7f" + phase
                + "\u00A77 | players=\u00A7f" + status.players() + "/" + status.alivePlayers()
                + "\u00A77 | next=\u00A7f" + timer
                + "\u00A77 | world=\u00A7f" + status.world());
        }
        player.sendMessage("\u00A77Use \u00A7f/dungeon tower reset <tower_id>\u00A77 to close bugged runs.");
    }

    private void cmdTowerUninstall(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage("\u00A7eUsage: /dungeon tower uninstall <tower_id>");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        String dungeonId = plugin.getConfig().getString(towerRoot + ".dungeon-id", towerId);
        int closedRuns = towerManager.forceResetTower(towerId);
        boolean portalCleared = portalManager.clearConfiguredPortal(dungeonId);

        plugin.getConfig().set(towerRoot, null);
        if (dungeonId != null && !dungeonId.isBlank()) {
            plugin.getConfig().set("dungeons." + dungeonId, null);
        }
        plugin.saveConfig();

        dungeonManager.loadDefinitions(plugin.getConfig());
        if (staticDungeonManager != null) {
            staticDungeonManager.reload(plugin.getConfig());
        }
        if (towerManager != null) {
            towerManager.reload(plugin.getConfig());
        }
        portalManager.rebuildConfiguredPortals();

        player.sendMessage("\u00A7aTower removed: \u00A7e" + towerId
            + "\u00A7a. Closed runs: \u00A7f" + closedRuns
            + "\u00A7a. Portal cleared: \u00A7f" + portalCleared);
    }

    private void cmdTowerPasteMap(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage("\u00A7eUsage: /dungeon tower pastemap <tower_id>");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        String towerWorld = plugin.getConfig().getString(towerRoot + ".world", "");
        String instanceWorld = plugin.getConfig().getString("type3.instance-world", "walhalla_dungeons_tower_instances");
        if (!towerWorld.equalsIgnoreCase(instanceWorld)) {
            player.sendMessage("\u00A7c/dungeon tower pastemap is blocked for non-instance worlds.");
            player.sendMessage("\u00A77Tower world: \u00A7f" + towerWorld + "\u00A77 | instance world: \u00A7f" + instanceWorld);
            player.sendMessage("\u00A77This prevents accidental copies over cities/build worlds.");
            return;
        }
        Type3TowerManager.TowerMapPasteResult result = towerManager.pasteTowerMapNow(towerId);
        if (result.success()) {
            player.sendMessage("\u00A7a" + result.message());
        } else {
            player.sendMessage("\u00A7c" + result.message());
        }
    }

    private void cmdTowerInstall(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon tower install <tower_id> <dungeon_id> [map_key_or_path]");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String dungeonId = args[3];
        Location entry = player.getLocation();
        Location arena = entry.clone().add(0.0, 0.0, 8.0);
        Location origin = entry.clone().add(-24.0, -8.0, -24.0);

        String towerRoot = "type3.towers." + towerId;
        plugin.getConfig().set(towerRoot + ".enabled", true);
        plugin.getConfig().set(towerRoot + ".dungeon-id", dungeonId);
        plugin.getConfig().set(towerRoot + ".world", entry.getWorld().getName());
        writeLocation(towerRoot + ".entry", entry);
        writeLocation(towerRoot + ".arena-spawn", arena);
        writeLocation(towerRoot + ".map.origin", origin);
        plugin.getConfig().set(towerRoot + ".min-players", 1);
        plugin.getConfig().set(towerRoot + ".max-players", 5);
        plugin.getConfig().set(towerRoot + ".arena-radius", 24);
        plugin.getConfig().set(towerRoot + ".zone-mode", "safe_pve");
        plugin.getConfig().set(towerRoot + ".instanced-runs", true);
        plugin.getConfig().set(towerRoot + ".corpse-duration-seconds", 1200);
        plugin.getConfig().set(towerRoot + ".waves.base-mobs", 10);
        plugin.getConfig().set(towerRoot + ".waves.mobs-per-wave", 3);
        plugin.getConfig().set(towerRoot + ".waves.max-mobs", 100);
        plugin.getConfig().set(towerRoot + ".rewards.base-wcoin", 60);
        plugin.getConfig().set(towerRoot + ".rewards.wcoin-per-wave", 30);
        plugin.getConfig().set(towerRoot + ".timers.start-delay-seconds", 8);
        plugin.getConfig().set(towerRoot + ".timers.vote-seconds", 60);
        String mapPath;
        String rawInput;
        if (args.length >= 5) {
            rawInput = args[4];
            mapPath = resolveTowerMapPath(args[4]);
        } else {
            rawInput = "marduk5";
            mapPath = "blueprints/type3/marduk5.schem";
        }
        warnIfTowerMapMissing(player, mapPath, rawInput);
        plugin.getConfig().set(towerRoot + ".map.schematic", mapPath);
        plugin.getConfig().set(towerRoot + ".stages.1.map.schematic", mapPath);
        plugin.getConfig().set(towerRoot + ".stages.1.origin-offset.x", 0.0);
        plugin.getConfig().set(towerRoot + ".stages.1.origin-offset.y", 0.0);
        plugin.getConfig().set(towerRoot + ".stages.1.origin-offset.z", 0.0);
        plugin.getConfig().set(towerRoot + ".stages.1.spawn-offset.x", arena.getX() - origin.getX());
        plugin.getConfig().set(towerRoot + ".stages.1.spawn-offset.y", arena.getY() - origin.getY());
        plugin.getConfig().set(towerRoot + ".stages.1.spawn-offset.z", arena.getZ() - origin.getZ());
        plugin.getConfig().set(towerRoot + ".stages.1.spawn-offset.yaw", arena.getYaw());
        plugin.getConfig().set(towerRoot + ".stages.1.spawn-offset.pitch", arena.getPitch());
        plugin.getConfig().set(towerRoot + ".stages.1.boss-offset.x", (arena.getX() + 8.0) - origin.getX());
        plugin.getConfig().set(towerRoot + ".stages.1.boss-offset.y", arena.getY() - origin.getY());
        plugin.getConfig().set(towerRoot + ".stages.1.boss-offset.z", arena.getZ() - origin.getZ());
        plugin.getConfig().set(towerRoot + ".stages.1.door-offset.x", (arena.getX() - 4.0) - origin.getX());
        plugin.getConfig().set(towerRoot + ".stages.1.door-offset.y", Math.max(0.0, (arena.getY() - 1.0) - origin.getY()));
        plugin.getConfig().set(towerRoot + ".stages.1.door-offset.z", arena.getZ() - origin.getZ());
        plugin.getConfig().set(towerRoot + ".stages.1.spawn-radius", 24);
        plugin.getConfig().set(towerRoot + ".stages.1.mob-spawns", List.of());

        String dungeonRoot = "dungeons." + dungeonId;
        plugin.getConfig().set(dungeonRoot + ".display-name", "Tower " + towerId.replace('_', ' '));
        plugin.getConfig().set(dungeonRoot + ".type", "DANGEROUS");
        plugin.getConfig().set(dungeonRoot + ".world", entry.getWorld().getName());
        writeLocation(dungeonRoot + ".entry", entry);
        plugin.getConfig().set(dungeonRoot + ".encounter.boss-id", "tower_guardian");
        plugin.getConfig().set(dungeonRoot + ".encounter.mobs", List.of(
            Map.of("type", "HUSK", "count", 8),
            Map.of("type", "SPIDER", "count", 6)
        ));

        saveAndReloadTower(player, dungeonId, "\u00A7aTower installed: \u00A7e" + towerId + "\u00A7a -> dungeon \u00A7e" + dungeonId + "\u00A7a.");
    }

    private void cmdTowerAutoinstall(Player player, String[] args) {
        if (args.length < 5) {
            player.sendMessage("\u00A7eUsage: /dungeon tower autoinstall <tower_id> <dungeon_id> <map1[,map2,map3,...]>");
            player.sendMessage("\u00A77Map keys: \u00A7f" + String.join(", ", towerMapKeys()));
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String dungeonId = args[3];
        String[] mapTokens = args[4].split(",");
        Location entry = player.getLocation();
        Location arena = entry.clone().add(0.0, 0.0, 8.0);
        Location origin = entry.clone().add(-24.0, -8.0, -24.0);
        String towerRoot = "type3.towers." + towerId;

        plugin.getConfig().set(towerRoot + ".enabled", true);
        plugin.getConfig().set(towerRoot + ".dungeon-id", dungeonId);
        plugin.getConfig().set(towerRoot + ".world", entry.getWorld().getName());
        writeLocation(towerRoot + ".entry", entry);
        writeLocation(towerRoot + ".arena-spawn", arena);
        writeLocation(towerRoot + ".map.origin", origin);
        plugin.getConfig().set(towerRoot + ".min-players", 1);
        plugin.getConfig().set(towerRoot + ".max-players", 5);
        plugin.getConfig().set(towerRoot + ".arena-radius", 24);
        plugin.getConfig().set(towerRoot + ".zone-mode", "safe_pve");
        plugin.getConfig().set(towerRoot + ".instanced-runs", true);
        plugin.getConfig().set(towerRoot + ".corpse-duration-seconds", 1200);
        plugin.getConfig().set(towerRoot + ".waves.base-mobs", 10);
        plugin.getConfig().set(towerRoot + ".waves.mobs-per-wave", 3);
        plugin.getConfig().set(towerRoot + ".waves.max-mobs", 100);
        plugin.getConfig().set(towerRoot + ".rewards.base-wcoin", 30);
        plugin.getConfig().set(towerRoot + ".rewards.wcoin-per-wave", 100);
        plugin.getConfig().set(towerRoot + ".timers.start-delay-seconds", 8);
        plugin.getConfig().set(towerRoot + ".timers.vote-seconds", 10);

        String firstMap = autoLayoutStages(player, towerRoot, mapTokens);
        if (firstMap != null) {
            plugin.getConfig().set(towerRoot + ".map.schematic", firstMap);
        }

        String dungeonRoot = "dungeons." + dungeonId;
        plugin.getConfig().set(dungeonRoot + ".display-name", "Tower " + towerId.replace('_', ' '));
        plugin.getConfig().set(dungeonRoot + ".type", "DANGEROUS");
        plugin.getConfig().set(dungeonRoot + ".world", entry.getWorld().getName());
        writeLocation(dungeonRoot + ".entry", entry);
        plugin.getConfig().set(dungeonRoot + ".encounter.boss-id", "tower_guardian");
        plugin.getConfig().set(dungeonRoot + ".encounter.mobs", List.of(
            Map.of("type", "HUSK", "count", 8),
            Map.of("type", "SPIDER", "count", 6)
        ));

        saveAndReloadTower(player, dungeonId, "\u00A7aTower \u00A7e" + towerId + "\u00A7a autoinstalled with auto-layout stages.");
    }

    private void cmdTowerAutoconfig(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon tower autoconfig <tower_id> <map1[,map2,...]>");
            player.sendMessage("\u00A77Map keys: \u00A7f" + String.join(", ", towerMapKeys()));
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        String[] mapTokens = args[3].split(",");
        String firstMap = autoLayoutStages(player, towerRoot, mapTokens);
        if (firstMap != null) {
            plugin.getConfig().set(towerRoot + ".map.schematic", firstMap);
        }
        saveTowerConfigOnly(player, "\u00A7aTower \u00A7e" + towerId + "\u00A7a stages regenerated with auto-layout.");
    }

    private String autoLayoutStages(Player player, String towerRoot, String[] mapTokens) {
        plugin.getConfig().set(towerRoot + ".stages", null);
        int currentX = 0;
        int padding = 32;
        int stageNumber = 0;
        String firstResolved = null;
        for (String raw : mapTokens) {
            String token = raw == null ? "" : raw.trim();
            if (token.isEmpty()) continue;
            stageNumber++;
            String resolved = resolveTowerMapPath(token);
            if (firstResolved == null) firstResolved = resolved;
            File file = new File(resolved).isAbsolute() ? new File(resolved) : new File(plugin.getDataFolder(), resolved);
            if (!file.isFile()) {
                player.sendMessage("\u00A7c[!] Stage " + stageNumber + " schematic not found: \u00A7f" + resolved);
                continue;
            }
            int[] dims;
            try {
                dims = readSchemDimensions(file);
            } catch (java.io.IOException ex) {
                player.sendMessage("\u00A7c[!] Could not parse \u00A7f" + resolved + "\u00A7c: " + ex.getMessage());
                continue;
            }
            if (dims[0] <= 0 || dims[2] <= 0) {
                player.sendMessage("\u00A7c[!] Invalid dims for \u00A7f" + resolved + "\u00A7c: " + dims[0] + "x" + dims[1] + "x" + dims[2]);
                continue;
            }
            int w = dims[0], h = dims[1], l = dims[2];
            String stageRoot = towerRoot + ".stages." + stageNumber;
            plugin.getConfig().set(stageRoot + ".map.schematic", resolved);
            plugin.getConfig().set(stageRoot + ".origin-offset.x", (double) currentX);
            plugin.getConfig().set(stageRoot + ".origin-offset.y", 0.0);
            plugin.getConfig().set(stageRoot + ".origin-offset.z", 0.0);
            double cx = w / 2.0;
            double spawnZ = Math.max(8.0, Math.min(24.0, l / 10.0));
            double bossZ = Math.max(cx, l - 16.0);
            plugin.getConfig().set(stageRoot + ".spawn-offset.x", cx);
            plugin.getConfig().set(stageRoot + ".spawn-offset.y", 2.0);
            plugin.getConfig().set(stageRoot + ".spawn-offset.z", spawnZ);
            plugin.getConfig().set(stageRoot + ".spawn-offset.yaw", 0.0);
            plugin.getConfig().set(stageRoot + ".spawn-offset.pitch", 0.0);
            plugin.getConfig().set(stageRoot + ".boss-offset.x", cx);
            plugin.getConfig().set(stageRoot + ".boss-offset.y", 2.0);
            plugin.getConfig().set(stageRoot + ".boss-offset.z", bossZ);
            plugin.getConfig().set(stageRoot + ".door-offset.x", cx);
            plugin.getConfig().set(stageRoot + ".door-offset.y", 2.0);
            plugin.getConfig().set(stageRoot + ".door-offset.z", 0.0);
            int radius = Math.max(24, Math.min(64, Math.max(w, l) / 10));
            plugin.getConfig().set(stageRoot + ".spawn-radius", radius);
            plugin.getConfig().set(stageRoot + ".mob-spawns", List.of());
            player.sendMessage("\u00A7a- Stage " + stageNumber + " \u00A77" + w + "x" + h + "x" + l
                + " \u00A77@ originX=\u00A7f" + currentX + "\u00A77 spawn=\u00A7f(" + (int) cx + ",2," + (int) spawnZ
                + ")\u00A77 boss=\u00A7f(" + (int) cx + ",2," + (int) bossZ + ")\u00A77 radius=\u00A7f" + radius);
            currentX += w + padding;
        }
        if (stageNumber == 0) {
            player.sendMessage("\u00A7cNo valid stages produced.");
        }
        return firstResolved;
    }

    private int[] readSchemDimensions(java.io.File file) throws java.io.IOException {
        byte[] data;
        try (java.util.zip.GZIPInputStream gz = new java.util.zip.GZIPInputStream(new java.io.FileInputStream(file));
             java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream()) {
            gz.transferTo(bos);
            data = bos.toByteArray();
        }
        int w = findShortTag(data, "Width");
        int h = findShortTag(data, "Height");
        int l = findShortTag(data, "Length");
        return new int[]{w, h, l};
    }

    private int findShortTag(byte[] data, String name) {
        byte[] nameBytes = name.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int max = data.length - 3 - nameBytes.length - 2;
        for (int i = 0; i <= max; i++) {
            if (data[i] != 0x02) continue;
            int len = ((data[i + 1] & 0xFF) << 8) | (data[i + 2] & 0xFF);
            if (len != nameBytes.length) continue;
            boolean match = true;
            for (int k = 0; k < nameBytes.length; k++) {
                if (data[i + 3 + k] != nameBytes[k]) { match = false; break; }
            }
            if (!match) continue;
            int off = i + 3 + nameBytes.length;
            return (short) (((data[off] & 0xFF) << 8) | (data[off + 1] & 0xFF));
        }
        return -1;
    }

    private void cmdTowerSetEntry(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage("\u00A7eUsage: /dungeon tower setentry <tower_id>");
            return;
        }
        if (blockGlobalTowerEditWhileInRun(player, "setentry")) {
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        Location loc = player.getLocation();
        plugin.getConfig().set(towerRoot + ".world", loc.getWorld().getName());
        writeLocation(towerRoot + ".entry", loc);
        String dungeonId = plugin.getConfig().getString(towerRoot + ".dungeon-id", towerId);
        plugin.getConfig().set("dungeons." + dungeonId + ".world", loc.getWorld().getName());
        writeLocation("dungeons." + dungeonId + ".entry", loc);
        saveAndReloadTower(player, dungeonId, "\u00A7aTower entry updated for \u00A7e" + towerId + "\u00A7a.");
    }

    private void cmdTowerSetArena(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage("\u00A7eUsage: /dungeon tower setarena <tower_id>");
            return;
        }
        if (blockGlobalTowerEditWhileInRun(player, "setarena")) {
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        Location loc = player.getLocation();
        plugin.getConfig().set(towerRoot + ".world", loc.getWorld().getName());
        writeLocation(towerRoot + ".arena-spawn", loc);
        String dungeonId = plugin.getConfig().getString(towerRoot + ".dungeon-id", towerId);
        saveAndReloadTower(player, dungeonId, "\u00A7aTower arena spawn updated for \u00A7e" + towerId + "\u00A7a.");
    }

    private void cmdTowerSetOrigin(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage("\u00A7eUsage: /dungeon tower setorigin <tower_id>");
            return;
        }
        if (blockGlobalTowerEditWhileInRun(player, "setorigin")) {
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        Location loc = player.getLocation();
        plugin.getConfig().set(towerRoot + ".world", loc.getWorld().getName());
        writeLocation(towerRoot + ".map.origin", loc);
        String dungeonId = plugin.getConfig().getString(towerRoot + ".dungeon-id", towerId);
        saveAndReloadTower(player, dungeonId, "\u00A7aTower map origin updated for \u00A7e" + towerId + "\u00A7a.");
    }

    private void cmdTowerSetMap(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon tower setmap <tower_id> <map_key_or_path>");
            player.sendMessage("\u00A77Available map keys: \u00A7f" + String.join(", ", towerMapKeys()));
            return;
        }
        if (blockGlobalTowerEditWhileInRun(player, "setmap")) {
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        plugin.getConfig().set(towerRoot + ".map.schematic", resolveTowerMapPath(args[3]));
        String dungeonId = plugin.getConfig().getString(towerRoot + ".dungeon-id", towerId);
        saveAndReloadTower(player, dungeonId, "\u00A7aTower map updated for \u00A7e" + towerId + "\u00A7a.");
    }

    private void cmdTowerSetPlayers(Player player, String[] args) {
        if (args.length < 5) {
            player.sendMessage("\u00A7eUsage: /dungeon tower setplayers <tower_id> <min> <max>");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        int min;
        int max;
        try {
            min = Integer.parseInt(args[3]);
            max = Integer.parseInt(args[4]);
        } catch (Exception ignored) {
            player.sendMessage("\u00A7cInvalid numbers.");
            return;
        }
        min = Math.max(1, Math.min(5, min));
        max = Math.max(min, Math.min(5, max));
        plugin.getConfig().set(towerRoot + ".min-players", min);
        plugin.getConfig().set(towerRoot + ".max-players", max);
        String dungeonId = plugin.getConfig().getString(towerRoot + ".dungeon-id", towerId);
        saveAndReloadTower(player, dungeonId, "\u00A7aTower players updated for \u00A7e" + towerId + "\u00A7a: \u00A7f" + min + "-" + max);
    }

    private void cmdTowerSetWaves(Player player, String[] args) {
        if (args.length < 6) {
            player.sendMessage("\u00A7eUsage: /dungeon tower setwaves <tower_id> <base> <per_wave> <max>");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        int base;
        int perWave;
        int max;
        try {
            base = Integer.parseInt(args[3]);
            perWave = Integer.parseInt(args[4]);
            max = Integer.parseInt(args[5]);
        } catch (Exception ignored) {
            player.sendMessage("\u00A7cInvalid numbers.");
            return;
        }
        plugin.getConfig().set(towerRoot + ".waves.base-mobs", Math.max(4, base));
        plugin.getConfig().set(towerRoot + ".waves.mobs-per-wave", Math.max(1, perWave));
        plugin.getConfig().set(towerRoot + ".waves.max-mobs", Math.max(10, max));
        String dungeonId = plugin.getConfig().getString(towerRoot + ".dungeon-id", towerId);
        saveAndReloadTower(player, dungeonId, "\u00A7aTower wave settings updated for \u00A7e" + towerId + "\u00A7a.");
    }

    private void cmdTowerSetRewards(Player player, String[] args) {
        if (args.length < 5) {
            player.sendMessage("\u00A7eUsage: /dungeon tower setrewards <tower_id> <base_wcoin> <per_wave_wcoin>");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        int base;
        int perWave;
        try {
            base = Integer.parseInt(args[3]);
            perWave = Integer.parseInt(args[4]);
        } catch (Exception ignored) {
            player.sendMessage("\u00A7cInvalid numbers.");
            return;
        }
        plugin.getConfig().set(towerRoot + ".rewards.base-wcoin", Math.max(0, base));
        plugin.getConfig().set(towerRoot + ".rewards.wcoin-per-wave", Math.max(0, perWave));
        String dungeonId = plugin.getConfig().getString(towerRoot + ".dungeon-id", towerId);
        saveAndReloadTower(player, dungeonId, "\u00A7aTower rewards updated for \u00A7e" + towerId + "\u00A7a.");
    }

    private void cmdTowerSetTimers(Player player, String[] args) {
        if (args.length < 5) {
            player.sendMessage("\u00A7eUsage: /dungeon tower settimers <tower_id> <start_delay_seconds> <vote_seconds>");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        int startDelay;
        int voteSeconds;
        try {
            startDelay = Integer.parseInt(args[3]);
            voteSeconds = Integer.parseInt(args[4]);
        } catch (Exception ignored) {
            player.sendMessage("\u00A7cInvalid numbers.");
            return;
        }
        plugin.getConfig().set(towerRoot + ".timers.start-delay-seconds", Math.max(2, startDelay));
        plugin.getConfig().set(towerRoot + ".timers.vote-seconds", Math.max(10, voteSeconds));
        String dungeonId = plugin.getConfig().getString(towerRoot + ".dungeon-id", towerId);
        saveAndReloadTower(player, dungeonId, "\u00A7aTower timers updated for \u00A7e" + towerId + "\u00A7a.");
    }

    private void cmdTowerSetRadius(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon tower setradius <tower_id> <radius>");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        int radius;
        try {
            radius = Integer.parseInt(args[3]);
        } catch (Exception ignored) {
            player.sendMessage("\u00A7cInvalid radius.");
            return;
        }
        plugin.getConfig().set(towerRoot + ".arena-radius", Math.max(8, radius));
        String dungeonId = plugin.getConfig().getString(towerRoot + ".dungeon-id", towerId);
        saveAndReloadTower(player, dungeonId, "\u00A7aTower radius updated for \u00A7e" + towerId + "\u00A7a.");
    }

    private void cmdTowerSetZone(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon tower setzone <tower_id> <safe_pve|orange_pvp_no_loss|red_pvp|black_pvp>");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        String zone = args[3].toLowerCase(Locale.ROOT);
        if (!List.of("safe_pve", "orange_pvp_no_loss", "red_pvp", "black_pvp").contains(zone)) {
            player.sendMessage("\u00A7cInvalid zone mode.");
            return;
        }
        plugin.getConfig().set(towerRoot + ".zone-mode", zone);
        String dungeonId = plugin.getConfig().getString(towerRoot + ".dungeon-id", towerId);
        saveAndReloadTower(player, dungeonId, "\u00A7aTower zone updated for \u00A7e" + towerId + "\u00A7a.");
    }

    private void cmdTowerSetInstanced(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon tower setinstanced <tower_id> <true|false>");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        boolean value = Boolean.parseBoolean(args[3]);
        plugin.getConfig().set(towerRoot + ".instanced-runs", value);
        String dungeonId = plugin.getConfig().getString(towerRoot + ".dungeon-id", towerId);
        saveAndReloadTower(player, dungeonId, "\u00A7aTower instanced-runs updated for \u00A7e" + towerId + "\u00A7a -> \u00A7f" + value);
    }

    private void cmdTowerStageList(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage("\u00A7eUsage: /dungeon tower stagelist <tower_id>");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        ConfigurationSection stages = plugin.getConfig().getConfigurationSection(towerRoot + ".stages");
        if (stages == null || stages.getKeys(false).isEmpty()) {
            player.sendMessage("\u00A77No stages configured for " + towerId + ".");
            return;
        }
        player.sendMessage("\u00A76Stages for tower \u00A7e" + towerId + "\u00A76:");
        List<String> keys = new ArrayList<>(stages.getKeys(false));
        keys.sort(Comparator.comparingInt(this::stageSortKey));
        for (String key : keys) {
            String stageRoot = towerRoot + ".stages." + key;
            String schematic = plugin.getConfig().getString(stageRoot + ".map.schematic", "(missing)");
            int radius = Math.max(8, plugin.getConfig().getInt(stageRoot + ".spawn-radius", 24));
            int mobs = plugin.getConfig().getMapList(stageRoot + ".mob-spawns").size();
            player.sendMessage("\u00A7e- Stage " + key + "\u00A77 map=\u00A7f" + schematic + "\u00A77 radius=\u00A7f" + radius + "\u00A77 mob-spawns=\u00A7f" + mobs);
        }
    }

    private void cmdTowerStageSetMap(Player player, String[] args) {
        if (args.length < 5) {
            player.sendMessage("\u00A7eUsage: /dungeon tower stagesetmap <tower_id> <stage> <map_key_or_path>");
            player.sendMessage("\u00A77Available map keys: \u00A7f" + String.join(", ", towerMapKeys()));
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String stageKey = normalizeStageKey(args[3]);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        String stageRoot = towerRoot + ".stages." + stageKey;
        ensureStageDefaults(stageRoot);
        String resolvedPath = resolveTowerMapPath(args[4]);
        plugin.getConfig().set(stageRoot + ".map.schematic", resolvedPath);
        warnIfTowerMapMissing(player, resolvedPath, args[4]);
        saveTowerConfigOnly(player, "\u00A7aTower stage map updated for \u00A7e" + towerId + "\u00A7a stage \u00A7f" + stageKey + "\u00A7a \u00A77(\u00A7f" + resolvedPath + "\u00A77).");
    }

    private void cmdTowerStageSetOrigin(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon tower stagesetorigin <tower_id> <stage>");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String stageKey = normalizeStageKey(args[3]);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        boolean instancedTower = plugin.getConfig().getBoolean(towerRoot + ".instanced-runs", true);
        Type3TowerManager.ActiveRunEditContext runtime = towerManager == null ? null : towerManager.getActiveRunEditContext(player);
        if (instancedTower && runtime == null) {
            player.sendMessage("\u00A7cFor instanced towers, enter the tower run before using stagesetorigin.");
            return;
        }
        if (runtime != null) {
            if (!runtime.towerId().equalsIgnoreCase(towerId)) {
                player.sendMessage("\u00A7cLeave your current tower run before editing a different tower.");
                return;
            }
            if (runtime.instancedRun()) {
                String runtimeStage = normalizeStageKey(runtime.stageKey());
                if (!runtimeStage.equals(stageKey)) {
                    player.sendMessage("\u00A7cYou are currently in stage \u00A7f" + runtime.stageKey()
                        + "\u00A7c. Use that stage id or leave the instance first.");
                    return;
                }
                Location slotOrigin = runtime.slotOrigin();
                Location runtimeStageOrigin = runtime.stageOrigin();
                if (slotOrigin == null) {
                    player.sendMessage("\u00A7cInstance origin is unavailable. Leave and re-enter the tower, then retry.");
                    return;
                }
                if (runtimeStageOrigin == null) {
                    player.sendMessage("\u00A7cStage origin is unavailable in this run. Leave and re-enter the tower, then retry.");
                    return;
                }
                String stageRoot = towerRoot + ".stages." + stageKey;
                ensureStageDefaults(stageRoot);
                writeRelativeToLocation(stageRoot + ".origin-offset", runtimeStageOrigin, slotOrigin, false);
                saveTowerConfigOnly(player, "\u00A7aStage origin-offset captured from active runtime stage for \u00A7e"
                    + towerId + "\u00A7a stage \u00A7f" + stageKey + "\u00A7a.");
                return;
            }
        }
        Location mapOrigin = readLocationFromConfig(towerRoot + ".map.origin", player.getLocation());
        String stageRoot = towerRoot + ".stages." + stageKey;
        ensureStageDefaults(stageRoot);
        writeRelativeToLocation(stageRoot + ".origin-offset", player.getLocation(), mapOrigin, false);
        saveTowerConfigOnly(player, "\u00A7aStage origin-offset updated for \u00A7e" + towerId + "\u00A7a stage \u00A7f" + stageKey + "\u00A7a.");
    }

    private void cmdTowerStageSetSpawn(Player player, String[] args) {
        cmdTowerStageSetRelativePoint(player, args, "stagesetspawn", "spawn-offset", true);
    }

    private void cmdTowerStageSetBoss(Player player, String[] args) {
        cmdTowerStageSetRelativePoint(player, args, "stagesetboss", "boss-offset", false);
    }

    private void cmdTowerStageSetDoor(Player player, String[] args) {
        cmdTowerStageSetRelativePoint(player, args, "stagesetdoor", "door-offset", false);
    }

    private void cmdTowerStageSetRelativePoint(Player player, String[] args, String actionName, String pointKey, boolean withRotation) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon tower " + actionName + " <tower_id> <stage>");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String stageKey = normalizeStageKey(args[3]);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        boolean instancedTower = plugin.getConfig().getBoolean(towerRoot + ".instanced-runs", true);
        String stageRoot = towerRoot + ".stages." + stageKey;
        ensureStageDefaults(stageRoot);
        Type3TowerManager.ActiveRunEditContext runtime = towerManager == null ? null : towerManager.getActiveRunEditContext(player);
        if (instancedTower && runtime == null) {
            player.sendMessage("\u00A7cFor instanced towers, enter the tower run before using /dungeon tower " + actionName + ".");
            return;
        }
        if (runtime != null && !runtime.towerId().equalsIgnoreCase(towerId)) {
            player.sendMessage("\u00A7cLeave your current tower run before editing a different tower.");
            return;
        }
        Location stageOrigin;
        if (runtime != null && runtime.towerId().equalsIgnoreCase(towerId)) {
            String runtimeStage = normalizeStageKey(runtime.stageKey());
            if (!runtimeStage.equals(stageKey)) {
                player.sendMessage("\u00A7cYou are currently in stage \u00A7f" + runtime.stageKey()
                    + "\u00A7c. Use that stage id or leave the instance first.");
                return;
            }
            stageOrigin = runtime.stageOrigin();
        } else {
            stageOrigin = resolveStageOrigin(towerRoot, stageRoot, player.getLocation());
        }
        writeRelativeToLocation(stageRoot + "." + pointKey, player.getLocation(), stageOrigin, withRotation);
        saveTowerConfigOnly(player, "\u00A7aStage " + pointKey + " updated for \u00A7e" + towerId + "\u00A7a stage \u00A7f" + stageKey + "\u00A7a.");
    }

    private void cmdTowerStageSetRadius(Player player, String[] args) {
        if (args.length < 5) {
            player.sendMessage("\u00A7eUsage: /dungeon tower stagesetradius <tower_id> <stage> <radius>");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String stageKey = normalizeStageKey(args[3]);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        int radius;
        try {
            radius = Integer.parseInt(args[4]);
        } catch (Exception ignored) {
            player.sendMessage("\u00A7cInvalid radius.");
            return;
        }
        String stageRoot = towerRoot + ".stages." + stageKey;
        ensureStageDefaults(stageRoot);
        int appliedRadius = Math.max(8, Math.min(96, radius));
        plugin.getConfig().set(stageRoot + ".spawn-radius", appliedRadius);
        if (appliedRadius != radius) {
            player.sendMessage("\u00A77Spawn radius clamped to \u00A7f" + appliedRadius + "\u00A77 (allowed: 8-96).");
        }
        saveTowerConfigOnly(player, "\u00A7aStage radius updated for \u00A7e" + towerId + "\u00A7a stage \u00A7f" + stageKey + "\u00A7a.");
    }

    private void cmdTowerStageMobSpawn(Player player, String[] args) {
        if (args.length < 5) {
            player.sendMessage("\u00A7eUsage: /dungeon tower stagemobspawn <add|list|remove|clear> <tower_id> <stage> [index]");
            return;
        }
        String mode = args[2].toLowerCase(Locale.ROOT);
        String towerId = args[3].toLowerCase(Locale.ROOT);
        String stageKey = normalizeStageKey(args[4]);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        String stageRoot = towerRoot + ".stages." + stageKey;
        ensureStageDefaults(stageRoot);
        String path = stageRoot + ".mob-spawns";

        Type3TowerManager.ActiveRunEditContext runtime = towerManager == null ? null : towerManager.getActiveRunEditContext(player);
        boolean instancedTower = plugin.getConfig().getBoolean(towerRoot + ".instanced-runs", true);
        switch (mode) {
            case "add" -> {
                if (instancedTower && runtime == null) {
                    player.sendMessage("\u00A7cFor instanced towers, enter the tower run before using stagemobspawn add.");
                    return;
                }
                Location stageOrigin;
                if (runtime != null && runtime.towerId().equalsIgnoreCase(towerId)) {
                    String runtimeStage = normalizeStageKey(runtime.stageKey());
                    if (!runtimeStage.equals(stageKey)) {
                        player.sendMessage("\u00A7cYou are currently in stage \u00A7f" + runtime.stageKey()
                            + "\u00A7c. Use that stage id or leave the instance first.");
                        return;
                    }
                    stageOrigin = runtime.stageOrigin();
                } else {
                    stageOrigin = resolveStageOrigin(towerRoot, stageRoot, player.getLocation());
                }
                List<Map<?, ?>> existing = plugin.getConfig().getMapList(path);
                List<Map<String, Object>> spawns = new ArrayList<>();
                for (Map<?, ?> map : existing) {
                    if (map == null) continue;
                    spawns.add(new HashMap<>(map.entrySet().stream().collect(java.util.stream.Collectors.toMap(
                        e -> String.valueOf(e.getKey()),
                        Map.Entry::getValue
                    ))));
                }
                spawns.add(Map.of(
                    "x", player.getLocation().getX() - stageOrigin.getX(),
                    "y", player.getLocation().getY() - stageOrigin.getY(),
                    "z", player.getLocation().getZ() - stageOrigin.getZ(),
                    "yaw", player.getLocation().getYaw(),
                    "pitch", player.getLocation().getPitch()
                ));
                plugin.getConfig().set(path, spawns);
                saveTowerConfigOnly(player, "\u00A7aStage mob spawn added for \u00A7e" + towerId + "\u00A7a stage \u00A7f" + stageKey + "\u00A7a.");
            }
            case "list" -> {
                List<Map<?, ?>> spawns = plugin.getConfig().getMapList(path);
                if (spawns.isEmpty()) {
                    player.sendMessage("\u00A77No stage mob spawns configured for " + towerId + " stage " + stageKey + ".");
                    return;
                }
                player.sendMessage("\u00A76Stage mob spawns for \u00A7e" + towerId + "\u00A76 stage \u00A7f" + stageKey + "\u00A76:");
                for (int i = 0; i < spawns.size(); i++) {
                    Map<?, ?> spawn = spawns.get(i);
                    double x = toDouble(spawn.get("x"), 0.0);
                    double y = toDouble(spawn.get("y"), 0.0);
                    double z = toDouble(spawn.get("z"), 0.0);
                    player.sendMessage("\u00A7e[" + i + "] \u00A77x=\u00A7f" + fmt(x) + "\u00A77 y=\u00A7f" + fmt(y) + "\u00A77 z=\u00A7f" + fmt(z));
                }
            }
            case "remove" -> {
                if (args.length < 6) {
                    player.sendMessage("\u00A7eUsage: /dungeon tower stagemobspawn remove <tower_id> <stage> <index>");
                    return;
                }
                int index;
                try {
                    index = Integer.parseInt(args[5]);
                } catch (Exception ignored) {
                    player.sendMessage("\u00A7cInvalid index.");
                    return;
                }
                List<Map<?, ?>> existing = plugin.getConfig().getMapList(path);
                if (index < 0 || index >= existing.size()) {
                    player.sendMessage("\u00A7cIndex out of range.");
                    return;
                }
                List<Map<String, Object>> spawns = new ArrayList<>();
                for (int i = 0; i < existing.size(); i++) {
                    if (i == index) continue;
                    Map<?, ?> map = existing.get(i);
                    if (map == null) continue;
                    Map<String, Object> copy = new HashMap<>();
                    for (Map.Entry<?, ?> entry : map.entrySet()) {
                        copy.put(String.valueOf(entry.getKey()), entry.getValue());
                    }
                    spawns.add(copy);
                }
                plugin.getConfig().set(path, spawns);
                saveTowerConfigOnly(player, "\u00A7aStage mob spawn removed for \u00A7e" + towerId + "\u00A7a stage \u00A7f" + stageKey + "\u00A7a.");
            }
            case "clear" -> {
                plugin.getConfig().set(path, List.of());
                saveTowerConfigOnly(player, "\u00A7aStage mob spawns cleared for \u00A7e" + towerId + "\u00A7a stage \u00A7f" + stageKey + "\u00A7a.");
            }
            default -> player.sendMessage("\u00A7eUsage: /dungeon tower stagemobspawn <add|list|remove|clear> <tower_id> <stage> [index]");
        }
    }

    private String normalizeStageKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return "1";
        }
        try {
            int value = Integer.parseInt(raw);
            return String.valueOf(Math.max(1, value));
        } catch (NumberFormatException ignored) {
            return raw.toLowerCase(Locale.ROOT);
        }
    }

    private int stageSortKey(String stageKey) {
        try {
            return Integer.parseInt(stageKey);
        } catch (NumberFormatException ignored) {
            return Integer.MAX_VALUE;
        }
    }

    private void ensureStageDefaults(String stageRoot) {
        if (!plugin.getConfig().contains(stageRoot + ".origin-offset")) {
            plugin.getConfig().set(stageRoot + ".origin-offset.x", 0.0);
            plugin.getConfig().set(stageRoot + ".origin-offset.y", 0.0);
            plugin.getConfig().set(stageRoot + ".origin-offset.z", 0.0);
        }
        if (!plugin.getConfig().contains(stageRoot + ".spawn-offset")) {
            plugin.getConfig().set(stageRoot + ".spawn-offset.x", 0.5);
            plugin.getConfig().set(stageRoot + ".spawn-offset.y", 1.0);
            plugin.getConfig().set(stageRoot + ".spawn-offset.z", 0.5);
            plugin.getConfig().set(stageRoot + ".spawn-offset.yaw", 180.0);
            plugin.getConfig().set(stageRoot + ".spawn-offset.pitch", 0.0);
        }
        if (!plugin.getConfig().contains(stageRoot + ".boss-offset")) {
            plugin.getConfig().set(stageRoot + ".boss-offset.x", 8.5);
            plugin.getConfig().set(stageRoot + ".boss-offset.y", 1.0);
            plugin.getConfig().set(stageRoot + ".boss-offset.z", 0.5);
        }
        if (!plugin.getConfig().contains(stageRoot + ".door-offset")) {
            plugin.getConfig().set(stageRoot + ".door-offset.x", -4.0);
            plugin.getConfig().set(stageRoot + ".door-offset.y", 0.0);
            plugin.getConfig().set(stageRoot + ".door-offset.z", 0.0);
        }
        if (!plugin.getConfig().contains(stageRoot + ".spawn-radius")) {
            plugin.getConfig().set(stageRoot + ".spawn-radius", 24);
        }
        if (!plugin.getConfig().contains(stageRoot + ".mob-spawns")) {
            plugin.getConfig().set(stageRoot + ".mob-spawns", List.of());
        }
    }

    private Location resolveStageOrigin(String towerRoot, String stageRoot, Location fallback) {
        Location mapOrigin = readLocationFromConfig(towerRoot + ".map.origin", fallback);
        double relX = plugin.getConfig().getDouble(stageRoot + ".origin-offset.x", 0.0);
        double relY = plugin.getConfig().getDouble(stageRoot + ".origin-offset.y", 0.0);
        double relZ = plugin.getConfig().getDouble(stageRoot + ".origin-offset.z", 0.0);
        return mapOrigin.clone().add(relX, relY, relZ);
    }

    private void writeRelativeToLocation(String rootPath, Location absolute, Location origin, boolean withRotation) {
        plugin.getConfig().set(rootPath + ".x", absolute.getX() - origin.getX());
        plugin.getConfig().set(rootPath + ".y", absolute.getY() - origin.getY());
        plugin.getConfig().set(rootPath + ".z", absolute.getZ() - origin.getZ());
        if (withRotation) {
            plugin.getConfig().set(rootPath + ".yaw", absolute.getYaw());
            plugin.getConfig().set(rootPath + ".pitch", absolute.getPitch());
        }
    }

    private Location readLocationFromConfig(String rootPath, Location fallback) {
        return new Location(
            fallback.getWorld(),
            plugin.getConfig().getDouble(rootPath + ".x", fallback.getX()),
            plugin.getConfig().getDouble(rootPath + ".y", fallback.getY()),
            plugin.getConfig().getDouble(rootPath + ".z", fallback.getZ()),
            (float) plugin.getConfig().getDouble(rootPath + ".yaw", fallback.getYaw()),
            (float) plugin.getConfig().getDouble(rootPath + ".pitch", fallback.getPitch())
        );
    }

    private double toDouble(Object raw, double fallback) {
        if (raw instanceof Number number) {
            return number.doubleValue();
        }
        if (raw instanceof String text) {
            try {
                return Double.parseDouble(text);
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private void cmdTowerAdminNext(Player player, String[] args) {
        boolean handled = towerManager.handleAdminAdvanceStage(player);
        if (!handled) {
            player.sendMessage("\u00A7cYou are not inside an active tower run.");
            return;
        }
        player.sendMessage("\u00A7aAdmin stage skip applied. Loading next room...");
    }

    private void cmdTowerEnable(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage("\u00A7eUsage: /dungeon tower enable <tower_id> <true|false>");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }
        boolean enabled = Boolean.parseBoolean(args[3]);
        plugin.getConfig().set(towerRoot + ".enabled", enabled);
        String dungeonId = plugin.getConfig().getString(towerRoot + ".dungeon-id", towerId);
        saveAndReloadTower(player, dungeonId, enabled
            ? "\u00A7aTower enabled: \u00A7e" + towerId
            : "\u00A7eTower disabled: \u00A7e" + towerId);
    }

    private void cmdTowerReload(Player player, String[] args) {
        if (args.length != 2) {
            player.sendMessage("\u00A7eUsage: /dungeon tower reload");
            player.sendMessage("\u00A77Note: reload is global (it does not accept tower_id/stage arguments).");
            return;
        }
        plugin.reloadConfig();
        dungeonManager.loadDefinitions(plugin.getConfig());
        if (staticDungeonManager != null) {
            staticDungeonManager.reload(plugin.getConfig());
        }
        if (towerManager != null) {
            towerManager.reload(plugin.getConfig());
        }
        player.sendMessage("\u00A7aDungeon and tower configuration reloaded.");
    }

    private void cmdTowerReset(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage("\u00A7eUsage: /dungeon tower reset <tower_id>");
            return;
        }
        String towerId = args[2].toLowerCase(Locale.ROOT);
        String towerRoot = "type3.towers." + towerId;
        if (!plugin.getConfig().contains(towerRoot)) {
            player.sendMessage("\u00A7cUnknown tower: " + towerId);
            return;
        }

        int closedRuns = towerManager.forceResetTower(towerId);
        String dungeonId = plugin.getConfig().getString(towerRoot + ".dungeon-id", towerId);
        saveAndReloadTower(player, dungeonId,
            "\u00A7aTower reset completed for \u00A7e" + towerId + "\u00A7a. Closed runs: \u00A7f" + closedRuns);
    }

    private void writeLocation(String rootPath, Location location) {
        plugin.getConfig().set(rootPath + ".x", location.getX());
        plugin.getConfig().set(rootPath + ".y", location.getY());
        plugin.getConfig().set(rootPath + ".z", location.getZ());
        plugin.getConfig().set(rootPath + ".yaw", location.getYaw());
        plugin.getConfig().set(rootPath + ".pitch", location.getPitch());
    }

    private void saveAndReloadTower(Player player, String dungeonId, String message) {
        plugin.saveConfig();
        dungeonManager.loadDefinitions(plugin.getConfig());
        if (staticDungeonManager != null) {
            staticDungeonManager.reload(plugin.getConfig());
        }
        if (towerManager != null) {
            towerManager.reload(plugin.getConfig());
        }
        if (dungeonId != null && !dungeonId.isBlank()) {
            portalManager.rebuildPortal(dungeonId);
        }
        player.sendMessage(message);
    }

    private void saveTowerConfigOnly(Player player, String message) {
        plugin.saveConfig();
        player.sendMessage(message);
        player.sendMessage("\u00A77Saved without full reload (you stay inside the instance).");
    }

    private boolean blockGlobalTowerEditWhileInRun(Player player, String action) {
        if (towerManager == null || player == null) {
            return false;
        }
        Type3TowerManager.ActiveRunEditContext runtime = towerManager.getActiveRunEditContext(player);
        if (runtime == null) {
            return false;
        }
        player.sendMessage("\u00A7cLeave the active tower run before using /dungeon tower " + action + ".");
        player.sendMessage("\u00A77Inside instance use: stagesetorigin/stagesetspawn/stagesetboss/stagesetdoor.");
        return true;
    }

    private String resolveTowerMapPath(String mapKeyOrPath) {
        String keyPath = plugin.getConfig().getString("type3.map-library." + mapKeyOrPath + ".schematic");
        return (keyPath == null || keyPath.isBlank()) ? mapKeyOrPath : keyPath;
    }

    private boolean towerMapPathExists(String relativeOrAbsolute) {
        if (relativeOrAbsolute == null || relativeOrAbsolute.isBlank()) return false;
        File configured = new File(relativeOrAbsolute);
        if (configured.isAbsolute()) return configured.isFile();
        File resolved = new File(plugin.getDataFolder(), relativeOrAbsolute);
        if (resolved.isFile()) return true;
        return plugin.getResource(relativeOrAbsolute.replace('\\', '/')) != null;
    }

    private void warnIfTowerMapMissing(Player player, String resolvedPath, String rawInput) {
        if (towerMapPathExists(resolvedPath)) return;
        player.sendMessage("§c[!] Schematic not found on disk or in JAR: §f" + resolvedPath);
        if (!resolvedPath.equals(rawInput)) {
            player.sendMessage("§7  (input §f" + rawInput + "§7 resolved via map-library)");
        }
        List<String> keys = towerMapKeys();
        if (!keys.isEmpty()) {
            player.sendMessage("§7  Available map keys: §f" + String.join(", ", keys));
        }
        player.sendMessage("§7  Hint: paths are relative to §fplugins/WalhallaDungeons/§7 (e.g. §fblueprints/type3/dungeon1.schem§7).");
    }

    private List<String> towerMapKeys() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("type3.map-library");
        if (section == null) return List.of();
        return new ArrayList<>(section.getKeys(false));
    }

    private List<String> towerStageKeys(String towerId) {
        if (towerId == null || towerId.isBlank()) {
            return List.of("1");
        }
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("type3.towers." + towerId.toLowerCase(Locale.ROOT) + ".stages");
        if (section == null || section.getKeys(false).isEmpty()) {
            return List.of("1");
        }
        List<String> keys = new ArrayList<>(section.getKeys(false));
        keys.sort(Comparator.comparingInt(this::stageSortKey));
        return keys;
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
        player.sendMessage("\u00A7e/dungeon accept            \u00A77- accept a pending party dungeon invite");
        player.sendMessage("\u00A7e/dungeon deny              \u00A77- deny a pending party dungeon invite");
        player.sendMessage("\u00A7e/dungeon status            \u00A77- show your active dungeon state");
        player.sendMessage("\u00A7e/dungeon exit              \u00A77- leave current dungeon run");
        player.sendMessage("\u00A7e/dungeon tokens [player]   \u00A77- check dungeon tokens");
        player.sendMessage("\u00A7e/dungeon tower vote <continue|exit> \u00A77- vote after each tower boss");
        player.sendMessage("\u00A7e/dungeon tower abandon     \u00A77- leave tower and forfeit accumulated WCOIN");
        if (player.hasPermission("walhalla.admin")) {
            player.sendMessage("\u00A77Admin bypass: \u00A7e/dungeon start \u00A77does not require a key.");
            player.sendMessage("\u00A7e/dungeon worldcheck        \u00A77- [OP] verify/load instance world");
            player.sendMessage("\u00A7e/dungeon complete          \u00A77- [OP] force-complete session");
            player.sendMessage("\u00A7e/dungeon key give <type> <id> [player] \u00A77- [OP] give key");
            player.sendMessage("\u00A7e/dungeon portal rebuild [id|all] \u00A77- [OP] rebuild cave portals");
            player.sendMessage("\u00A7e/dungeon portal clear [id|all]   \u00A77- [OP] remove cave portal structures");
            player.sendMessage("\u00A7e/dungeon static list             \u00A77- [OP] list Type2 static dungeons");
            player.sendMessage("\u00A7e/dungeon static install <id> [zone] [map] \u00A77- [OP] bootstrap Type2 config");
            player.sendMessage("\u00A7e/dungeon static uninstall <id>   \u00A77- [OP] remove static dungeon and portal");
            player.sendMessage("\u00A7e/dungeon static setportal <id> \u00A77- [OP] set static portal at your location");
            player.sendMessage("\u00A7e/dungeon static setentry|setexit|setbossspawn <id> \u00A77- [OP] set static locations");
            player.sendMessage("\u00A7e/dungeon static setboss <id> <boss_id> [boss_type] \u00A77- [OP] set static boss");
            player.sendMessage("\u00A7e/dungeon static setreward <id> <wcoin> <tokens> \u00A77- [OP] set static rewards");
            player.sendMessage("\u00A7e/dungeon static setmap <id> <map_key> \u00A77- [OP] assign static map from library");
            player.sendMessage("\u00A7e/dungeon static setspawnradius|setzone|setdifficulty <id> ... \u00A77- [OP] static rules");
            player.sendMessage("\u00A7e/dungeon static mobspawn <add|list|remove|clear> <id> [index]");
            player.sendMessage("\u00A7e/dungeon static chest <save|list|remove|clear> <id> [index]");
            player.sendMessage("\u00A7e/dungeon tower install <tower_id> <dungeon_id> [map] \u00A77- [OP] create Type3 tower");
            player.sendMessage("\u00A7e/dungeon tower list              \u00A77- [OP] list active/idle tower runs");
            player.sendMessage("\u00A7e/dungeon tower uninstall <tower_id> \u00A77- [OP] remove tower config and portal");
            player.sendMessage("\u00A7e/dungeon tower pastemap <tower_id> \u00A77- [OP] paste/update Type3 schematic now");
            player.sendMessage("\u00A7e/dungeon tower setentry|setarena|setorigin <tower_id> \u00A77- [OP] save your location");
            player.sendMessage("\u00A7e/dungeon tower setmap <tower_id> <map_key_or_path> \u00A77- [OP] set Type3 map");
            player.sendMessage("\u00A7e/dungeon tower setplayers|setwaves|setrewards|settimers|setradius|setzone|setinstanced ...");
            player.sendMessage("\u00A7e/dungeon tower stagelist <tower_id> \u00A77- [OP] list stage maps and settings");
            player.sendMessage("\u00A7e/dungeon tower stagesetmap <tower_id> <stage> <map_key_or_path>");
            player.sendMessage("\u00A7e/dungeon tower stagesetorigin|stagesetspawn|stagesetboss|stagesetdoor <tower_id> <stage>");
            player.sendMessage("\u00A7e/dungeon tower stagesetradius <tower_id> <stage> <radius>");
            player.sendMessage("\u00A7e/dungeon tower stagemobspawn <add|list|remove|clear> <tower_id> <stage> [index]");
            player.sendMessage("\u00A7e/dungeon tower adminnext \u00A77- [OP] skip current room and load next stage");
            player.sendMessage("\u00A77Stage edit commands save without reload so you can keep configuring inside the run.");
            player.sendMessage("\u00A7e/dungeon tower enable <tower_id> <true|false> \u00A77- [OP] enable/disable tower");
            player.sendMessage("\u00A7e/dungeon tower reset <tower_id> \u00A77- [OP] force-close run and rebuild tower map");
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

        if (tryStartSpecializedDungeon(target, dungeonId, sender)) {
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
            return List.of("list", "info", "start", "accept", "deny", "status", "instancestatus", "exit", "worldcheck", "tokens", "complete", "key", "portal", "static", "tower", "merchant");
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
            return List.of("rebuild", "clear");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("static")) {
            return List.of("list", "install", "uninstall", "setboss", "setreward", "setportal", "setmap", "setentry", "setexit",
                "setbossspawn", "setspawnradius", "setzone", "setdifficulty", "mobspawn", "chest");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("tower")) {
            if (sender.hasPermission("walhalla.admin")) {
                return List.of("vote", "abandon", "list", "install", "uninstall", "pastemap", "setentry", "setarena", "setorigin", "setmap", "setplayers",
                    "setwaves", "setrewards", "settimers", "setradius", "setzone", "setinstanced",
                    "stagelist", "stagesetmap", "stagesetorigin", "stagesetspawn", "stagesetboss", "stagesetdoor", "stagesetradius", "stagemobspawn", "adminnext",
                    "enable", "reload", "reset");
            }
            return List.of("vote", "abandon");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("tower") && args[1].equalsIgnoreCase("vote")) {
            return List.of("continue", "exit");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("tower")
            && List.of("setentry", "setarena", "setorigin", "setmap", "setplayers", "setwaves",
            "setrewards", "settimers", "setradius", "setzone", "setinstanced", "enable", "reset", "uninstall", "pastemap",
            "stagelist", "stagesetmap", "stagesetorigin", "stagesetspawn", "stagesetboss", "stagesetdoor", "stagesetradius", "stagemobspawn")
            .contains(args[1].toLowerCase(Locale.ROOT))) {
            ConfigurationSection section = plugin.getConfig().getConfigurationSection("type3.towers");
            if (section == null) return List.of();
            return new ArrayList<>(section.getKeys(false));
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("tower") && args[1].equalsIgnoreCase("setmap")) {
            return towerMapKeys();
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("tower") && args[1].equalsIgnoreCase("setzone")) {
            return List.of("safe_pve", "orange_pvp_no_loss", "red_pvp", "black_pvp");
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("tower") && args[1].equalsIgnoreCase("setinstanced")) {
            return List.of("true", "false");
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("tower") && args[1].equalsIgnoreCase("enable")) {
            return List.of("true", "false");
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("tower")
            && List.of("stagesetmap", "stagesetorigin", "stagesetspawn", "stagesetboss", "stagesetdoor", "stagesetradius").contains(args[1].toLowerCase(Locale.ROOT))) {
            return towerStageKeys(args[2]);
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("tower") && args[1].equalsIgnoreCase("stagemobspawn")) {
            return List.of("add", "list", "remove", "clear");
        }
        if (args.length == 5 && args[0].equalsIgnoreCase("tower") && args[1].equalsIgnoreCase("stagesetmap")) {
            return towerMapKeys();
        }
        if (args.length == 5 && args[0].equalsIgnoreCase("tower") && args[1].equalsIgnoreCase("stagemobspawn")) {
            ConfigurationSection section = plugin.getConfig().getConfigurationSection("type3.towers");
            if (section == null) return List.of();
            return new ArrayList<>(section.getKeys(false));
        }
        if (args.length == 6 && args[0].equalsIgnoreCase("tower") && args[1].equalsIgnoreCase("stagemobspawn")) {
            return towerStageKeys(args[3]);
        }
        if (args.length == 7 && args[0].equalsIgnoreCase("tower") && args[1].equalsIgnoreCase("stagemobspawn")
            && args[2].equalsIgnoreCase("remove")) {
            String towerId = args[3].toLowerCase(Locale.ROOT);
            String stageKey = normalizeStageKey(args[4]);
            String path = "type3.towers." + towerId + ".stages." + stageKey + ".mob-spawns";
            List<Map<?, ?>> spawns = plugin.getConfig().getMapList(path);
            List<String> indexes = new ArrayList<>();
            for (int i = 0; i < spawns.size(); i++) indexes.add(String.valueOf(i));
            return indexes;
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
        if (args.length == 3 && args[0].equalsIgnoreCase("static")
            && List.of("setboss", "setreward", "setportal", "setmap", "setentry", "setexit",
            "setbossspawn", "setspawnradius", "setzone", "setdifficulty", "uninstall").contains(args[1].toLowerCase(Locale.ROOT))) {
            return staticDungeonIds();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("static") && args[1].equalsIgnoreCase("install")) {
            return new ArrayList<>(dungeonManager.getAllDefinitions().stream().map(DungeonDefinition::getId).toList());
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("static") && args[1].equalsIgnoreCase("mobspawn")) {
            return List.of("add", "list", "remove", "clear");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("static") && args[1].equalsIgnoreCase("chest")) {
            return List.of("save", "list", "remove", "clear");
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("static") && args[1].equalsIgnoreCase("mobspawn")) {
            return staticDungeonIds();
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("static") && args[1].equalsIgnoreCase("chest")) {
            return staticDungeonIds();
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("static") && args[1].equalsIgnoreCase("setboss")) {
            return List.of("guardian_foso", "senor_tinieblas", "alma_maldita", "campeon_corrupto");
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("static") && args[1].equalsIgnoreCase("setmap")) {
            return staticMapKeys();
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("static") && args[1].equalsIgnoreCase("setzone")) {
            return List.of("safe_pve", "orange_pvp_no_loss", "red_pvp", "black_pvp");
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("static") && args[1].equalsIgnoreCase("setdifficulty")) {
            return List.of("easy", "normal", "hard", "elite");
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("static") && args[1].equalsIgnoreCase("install")) {
            return List.of("safe_pve", "orange_pvp_no_loss", "red_pvp", "black_pvp");
        }
        if (args.length == 5 && args[0].equalsIgnoreCase("static") && args[1].equalsIgnoreCase("install")) {
            return staticMapKeys();
        }
        if (args.length == 5 && args[0].equalsIgnoreCase("static") && args[1].equalsIgnoreCase("mobspawn")
            && args[2].equalsIgnoreCase("remove")) {
            List<Map<?, ?>> spawns = plugin.getConfig().getMapList("type2.dungeons." + args[3] + ".mob-spawns");
            List<String> indexes = new ArrayList<>();
            for (int i = 1; i <= spawns.size(); i++) indexes.add(String.valueOf(i));
            return indexes;
        }
        if (args.length == 5 && args[0].equalsIgnoreCase("static") && args[1].equalsIgnoreCase("chest")
            && args[2].equalsIgnoreCase("remove")) {
            List<Map<?, ?>> chests = plugin.getConfig().getMapList("type2.dungeons." + args[3] + ".chests");
            List<String> indexes = new ArrayList<>();
            for (int i = 1; i <= chests.size(); i++) indexes.add(String.valueOf(i));
            return indexes;
        }
        return Collections.emptyList();
    }
}
