package walhalla.mmo.core.commands;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.integration.IntegrationMetrics;
import walhalla.mmo.core.integration.TemplateCommands;
import walhalla.mmo.core.managers.BranchManager;
import walhalla.mmo.core.managers.PlayerDataManager;
import walhalla.mmo.core.managers.XPManager;
import walhalla.mmo.core.persistence.DatabaseManager;

import java.io.File;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class WalhallaCommand implements CommandExecutor, TabCompleter {

    private static final String GUIDE_NAME = "WalhallaGuide";
    private static final DateTimeFormatter ECONOMY_TIME_FORMAT =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private final JavaPlugin plugin;
    private final PlayerDataManager dataManager;
    private final BranchManager branchManager;
    private final IntegrationMetrics integrationMetrics;

    public WalhallaCommand(JavaPlugin plugin,
                           PlayerDataManager dataManager,
                           BranchManager branchManager,
                           IntegrationMetrics integrationMetrics) {
        this.plugin = plugin;
        this.dataManager = dataManager;
        this.branchManager = branchManager;
        this.integrationMetrics = integrationMetrics;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("walhalla.admin")) {
            sender.sendMessage("§cNo permission.");
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        return switch (args[0].toLowerCase()) {
            case "info"      -> cmdInfo(sender, args);
            case "addbranch" -> cmdAddBranch(sender, args);
            case "setcoins"  -> cmdSetCoins(sender, args);
            case "economyhistory" -> cmdEconomyHistory(sender, args);
            case "affinity"  -> cmdAffinity(sender, args);
            case "onboarding" -> cmdOnboarding(sender, args);
            case "qa" -> cmdQa(sender);
            case "citizenssetup" -> cmdCitizensSetup(sender, args);
            case "integrations" -> cmdIntegrations(sender);
            default -> { sendHelp(sender); yield true; }
        };
    }

    private boolean cmdInfo(CommandSender sender, String[] args) {
        if (args.length < 2) { sender.sendMessage("§cUsage: /walhalla info <player>"); return true; }
        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) { sender.sendMessage("§cPlayer not found or not online."); return true; }

        PlayerProfile profile = dataManager.get(target);
        if (profile == null) { sender.sendMessage("§cProfile not loaded yet."); return true; }

        sender.sendMessage("§6=== " + target.getName() + " ===");
        sender.sendMessage("§eWCOIN: §f" + profile.getWcoin() + "  §eWCRAFT: §f" + profile.getWcraft());
        sender.sendMessage("§ePrestige: §f" + profile.getPrestigeLevel());

        if (profile.hasBranchesSelected()) {
            XPManager xp = WalhallaAPI.get().getXP();
            for (Branch b : profile.getBranches()) {
                int level   = xp.getBranchLevel(profile, b);
                int toNext  = xp.getXPToNextBranchLevel(profile, b);
                String prog = level >= XPManager.MAX_BRANCH_LEVEL
                    ? "§6MAX"
                    : "§fNv." + level + " §8(+" + toNext + " XP)";
                sender.sendMessage("  §a" + b.getDisplayName() + " §8[" + b.getType() + "] " + prog);
            }
        } else {
            sender.sendMessage("  §7No branches selected yet.");
        }

        if (!profile.getAllWeaponAffinity().isEmpty()) {
            sender.sendMessage("§eWeapon Affinity:");
            profile.getAllWeaponAffinity().forEach((k, v) ->
                sender.sendMessage("  §7" + k + ": §f" + v));
        }
        return true;
    }

    private boolean cmdAddBranch(CommandSender sender, String[] args) {
        if (args.length < 3) { sender.sendMessage("§cUsage: /walhalla addbranch <player> <branch>"); return true; }
        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) { sender.sendMessage("§cPlayer not found or not online."); return true; }

        Branch branch;
        try {
            branch = Branch.valueOf(args[2].toUpperCase());
        } catch (IllegalArgumentException e) {
            sender.sendMessage("§cUnknown branch. Valid: " + Arrays.toString(Branch.values()));
            return true;
        }

        branchManager.adminAddBranch(target, branch);
        sender.sendMessage("§aAdded branch " + branch.getDisplayName() + " to " + target.getName());
        return true;
    }

    private boolean cmdSetCoins(CommandSender sender, String[] args) {
        if (args.length < 4) { sender.sendMessage("§cUsage: /walhalla setcoins <player> <wcoin|wcraft> <amount>"); return true; }
        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) { sender.sendMessage("§cPlayer not found or not online."); return true; }

        PlayerProfile profile = dataManager.get(target);
        if (profile == null) { sender.sendMessage("§cProfile not loaded."); return true; }

        long amount;
        try { amount = Long.parseLong(args[3]); } catch (NumberFormatException e) {
            sender.sendMessage("§cAmount must be a number."); return true;
        }

        switch (args[2].toLowerCase()) {
            case "wcoin" -> { profile.setWcoin(amount); sender.sendMessage("§aSet WCOIN to " + amount); }
            case "wcraft" -> { profile.setWcraft(amount); sender.sendMessage("§aSet WCRAFT to " + amount); }
            default -> sender.sendMessage("§cType must be 'wcoin' or 'wcraft'.");
        }
        return true;
    }

    private boolean cmdEconomyHistory(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("§cUsage: /walhalla economyhistory <player> [limit]");
            return true;
        }

        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) {
            sender.sendMessage("§cPlayer not found or not online.");
            return true;
        }

        int limit = 10;
        if (args.length >= 3) {
            try {
                limit = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                sender.sendMessage("§cLimit must be numeric.");
                return true;
            }
        }
        int boundedLimit = Math.max(1, Math.min(limit, 50));

        sender.sendMessage("§7Loading WCOIN ledger for §e" + target.getName() + "§7...");
        WalhallaAPI.get().getEconomy().getRecentWcoinLedgerAsync(target.getUniqueId(), boundedLimit, entries -> {
            sender.sendMessage("§6=== WCOIN Ledger: " + target.getName() + " (last " + boundedLimit + ") ===");
            if (entries.isEmpty()) {
                sender.sendMessage("§7No WCOIN ledger entries found.");
                return;
            }

            for (DatabaseManager.WcoinLedgerEntry entry : entries) {
                String amount = (entry.amount() >= 0 ? "§a+" : "§c") + entry.amount();
                String when = ECONOMY_TIME_FORMAT.format(Instant.ofEpochMilli(entry.timestamp()));
                sender.sendMessage("§8#" + entry.id() + " §7[" + when + "] " + amount + " §8(" + entry.reason() + ")");
            }
        });
        return true;
    }

    private boolean cmdAffinity(CommandSender sender, String[] args) {
        // /walhalla affinity <player> <weaponKey> <points>
        if (args.length < 4) { sender.sendMessage("§cUsage: /walhalla affinity <player> <SWORD|AXE|HAMMER|BOW|STAFF> <points>"); return true; }
        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) { sender.sendMessage("§cPlayer not found or not online."); return true; }

        PlayerProfile profile = dataManager.get(target);
        if (profile == null) { sender.sendMessage("§cProfile not loaded."); return true; }

        String weaponKey = args[2].toUpperCase();
        if (!List.of("SWORD","AXE","HAMMER","BOW","STAFF").contains(weaponKey)) {
            sender.sendMessage("§cValid weapon keys: SWORD, AXE, HAMMER, BOW, STAFF");
            return true;
        }

        int points;
        try { points = Integer.parseInt(args[3]); } catch (NumberFormatException e) {
            sender.sendMessage("§cPoints must be a number."); return true;
        }

        profile.addWeaponAffinity(weaponKey, points);
        profile.markDirty();
        sender.sendMessage("§aAdded §e" + points + " §aaffinity to §f" + target.getName() + "§a's §e" + weaponKey + "§a.");
        target.sendMessage("§e+" + points + " §7affinity points for §e" + weaponKey + "§7.");
        return true;
    }

    private boolean cmdOnboarding(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage("§cUsage: /walhalla onboarding <begin|reward|branch|locate|track|reset> <player> [amount]");
            return true;
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        Player target = Bukkit.getPlayerExact(args[2]);
        if (target == null) {
            sender.sendMessage("§cPlayer must be online for onboarding actions.");
            return true;
        }

        PlayerProfile profile = dataManager.get(target);
        if (profile == null) {
            sender.sendMessage("§cProfile not loaded for that player.");
            return true;
        }

        switch (action) {
            case "begin" -> {
                profile.setOnboardingComplete(false);
                target.sendTitle("§6§lHabla con WalhallaGuide", "§7Empieza tu prueba para desbloquear ramas", 10, 60, 10);
                target.sendMessage("§6[Walhalla] §fHabla con §eWalhallaGuide §fpara iniciar tu primera misión.");
                sender.sendMessage("§aOnboarding started for " + target.getName());
                return true;
            }
            case "reward" -> {
                if (args.length < 4) {
                    sender.sendMessage("§cUsage: /walhalla onboarding reward <player> <wcoinAmount>");
                    return true;
                }
                long amount;
                try {
                    amount = Long.parseLong(args[3]);
                } catch (NumberFormatException e) {
                    sender.sendMessage("§cAmount must be numeric.");
                    return true;
                }
                if (amount <= 0) {
                    sender.sendMessage("§cAmount must be greater than 0.");
                    return true;
                }

                WalhallaAPI.get().getEconomy().addCoins(target, amount);
                profile.markDirty();
                target.sendMessage("§a+§e" + amount + " WCOIN §7(recompensa de onboarding)");
                sender.sendMessage("§aGranted onboarding reward to " + target.getName() + ": " + amount + " WCOIN");
                return true;
            }
            case "branch" -> {
                if (profile.hasBranchesSelected()) {
                    sender.sendMessage("§e" + target.getName() + " already selected branches.");
                    return true;
                }

                profile.setOnboardingComplete(true);
                target.sendTitle("§6§lÚltimo paso", "§7Elige tus 4 ramas para comenzar", 10, 60, 10);
                target.sendMessage("§6[Walhalla] §fAhora elige tus §e4 ramas §f(esto es permanente).");
                target.performCommand("branch");
                // Keep nudging open until the player picks branches or disconnects.
                new BukkitRunnable() {
                    int attempts = 0;
                    @Override
                    public void run() {
                        if (!target.isOnline()) {
                            cancel();
                            return;
                        }
                        PlayerProfile p = dataManager.get(target);
                        if (p == null || p.hasBranchesSelected()) {
                            cancel();
                            return;
                        }
                        String title = target.getOpenInventory().getTitle();
                        if (title != null && title.toLowerCase(Locale.ROOT).contains("rama")) {
                            attempts++;
                            if (attempts >= 30) cancel();
                            return;
                        }
                        target.performCommand("branch");
                        attempts++;
                        if (attempts >= 30) cancel();
                    }
                }.runTaskTimer(plugin, 20L, 20L);

                sender.sendMessage("§aTriggered branch handoff for " + target.getName());
                return true;
            }
            case "locate" -> {
                Location guide = resolveGuideLocation(target);
                if (guide == null || guide.getWorld() == null) {
                    sender.sendMessage("§cCould not resolve WalhallaGuide location.");
                    target.sendMessage("§cNo pude encontrar al WalhallaGuide ahora mismo.");
                    return true;
                }

                Location tp = ensureSafeStandLocation(guide.clone().add(0.5, 0.0, 0.5));
                if (tp == null) {
                    tp = fallbackGuideLocation(target);
                }
                target.teleport(tp);
                target.setCompassTarget(guide);
                target.sendTitle("§6§lWalhallaGuide", "§7Te llevé al guía y fijé la brújula", 10, 60, 10);
                target.sendMessage("§6[Walhalla] §fGuía ubicado en §e"
                    + guide.getWorld().getName() + " §7("
                    + (int) Math.floor(guide.getX()) + ", "
                    + (int) Math.floor(guide.getY()) + ", "
                    + (int) Math.floor(guide.getZ()) + "§7).");
                sender.sendMessage("§aLocated WalhallaGuide for " + target.getName());
                return true;
            }
            case "track" -> {
                Location guide = resolveGuideLocation(target);
                if (guide == null || guide.getWorld() == null) {
                    sender.sendMessage("§cCould not resolve WalhallaGuide location.");
                    return true;
                }
                target.setCompassTarget(guide);
                target.sendActionBar(Component.text("§6WalhallaGuide §7→ §e"
                    + (int) Math.floor(guide.getX()) + ", "
                    + (int) Math.floor(guide.getY()) + ", "
                    + (int) Math.floor(guide.getZ()) + " §8(usa /guide para ir)"));
                if (!(sender instanceof org.bukkit.command.ConsoleCommandSender)) {
                    sender.sendMessage("§aTracking WalhallaGuide for " + target.getName());
                }
                return true;
            }
            case "reset" -> {
                profile.setOnboardingComplete(false);
                sender.sendMessage("§aOnboarding state reset for " + target.getName());
                return true;
            }
            default -> {
                sender.sendMessage("§cUsage: /walhalla onboarding <begin|reward|branch|locate|track|reset> <player> [amount]");
                return true;
            }
        }
    }

    private boolean cmdQa(CommandSender sender) {
        List<QaCheck> checks = new ArrayList<>();
        checks.add(checkPluginEnabled("PlaceholderAPI"));
        checks.add(checkPluginEnabled("BetonQuest"));
        checks.add(checkPluginEnabled("Citizens"));
        checks.add(checkPluginEnabled("EliteMobs"));
        checks.add(checkPluginEnabled("WalhallaMenu"));
        checks.add(checkPluginEnabled("WalhallaEvents"));
        checks.add(checkGuideNpcConfigured());
        checks.add(checkBetonPackageReady());
        checks.add(checkBridgeCommandsConfigured());
        checks.add(checkEliteSpawnsConfigured());

        sender.sendMessage("§6=== Walhalla QA ===");
        int ok = 0;
        for (QaCheck check : checks) {
            if (check.ok()) ok++;
            sender.sendMessage((check.ok() ? "§a✔ " : "§c✖ ") + "§f" + check.name() + " §8- " + check.detail());
        }
        int fail = checks.size() - ok;
        sender.sendMessage("§7Result: §a" + ok + " pass§7 / §c" + fail + " fail");
        if (fail > 0) {
            sender.sendMessage("§eRun §f/walhalla qa §eafter fixes until all checks pass.");
        }
        return true;
    }

    private QaCheck checkPluginEnabled(String pluginName) {
        var pluginRef = plugin.getServer().getPluginManager().getPlugin(pluginName);
        if (pluginRef == null) {
            return new QaCheck("Plugin " + pluginName, false, "not loaded");
        }
        if (!pluginRef.isEnabled()) {
            return new QaCheck("Plugin " + pluginName, false, "loaded but disabled");
        }
        return new QaCheck("Plugin " + pluginName, true, "enabled v" + pluginRef.getDescription().getVersion());
    }

    private QaCheck checkGuideNpcConfigured() {
        File saves = new File(plugin.getDataFolder().getParentFile(), "Citizens/saves.yml");
        if (!saves.isFile()) {
            return new QaCheck("Guide NPC", false, "Citizens saves.yml missing");
        }

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(saves);
        List<Map<?, ?>> npcs = yaml.getMapList("npc");
        for (Map<?, ?> npc : npcs) {
            Object nameObj = npc.get("name");
            if (!(nameObj instanceof String name) || !GUIDE_NAME.equalsIgnoreCase(name)) {
                continue;
            }

            Object traitsObj = npc.get("traits");
            if (!(traitsObj instanceof Map<?, ?> traits)) {
                return new QaCheck("Guide NPC", false, "found WalhallaGuide but traits are missing");
            }
            Object locationObj = traits.get("location");
            if (!(locationObj instanceof Map<?, ?> loc)) {
                return new QaCheck("Guide NPC", false, "found WalhallaGuide but location is missing");
            }
            String world = toStringSafe(loc.get("world"));
            if (world == null || world.isBlank()) world = "world";
            return new QaCheck("Guide NPC", true, "configured at " + world
                + " (" + (int) toDouble(loc.get("x"), 0) + ", "
                + (int) toDouble(loc.get("y"), 0) + ", "
                + (int) toDouble(loc.get("z"), 0) + ")");
        }
        return new QaCheck("Guide NPC", false, "WalhallaGuide not found in Citizens saves");
    }

    private QaCheck checkBetonPackageReady() {
        File root = new File(plugin.getDataFolder().getParentFile(), "BetonQuest/QuestPackages/walhalla_core");
        if (!root.isDirectory()) {
            return new QaCheck("BetonQuest package walhalla_core", false, "package folder missing");
        }

        File events = new File(root, "events.yml");
        File conditions = new File(root, "conditions.yml");
        File objectives = new File(root, "objectives.yml");
        File conv = new File(root, "conversations/walhalla_guide.yml");
        if (!events.isFile() || !conditions.isFile() || !objectives.isFile() || !conv.isFile()) {
            return new QaCheck("BetonQuest package walhalla_core", false,
                "required files missing (events/conditions/objectives/conversation)");
        }

        int eventCount = countKeys(events, "events");
        int condCount = countKeys(conditions, "conditions");
        int objCount = countKeys(objectives, "objectives");
        int convCount = countKeys(conv, "conversations");
        boolean ok = eventCount >= 5 && condCount >= 1 && objCount >= 1 && convCount >= 1;
        return new QaCheck("BetonQuest package walhalla_core", ok,
            eventCount + " events, " + condCount + " conditions, " + objCount + " objectives, " + convCount + " conversations");
    }

    private QaCheck checkBridgeCommandsConfigured() {
        List<String> mobKillCommands = plugin.getConfig().getStringList("integrations.betonquest.mob-kill-commands");
        List<String> questCommands = plugin.getConfig().getStringList("integrations.betonquest.quest-progress-commands");
        boolean ok = !mobKillCommands.isEmpty() && !questCommands.isEmpty();
        return new QaCheck("Core→BetonQuest bridge", ok,
            "mob-kill=" + mobKillCommands.size() + ", quest-progress=" + questCommands.size());
    }

    private QaCheck checkEliteSpawnsConfigured() {
        File customSpawns = new File(plugin.getDataFolder().getParentFile(), "EliteMobs/customspawns");
        if (!customSpawns.isDirectory()) {
            return new QaCheck("EliteMobs custom spawns", false, "customspawns directory missing");
        }
        File[] yml = customSpawns.listFiles((dir, name) -> name.endsWith(".yml") || name.endsWith(".yaml"));
        int count = yml == null ? 0 : yml.length;
        return new QaCheck("EliteMobs custom spawns", count > 0, count + " custom spawn files");
    }

    private int countKeys(File ymlFile, String root) {
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(ymlFile);
        ConfigurationSection section = yml.getConfigurationSection(root);
        return section == null ? 0 : section.getKeys(false).size();
    }

    private Location resolveGuideLocation(Player player) {
        Location citizens = findGuideLocationFromCitizensFile(GUIDE_NAME);
        if (citizens != null) {
            Location safe = ensureSafeStandLocation(citizens);
            if (safe != null && !isLikelyPlaceholderGuideLocation(safe)) {
                return safe;
            }
        }

        return fallbackGuideLocation(player);
    }

    private Location fallbackGuideLocation(Player player) {
        World configured = plugin.getServer().getWorld("world");
        if (configured != null) {
            Location safe = ensureSafeStandLocation(configured.getSpawnLocation());
            if (safe != null) return safe;
        }
        if (player != null && player.getWorld() != null) {
            Location safe = ensureSafeStandLocation(player.getWorld().getSpawnLocation());
            if (safe != null) return safe;
        }
        if (!plugin.getServer().getWorlds().isEmpty()) {
            Location safe = ensureSafeStandLocation(plugin.getServer().getWorlds().get(0).getSpawnLocation());
            if (safe != null) return safe;
        }
        return null;
    }

    private Location findGuideLocationFromCitizensFile(String guideName) {
        File saves = new File(plugin.getDataFolder().getParentFile(), "Citizens/saves.yml");
        if (!saves.isFile()) return null;

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(saves);
        List<Map<?, ?>> npcs = yaml.getMapList("npc");
        for (Map<?, ?> npc : npcs) {
            Object nameObj = npc.get("name");
            if (!(nameObj instanceof String name) || !guideName.equalsIgnoreCase(name)) {
                continue;
            }
            Object traitsObj = npc.get("traits");
            if (!(traitsObj instanceof Map<?, ?> traits)) continue;
            Object locationObj = traits.get("location");
            if (!(locationObj instanceof Map<?, ?> loc)) continue;

            String worldName = toStringSafe(loc.get("world"));
            boolean hasExplicitWorld = worldName != null && !worldName.isBlank();
            if (!hasExplicitWorld) worldName = "world";
            World world = plugin.getServer().getWorld(worldName);
            if (world == null) {
                world = plugin.getServer().getWorlds().isEmpty() ? null : plugin.getServer().getWorlds().get(0);
            }
            if (world == null) return null;

            double x = toDouble(loc.get("x"), world.getSpawnLocation().getX());
            double y = toDouble(loc.get("y"), world.getSpawnLocation().getY());
            double z = toDouble(loc.get("z"), world.getSpawnLocation().getZ());
            if (!hasExplicitWorld && isLikelyPlaceholderGuideLocation(x, y, z)) {
                continue;
            }
            float yaw = (float) toDouble(loc.get("yaw"), 0.0D);
            float pitch = (float) toDouble(loc.get("pitch"), 0.0D);
            return new Location(world, x, y, z, yaw, pitch);
        }
        return null;
    }

    private static String toStringSafe(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static double toDouble(Object value, double fallback) {
        if (value == null) return fallback;
        if (value instanceof Number n) return n.doubleValue();
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static boolean isLikelyPlaceholderGuideLocation(Location location) {
        if (location == null) return true;
        return isLikelyPlaceholderGuideLocation(location.getX(), location.getY(), location.getZ());
    }

    private static boolean isLikelyPlaceholderGuideLocation(double x, double y, double z) {
        return Math.abs(x) <= 1.0D && Math.abs(z) <= 1.0D && y <= 2.0D;
    }

    private Location ensureSafeStandLocation(Location raw) {
        if (raw == null || raw.getWorld() == null) {
            return null;
        }
        World world = raw.getWorld();
        Location candidate = raw.clone();
        int minY = world.getMinHeight() + 1;
        if (candidate.getY() < minY) {
            candidate.setY(minY);
        }

        if (isLikelyPlaceholderGuideLocation(candidate)) {
            return null;
        }

        Block feet = world.getBlockAt(candidate);
        Block head = world.getBlockAt(candidate.clone().add(0, 1, 0));
        if (!isPassableForTeleport(feet) || !isPassableForTeleport(head)) {
            int top = world.getHighestBlockYAt(candidate.getBlockX(), candidate.getBlockZ());
            candidate.setY(Math.max(minY + 1, top + 1));
            feet = world.getBlockAt(candidate);
            head = world.getBlockAt(candidate.clone().add(0, 1, 0));
        }

        if (!isPassableForTeleport(feet) || !isPassableForTeleport(head)) {
            return null;
        }
        return candidate;
    }

    private boolean isPassableForTeleport(Block block) {
        if (block == null || block.isLiquid()) {
            return false;
        }
        return block.getType().isAir() || block.isPassable();
    }

    private boolean cmdCitizensSetup(CommandSender sender, String[] args) {
        if (!plugin.getServer().getPluginManager().isPluginEnabled("Citizens")) {
            sender.sendMessage("§cCitizens plugin is not enabled.");
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cRun this as a player so location placeholders can be filled.");
            return true;
        }

        List<String> commands = plugin.getConfig().getStringList("integrations.citizens.bootstrap-commands");
        if (commands.isEmpty()) {
            sender.sendMessage("§eNo bootstrap commands configured. Check integrations.citizens.bootstrap-commands.");
            return true;
        }

        Location loc = player.getLocation();
        Map<String, String> ctx = new LinkedHashMap<>();
        ctx.put("player", player.getName());
        ctx.put("player_uuid", player.getUniqueId().toString());
        ctx.put("world", loc.getWorld() == null ? "world" : loc.getWorld().getName());
        ctx.put("x", String.format(Locale.US, "%.2f", loc.getX()));
        ctx.put("y", String.format(Locale.US, "%.2f", loc.getY()));
        ctx.put("z", String.format(Locale.US, "%.2f", loc.getZ()));
        ctx.put("yaw", String.format(Locale.US, "%.2f", loc.getYaw()));
        ctx.put("pitch", String.format(Locale.US, "%.2f", loc.getPitch()));

        int dispatched = TemplateCommands.dispatchAll(commands, ctx);
        sender.sendMessage("§aExecuted §e" + dispatched + " §aCitizens bootstrap command(s).");
        sender.sendMessage("§7Tip: edit integrations.citizens.bootstrap-commands for your exact NPC flow.");
        return true;
    }

    private boolean cmdIntegrations(CommandSender sender) {
        sender.sendMessage("§6=== Walhalla Integration Status ===");
        printPluginStatus(sender, "PlaceholderAPI");
        printPluginStatus(sender, "BetonQuest");
        printPluginStatus(sender, "Citizens");
        printPluginStatus(sender, "WorldGuard");
        printPluginStatus(sender, "EliteMobs");
        printPluginStatus(sender, "WalhallaEvents");
        printPluginStatus(sender, "WalhallaQuests");
        printPluginStatus(sender, "WalhallaVisuals");
        if (integrationMetrics != null) {
            sender.sendMessage("§6--- Event Flow Counters (since last restart) ---");
            sender.sendMessage("§eMob kills fired: §f" + integrationMetrics.mobKills());
            sender.sendMessage("§eQuest progress events: §f" + integrationMetrics.questProgressEvents());
            sender.sendMessage("§eQuest objective pulses: §f" + integrationMetrics.questObjectivePulses());
            sender.sendMessage("§eDaily progress pulses: §f" + integrationMetrics.dailyProgressPulses());
            var last = integrationMetrics.lastEventAt();
            sender.sendMessage("§eLast integration event: §f" + (last == null ? "none yet" : last.toString()));
        }
        sender.sendMessage("§7Use §e/papi ecloud list walhalla §7to inspect placeholders.");
        return true;
    }

    private void printPluginStatus(CommandSender sender, String pluginName) {
        var pluginRef = plugin.getServer().getPluginManager().getPlugin(pluginName);
        if (pluginRef == null) {
            sender.sendMessage("§c✖ §f" + pluginName + " §8(not loaded)");
            return;
        }
        String state = pluginRef.isEnabled() ? "§aenabled" : "§cenabled=false";
        String version = pluginRef.getDescription().getVersion();
        sender.sendMessage("§a✔ §f" + pluginName + " §8v" + version + " §7(" + state + "§7)");
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("§6/walhalla info <player>");
        sender.sendMessage("§6/walhalla addbranch <player> <branch>");
        sender.sendMessage("§6/walhalla setcoins <player> <wcoin|wcraft> <amount>");
        sender.sendMessage("§6/walhalla economyhistory <player> [limit]");
        sender.sendMessage("§6/walhalla affinity <player> <SWORD|AXE|HAMMER|BOW|STAFF> <points>");
        sender.sendMessage("§6/walhalla onboarding <begin|reward|branch|locate|track|reset> <player> [amount]");
        sender.sendMessage("§6/walhalla qa");
        sender.sendMessage("§6/walhalla citizenssetup");
        sender.sendMessage("§6/walhalla integrations");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1) return List.of("info", "addbranch", "setcoins", "economyhistory", "affinity", "onboarding", "qa", "citizenssetup", "integrations");
        if (args.length == 2 && args[0].equalsIgnoreCase("onboarding")) {
            return List.of("begin", "reward", "branch", "locate", "track", "reset");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("addbranch")) {
            return Arrays.stream(Branch.values()).map(Branch::name).toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("affinity")) {
            return List.of("SWORD","AXE","HAMMER","BOW","STAFF");
        }
        return List.of();
    }

    private record QaCheck(String name, boolean ok, String detail) {}
}
