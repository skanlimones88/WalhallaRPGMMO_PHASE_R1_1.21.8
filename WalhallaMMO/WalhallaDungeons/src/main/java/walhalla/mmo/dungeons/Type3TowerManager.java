package walhalla.mmo.dungeons;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader;
import com.sk89q.worldedit.function.operation.Operation;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.util.SideEffectSet;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import walhalla.mmo.dungeons.model.DungeonDefinition;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

public final class Type3TowerManager {

    private static final String ROOT = "type3.towers";
    private static final String EXIT_MENU_TITLE = "§0Tower Exit";
    private static final int EXIT_MENU_CONFIRM_SLOT = 2;
    private static final int EXIT_MENU_CANCEL_SLOT = 6;

    public record TowerAdminStatus(
        String towerId,
        String dungeonId,
        String world,
        boolean active,
        String runId,
        String phase,
        int players,
        int alivePlayers,
        long secondsToNextPhase,
        double entryX,
        double entryY,
        double entryZ
    ) {}

    public record TowerMapPasteResult(boolean success, String message) {}

    private final JavaPlugin plugin;
    private final DungeonManager dungeonManager;
    private final TokenManager tokenManager;

    private final Map<String, TowerConfig> towersByDungeon = new ConcurrentHashMap<>();
    private final Map<UUID, TowerRun> runs = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> playerRun = new ConcurrentHashMap<>();
    private final Map<UUID, Location> playerReturn = new ConcurrentHashMap<>();
    private final Map<UUID, CorpseData> corpseByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, CorpseData> corpseByEntity = new ConcurrentHashMap<>();
    private final Map<UUID, TowerExitPrompt> exitPromptByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Set<BlockKey>> runExitTriggers = new ConcurrentHashMap<>();
    private final Map<UUID, Map<BlockKey, Material>> runExitOriginalBlocks = new ConcurrentHashMap<>();

    private int tickTaskId = -1;

    public Type3TowerManager(JavaPlugin plugin, DungeonManager dungeonManager, TokenManager tokenManager) {
        this.plugin = plugin;
        this.dungeonManager = dungeonManager;
        this.tokenManager = tokenManager;
    }

    public void reload(FileConfiguration config) {
        shutdown();
        towersByDungeon.clear();

        ConfigurationSection root = config.getConfigurationSection(ROOT);
        if (root == null) {
            return;
        }
        boolean pasteOnReload = config.getBoolean("type3.paste-on-reload", false);

        for (String key : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(key);
            if (section == null || !section.getBoolean("enabled", true)) {
                continue;
            }

            String dungeonId = section.getString("dungeon-id", key);
            var definition = dungeonManager.getDefinition(dungeonId);
            if (definition == null) {
                plugin.getLogger().warning("[WalhallaDungeons] Type3 tower skipped (unknown dungeon-id): " + dungeonId);
                continue;
            }

            World world = Bukkit.getWorld(section.getString("world", definition.getWorldName()));
            if (world == null) {
                plugin.getLogger().warning("[WalhallaDungeons] Type3 tower skipped (world not loaded): " + dungeonId);
                continue;
            }

            Location defaultEntry = definition.createEntryLocation(world);
            Location entry = readLocation(section.getConfigurationSection("entry"), world, defaultEntry);
            Location arena = readLocation(section.getConfigurationSection("arena-spawn"), world, entry.clone().add(0.0, 0.0, 6.0));
            if (pasteOnReload) {
                pasteSchematicIfConfigured(section.getConfigurationSection("map"), world, dungeonId, arena);
            }

            int minPlayers = clamp(section.getInt("min-players", 1), 1, 5);
            int maxPlayers = clamp(section.getInt("max-players", 5), minPlayers, 5);
            int baseMobs = Math.max(4, section.getInt("waves.base-mobs", 10));
            int mobsPerWave = Math.max(1, section.getInt("waves.mobs-per-wave", 3));
            int maxMobs = Math.max(baseMobs, section.getInt("waves.max-mobs", 100));
            int rewardBase = Math.max(0, section.getInt("rewards.base-wcoin", 60));
            int rewardPerWave = Math.max(0, section.getInt("rewards.wcoin-per-wave", 30));
            int startDelaySeconds = Math.max(2, section.getInt("timers.start-delay-seconds", 8));
            int voteSeconds = Math.max(10, section.getInt("timers.vote-seconds", 60));
            int arenaRadius = Math.max(8, section.getInt("arena-radius", 24));
            String zoneMode = section.getString("zone-mode", "safe_pve").toLowerCase(Locale.ROOT);
            boolean lootOnCorpse = zoneMode.contains("red") || zoneMode.contains("black");
            long corpseDurationMs = Math.max(60, section.getInt("corpse-duration-seconds", 1200)) * 1000L;

            TowerConfig tower = new TowerConfig(
                key,
                dungeonId,
                entry,
                arena,
                minPlayers,
                maxPlayers,
                baseMobs,
                mobsPerWave,
                maxMobs,
                rewardBase,
                rewardPerWave,
                startDelaySeconds * 1000L,
                voteSeconds * 1000L,
                arenaRadius,
                zoneMode,
                lootOnCorpse,
                corpseDurationMs
            );
            towersByDungeon.put(dungeonId, tower);
        }

        if (!towersByDungeon.isEmpty()) {
            tickTaskId = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, this::tick, 20L, 20L);
            plugin.getLogger().info("[WalhallaDungeons] Type3 tower dungeons enabled: " + towersByDungeon.size());
        }
    }

    public void shutdown() {
        if (tickTaskId != -1) {
            Bukkit.getScheduler().cancelTask(tickTaskId);
            tickTaskId = -1;
        }
        for (TowerRun run : new ArrayList<>(runs.values())) {
            closeRun(run, true, "Tower closed.");
        }
        runs.clear();
        playerRun.clear();
        playerReturn.clear();
        exitPromptByPlayer.clear();
        runExitTriggers.clear();
        runExitOriginalBlocks.clear();
        for (TowerConfig tower : towersByDungeon.values()) {
            tower.activeRunId = null;
        }
    }

    public boolean isTowerDungeon(String dungeonId) {
        return towersByDungeon.containsKey(dungeonId);
    }

    public List<TowerAdminStatus> getTowerAdminStatuses() {
        long now = System.currentTimeMillis();
        List<TowerAdminStatus> statuses = new ArrayList<>();
        for (TowerConfig tower : towersByDungeon.values()) {
            TowerRun run = tower.activeRunId == null ? null : runs.get(tower.activeRunId);
            boolean active = run != null;
            String runId = active ? run.runId.toString() : "-";
            String phase = active ? run.phase.name() : "IDLE";
            int players = active ? run.players.size() : 0;
            int alive = active ? run.alivePlayers.size() : 0;
            long seconds = active && run.nextPhaseAt > 0L
                ? Math.max(0L, (run.nextPhaseAt - now + 999L) / 1000L)
                : 0L;
            String worldName = tower.entry.getWorld() == null ? "?" : tower.entry.getWorld().getName();
            statuses.add(new TowerAdminStatus(
                tower.id,
                tower.dungeonId,
                worldName,
                active,
                runId,
                phase,
                players,
                alive,
                seconds,
                tower.entry.getX(),
                tower.entry.getY(),
                tower.entry.getZ()
            ));
        }
        statuses.sort(Comparator.comparing(TowerAdminStatus::towerId));
        return statuses;
    }

    public TowerMapPasteResult pasteTowerMapNow(String towerId) {
        if (towerId == null || towerId.isBlank()) {
            return new TowerMapPasteResult(false, "Tower id is required.");
        }
        ConfigurationSection root = plugin.getConfig().getConfigurationSection(ROOT + "." + towerId);
        if (root == null) {
            return new TowerMapPasteResult(false, "Unknown tower id: " + towerId);
        }
        String dungeonId = root.getString("dungeon-id", towerId);
        DungeonDefinition definition = dungeonManager.getDefinition(dungeonId);
        if (definition == null) {
            return new TowerMapPasteResult(false, "Unknown dungeon-id linked to tower: " + dungeonId);
        }
        World world = Bukkit.getWorld(root.getString("world", definition.getWorldName()));
        if (world == null) {
            return new TowerMapPasteResult(false, "World is not loaded for tower: " + towerId);
        }
        Location entry = readLocation(root.getConfigurationSection("entry"), world, definition.createEntryLocation(world));
        Location arena = readLocation(root.getConfigurationSection("arena-spawn"), world, entry.clone().add(0.0, 0.0, 6.0));
        boolean ok = pasteSchematicIfConfigured(root.getConfigurationSection("map"), world, dungeonId, arena);
        if (!ok) {
            return new TowerMapPasteResult(false, "Map paste failed. Check map.schematic path and origin.");
        }
        return new TowerMapPasteResult(true, "Type3 map pasted for tower " + towerId + ".");
    }

    public int forceResetTower(String towerId) {
        if (towerId == null || towerId.isBlank()) {
            return 0;
        }
        String normalized = towerId.toLowerCase(Locale.ROOT);
        int closed = 0;
        for (TowerRun run : new ArrayList<>(runs.values())) {
            if (!run.tower.id.equalsIgnoreCase(normalized) && !run.tower.dungeonId.equalsIgnoreCase(normalized)) {
                continue;
            }
            closeRun(run, true, "§eTower reset by admin.");
            closed++;
        }
        for (TowerConfig tower : towersByDungeon.values()) {
            if (tower.id.equalsIgnoreCase(normalized) || tower.dungeonId.equalsIgnoreCase(normalized)) {
                tower.activeRunId = null;
            }
        }
        return closed;
    }

    public boolean handlePortalEnter(Player player, String dungeonId) {
        TowerConfig tower = towersByDungeon.get(dungeonId);
        if (tower == null || player == null) {
            return false;
        }
        if (playerRun.containsKey(player.getUniqueId())) {
            player.sendMessage("§cYou are already inside the tower.");
            return true;
        }
        if (tower.activeRunId != null && runs.containsKey(tower.activeRunId)) {
            player.sendMessage("§cThe tower is already active. Wait for the current run to end.");
            return true;
        }

        List<Player> party = dungeonManager.resolvePartyMembers(player).stream()
            .filter(p -> p != null && p.isOnline())
            .filter(p -> !playerRun.containsKey(p.getUniqueId()))
            .limit(tower.maxPlayers)
            .toList();
        if (party.size() < tower.minPlayers) {
            player.sendMessage("§cTower requires " + tower.minPlayers + "-" + tower.maxPlayers + " players.");
            return true;
        }

        TowerRun run = new TowerRun(tower);
        runs.put(run.runId, run);
        tower.activeRunId = run.runId;
        buildRunExitPortal(run);

        for (Player member : party) {
            UUID playerId = member.getUniqueId();
            run.players.add(playerId);
            run.alivePlayers.add(playerId);
            run.wcoinBank.put(playerId, 0);
            playerRun.put(playerId, run.runId);
            playerReturn.put(playerId, member.getLocation().clone());
            member.teleport(tower.arenaSpawn.clone());
            member.sendMessage("§dTower started. Survive waves and defeat each boss.");
        }

        run.phase = Phase.PREPARING;
        run.nextPhaseAt = System.currentTimeMillis() + tower.startDelayMs;
        broadcast(run, "§7First wave starts in " + (tower.startDelayMs / 1000L) + " seconds.");
        broadcast(run, "§7Touch the portal to open the exit menu. Confirm to abandon or vote exit.");
        return true;
    }

    public boolean handleRunPortalInteract(Player player, Block clickedBlock) {
        if (player == null || clickedBlock == null) {
            return false;
        }
        TowerRun run = runFor(player.getUniqueId());
        if (run == null) {
            return false;
        }
        Set<BlockKey> triggers = runExitTriggers.get(run.runId);
        if (triggers == null || !triggers.contains(BlockKey.of(clickedBlock))) {
            return false;
        }
        openExitPrompt(player, run);
        return true;
    }

    public boolean handleExitMenuClick(InventoryClickEvent event) {
        if (event == null || !(event.getWhoClicked() instanceof Player player)) {
            return false;
        }
        TowerExitPrompt prompt = exitPromptByPlayer.get(player.getUniqueId());
        if (prompt == null) {
            return false;
        }
        if (!EXIT_MENU_TITLE.equals(event.getView().getTitle())) {
            return false;
        }

        event.setCancelled(true);
        int slot = event.getRawSlot();
        if (slot == EXIT_MENU_CANCEL_SLOT) {
            exitPromptByPlayer.remove(player.getUniqueId());
            player.closeInventory();
            player.sendMessage("\u00A77Exit cancelled. You remain in the tower.");
            return true;
        }
        if (slot != EXIT_MENU_CONFIRM_SLOT) {
            return true;
        }

        exitPromptByPlayer.remove(player.getUniqueId());
        TowerRun run = runs.get(prompt.runId);
        if (run == null) {
            player.closeInventory();
            player.sendMessage("\u00A7cThis tower run is no longer active.");
            return true;
        }

        if (prompt.mode == ExitMode.VOTE_EXIT) {
            if (run.phase != Phase.VOTING) {
                player.closeInventory();
                player.sendMessage("\u00A7cVoting phase has ended.");
                return true;
            }
            run.votedExit.add(player.getUniqueId());
            player.closeInventory();
            player.sendMessage("\u00A7eVote registered: EXIT");
            return true;
        }

        run.wcoinBank.put(player.getUniqueId(), 0);
        player.closeInventory();
        removePlayerFromRun(run, player.getUniqueId(), false, "\u00A7cYou abandoned the tower and lost your accumulated WCOIN.");
        return true;
    }

    public void handleExitMenuClose(InventoryCloseEvent event) {
        if (event == null || !(event.getPlayer() instanceof Player player)) {
            return;
        }
        if (!EXIT_MENU_TITLE.equals(event.getView().getTitle())) {
            return;
        }
        exitPromptByPlayer.remove(player.getUniqueId());
    }

    public boolean handleVote(Player player, String vote) {
        TowerRun run = runFor(player.getUniqueId());
        if (run == null) {
            return false;
        }
        if (run.phase != Phase.VOTING) {
            player.sendMessage("§cThere is no active vote right now.");
            return true;
        }
        if ("exit".equalsIgnoreCase(vote)) {
            run.votedExit.add(player.getUniqueId());
            player.sendMessage("§eVote registered: EXIT");
        } else {
            run.votedExit.remove(player.getUniqueId());
            player.sendMessage("§aVote registered: CONTINUE");
        }
        return true;
    }

    public boolean handleAbandon(Player player) {
        TowerRun run = runFor(player.getUniqueId());
        if (run == null) {
            return false;
        }
        run.wcoinBank.put(player.getUniqueId(), 0);
        removePlayerFromRun(run, player.getUniqueId(), false, "§cYou abandoned the tower and lost your accumulated WCOIN.");
        return true;
    }

    public boolean handlePotentialLethalDamage(Player player, double finalDamage) {
        if (player == null) {
            return false;
        }
        TowerRun run = runFor(player.getUniqueId());
        if (run == null) {
            return false;
        }
        if (!run.alivePlayers.contains(player.getUniqueId())) {
            return true;
        }
        if (player.getHealth() - finalDamage > 0.0) {
            return false;
        }

        run.alivePlayers.remove(player.getUniqueId());
        player.setHealth(Math.max(1.0, player.getAttribute(Attribute.MAX_HEALTH) != null
            ? player.getAttribute(Attribute.MAX_HEALTH).getValue() * 0.25
            : 5.0));
        player.setGameMode(org.bukkit.GameMode.SPECTATOR);
        player.setInvulnerable(true);

        Location corpseLoc = player.getLocation().clone();
        ArmorStand stand = corpseLoc.getWorld().spawn(corpseLoc, ArmorStand.class, armor -> {
            armor.setVisible(false);
            armor.setGravity(false);
            armor.setSmall(true);
            armor.setMarker(false);
            armor.setInvulnerable(true);
            armor.setCustomName("§cCorpse: §f" + player.getName());
            armor.setCustomNameVisible(true);
        });

        CorpseData corpse = new CorpseData(run.runId, player.getUniqueId(), stand.getUniqueId(), corpseLoc, run.tower.corpseDurationMs);
        if (run.tower.lootOnCorpse) {
            corpse.loot = copyInventory(player);
            player.getInventory().clear();
            player.getInventory().setArmorContents(null);
            player.getInventory().setItemInOffHand(null);
        }
        corpseByPlayer.put(player.getUniqueId(), corpse);
        corpseByEntity.put(corpse.corpseEntityId, corpse);
        player.teleport(corpseLoc);

        broadcast(run, "§c" + player.getName() + " is down. Revive at the corpse.");
        if (run.alivePlayers.isEmpty()) {
            closeRun(run, true, "§cTower failed. Everyone is down.");
        }
        return true;
    }

    public boolean handleCorpseInteract(Player interactor, Entity clickedEntity) {
        if (interactor == null || clickedEntity == null) {
            return false;
        }
        CorpseData corpse = corpseByEntity.get(clickedEntity.getUniqueId());
        if (corpse == null) {
            return false;
        }
        TowerRun run = runs.get(corpse.runId);
        if (run == null) {
            cleanupCorpse(corpse, false);
            return true;
        }

        if (run.tower.lootOnCorpse && !corpse.looted) {
            if (interactor.getUniqueId().equals(corpse.ownerPlayerId) && !run.alivePlayers.contains(interactor.getUniqueId())) {
                interactor.sendMessage("§7Wait for revive or use /dungeon tower abandon.");
                return true;
            }
            corpse.looted = true;
            deliverLoot(interactor, corpse.loot);
            run.wcoinBank.put(corpse.ownerPlayerId, 0);
            removePlayerFromRun(run, corpse.ownerPlayerId, false, "§cYour corpse was looted. Tower rewards lost.");
            cleanupCorpse(corpse, false);
            interactor.sendMessage("§eYou looted a fallen player's corpse.");
            return true;
        }

        if (!run.players.contains(interactor.getUniqueId()) || !run.alivePlayers.contains(interactor.getUniqueId())) {
            interactor.sendMessage("§cOnly a living teammate can revive this player.");
            return true;
        }
        Player target = Bukkit.getPlayer(corpse.ownerPlayerId);
        if (target == null || !target.isOnline()) {
            cleanupCorpse(corpse, false);
            return true;
        }
        target.setInvulnerable(false);
        target.setGameMode(org.bukkit.GameMode.SURVIVAL);
        target.teleport(corpse.location.clone());
        target.setHealth(Math.max(2.0, target.getAttribute(Attribute.MAX_HEALTH) != null
            ? target.getAttribute(Attribute.MAX_HEALTH).getValue() * 0.35
            : 7.0));
        run.alivePlayers.add(target.getUniqueId());
        cleanupCorpse(corpse, false);
        broadcast(run, "§a" + interactor.getName() + " revived " + target.getName() + ".");
        return true;
    }

    public void handleEntityDeath(LivingEntity entity) {
        if (entity == null) {
            return;
        }
        UUID dead = entity.getUniqueId();
        for (TowerRun run : runs.values()) {
            if (run.waveMobs.remove(dead)) {
                if (run.phase == Phase.WAVE && run.waveMobs.isEmpty()) {
                    spawnBoss(run);
                }
                return;
            }
            if (dead.equals(run.bossEntityId)) {
                run.bossEntityId = null;
                onWaveBossDefeated(run);
                return;
            }
        }
    }

    public void clearPlayerState(UUID playerId) {
        if (playerId == null) {
            return;
        }
        exitPromptByPlayer.remove(playerId);
        CorpseData corpse = corpseByPlayer.remove(playerId);
        if (corpse != null) {
            cleanupCorpse(corpse, false);
        }
        UUID runId = playerRun.remove(playerId);
        playerReturn.remove(playerId);
        if (runId == null) {
            return;
        }
        TowerRun run = runs.get(runId);
        if (run != null) {
            run.players.remove(playerId);
            run.alivePlayers.remove(playerId);
            run.wcoinBank.remove(playerId);
            run.votedExit.remove(playerId);
            if (run.players.isEmpty()) {
                closeRun(run, false, null);
            }
        }
    }

    private void tick() {
        long now = System.currentTimeMillis();
        tickCorpses(now);
        for (TowerRun run : new ArrayList<>(runs.values())) {
            if (run.players.isEmpty()) {
                closeRun(run, false, null);
                continue;
            }
            run.waveMobs.removeIf(this::isEntityInvalid);
            if (run.bossEntityId != null && isEntityInvalid(run.bossEntityId)) {
                run.bossEntityId = null;
                if (run.phase == Phase.BOSS) {
                    onWaveBossDefeated(run);
                }
            }

            if (run.phase == Phase.PREPARING && now >= run.nextPhaseAt) {
                startWave(run);
            } else if (run.phase == Phase.VOTING) {
                long remainingMs = Math.max(0L, run.nextPhaseAt - now);
                if (remainingMs == 0L) {
                    resolveVote(run);
                } else {
                    int seconds = (int) Math.ceil(remainingMs / 1000.0D);
                    sendVotingActionbar(run, seconds);
                }
            }
        }
    }

    private void tickCorpses(long now) {
        for (CorpseData corpse : new ArrayList<>(corpseByPlayer.values())) {
            if (now >= corpse.expiresAtMs) {
                cleanupCorpse(corpse, true);
            }
        }
    }

    private void startWave(TowerRun run) {
        run.wave++;
        run.phase = Phase.WAVE;
        int targetMobs = clamp(run.tower.baseMobs + (run.wave - 1) * run.tower.mobsPerWave, run.tower.baseMobs, run.tower.maxMobs);
        int spawned = 0;

        for (int i = 0; i < targetMobs; i++) {
            LivingEntity mob = spawnMob(run.tower, randomWaveType(run.wave));
            if (mob == null) {
                continue;
            }
            scaleMob(mob, 1.0 + (run.wave * 0.12), 1.0 + (run.wave * 0.08));
            mob.setCustomName("§7[Wave " + run.wave + "] §f" + displayName(mob.getType()));
            mob.setCustomNameVisible(true);
            mob.addScoreboardTag("walhalla_tower_wave");
            run.waveMobs.add(mob.getUniqueId());
            spawned++;
        }

        broadcast(run, "§6Wave " + run.wave + " started! §7Enemies: §f" + spawned);
        if (spawned == 0) {
            spawnBoss(run);
        }
    }

    private void spawnBoss(TowerRun run) {
        LivingEntity boss = spawnMob(run.tower, randomBossType(run.wave));
        if (boss == null) {
            onWaveBossDefeated(run);
            return;
        }
        run.phase = Phase.BOSS;
        run.bossEntityId = boss.getUniqueId();
        scaleMob(boss, 2.6 + run.wave * 0.35, 1.5 + run.wave * 0.20);
        boss.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, Integer.MAX_VALUE, 0, false, false));
        boss.setCustomName("§5[Tower Boss] §dWave " + run.wave);
        boss.setCustomNameVisible(true);
        boss.addScoreboardTag("walhalla_tower_boss");
        broadcast(run, "§cWave boss spawned! Defeat it to vote Continue/Exit.");
    }

    private void onWaveBossDefeated(TowerRun run) {
        if (!runs.containsKey(run.runId)) {
            return;
        }
        int reward = run.tower.rewardBaseWcoin + Math.max(0, run.wave - 1) * run.tower.rewardPerWave;
        for (UUID playerId : run.players) {
            run.wcoinBank.merge(playerId, reward, Integer::sum);
        }

        run.phase = Phase.VOTING;
        run.votedExit.clear();
        run.nextPhaseAt = System.currentTimeMillis() + run.tower.voteDurationMs;
        broadcast(run, "§eWave " + run.wave + " cleared. Vote with §f/dungeon tower vote <continue|exit>§e.");
        broadcast(run, "§7No vote = continue.");
    }

    private void resolveVote(TowerRun run) {
        List<UUID> exiting = new ArrayList<>();
        List<UUID> staying = new ArrayList<>();
        for (UUID playerId : run.players) {
            if (run.votedExit.contains(playerId)) {
                exiting.add(playerId);
            } else {
                staying.add(playerId);
            }
        }

        for (UUID playerId : exiting) {
            removePlayerFromRun(run, playerId, true, "§aYou exited the tower after wave " + run.wave + ".");
        }
        if (staying.isEmpty()) {
            closeRun(run, false, null);
            return;
        }

        run.players.retainAll(staying);
        run.wcoinBank.keySet().retainAll(staying);
        run.votedExit.clear();
        run.phase = Phase.PREPARING;
        run.nextPhaseAt = System.currentTimeMillis() + run.tower.startDelayMs;
        run.alivePlayers.clear();
        for (UUID playerId : staying) {
            Player online = Bukkit.getPlayer(playerId);
            if (online != null && online.isOnline()) {
                CorpseData corpse = corpseByPlayer.get(playerId);
                if (corpse != null) {
                    cleanupCorpse(corpse, false);
                }
                online.setInvulnerable(false);
                if (online.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
                    online.setGameMode(org.bukkit.GameMode.SURVIVAL);
                }
                online.teleport(run.tower.arenaSpawn.clone());
                double max = online.getAttribute(Attribute.MAX_HEALTH) != null
                    ? online.getAttribute(Attribute.MAX_HEALTH).getValue()
                    : 20.0;
                online.setHealth(Math.max(2.0, Math.min(max, max * 0.65)));
                run.alivePlayers.add(playerId);
            }
        }
        broadcast(run, "§7Next wave starts in " + (run.tower.startDelayMs / 1000L) + " seconds.");
    }

    private void removePlayerFromRun(TowerRun run, UUID playerId, boolean payout, String message) {
        Player online = Bukkit.getPlayer(playerId);
        if (payout) {
            rewardPlayer(run, playerId);
        }

        Location back = playerReturn.remove(playerId);
        playerRun.remove(playerId);
        exitPromptByPlayer.remove(playerId);
        run.players.remove(playerId);
        run.alivePlayers.remove(playerId);
        run.wcoinBank.remove(playerId);
        run.votedExit.remove(playerId);
        CorpseData corpse = corpseByPlayer.get(playerId);
        if (corpse != null) {
            cleanupCorpse(corpse, false);
        }

        if (online != null && online.isOnline()) {
            if (back != null && back.getWorld() != null) {
                online.teleport(back);
            }
            if (online.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
                online.setGameMode(org.bukkit.GameMode.SURVIVAL);
            }
            online.setInvulnerable(false);
            if (message != null && !message.isBlank()) {
                online.sendMessage(message);
            }
        }
    }

    private void closeRun(TowerRun run, boolean forceTeleport, String message) {
        if (!runs.containsKey(run.runId)) {
            return;
        }
        for (UUID playerId : new ArrayList<>(run.players)) {
            removePlayerFromRun(run, playerId, !forceTeleport, message);
        }
        despawnTracked(run.waveMobs);
        despawnEntity(run.bossEntityId);
        unregisterRunExitPortal(run.runId);
        runs.remove(run.runId);
        if (run.tower.activeRunId != null && run.tower.activeRunId.equals(run.runId)) {
            run.tower.activeRunId = null;
        }
    }

    private void rewardPlayer(TowerRun run, UUID playerId) {
        int amount = run.wcoinBank.getOrDefault(playerId, 0);
        if (amount <= 0) {
            return;
        }
        Player player = Bukkit.getPlayer(playerId);
        if (player == null || !player.isOnline()) {
            return;
        }
        tokenManager.rewardDirect(player, amount, 0, "tower_wave:" + run.tower.dungeonId);
    }

    private void sendVotingActionbar(TowerRun run, int seconds) {
        for (UUID playerId : run.players) {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null && player.isOnline()) {
                player.sendActionBar("§eVote: §acontinue §8| §cexit §7(" + seconds + "s)");
            }
        }
    }

    private void broadcast(TowerRun run, String message) {
        for (UUID playerId : run.players) {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null && player.isOnline()) {
                player.sendMessage(message);
            }
        }
    }

    private TowerRun runFor(UUID playerId) {
        UUID runId = playerRun.get(playerId);
        return runId == null ? null : runs.get(runId);
    }

    private LivingEntity spawnMob(TowerConfig tower, EntityType type) {
        World world = tower.arenaSpawn.getWorld();
        if (world == null) {
            return null;
        }
        Location loc = randomSpawn(tower.arenaSpawn, tower.arenaRadius);
        try {
            return (LivingEntity) world.spawnEntity(loc, type);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private Location randomSpawn(Location center, int radius) {
        World world = center.getWorld();
        if (world == null) {
            return center.clone();
        }
        for (int i = 0; i < 20; i++) {
            int x = center.getBlockX() + ThreadLocalRandom.current().nextInt(-radius, radius + 1);
            int z = center.getBlockZ() + ThreadLocalRandom.current().nextInt(-radius, radius + 1);
            int y = world.getHighestBlockYAt(x, z) + 1;
            Location probe = new Location(world, x + 0.5, y, z + 0.5, center.getYaw(), center.getPitch());
            if (probe.getBlock().isPassable() && probe.clone().add(0.0, 1.0, 0.0).getBlock().isPassable()) {
                return probe;
            }
        }
        return center.clone();
    }

    private boolean isEntityInvalid(UUID entityId) {
        var entity = Bukkit.getEntity(entityId);
        return !(entity instanceof LivingEntity living) || living.isDead() || !living.isValid();
    }

    private void despawnTracked(Set<UUID> ids) {
        for (UUID id : new ArrayList<>(ids)) {
            despawnEntity(id);
        }
        ids.clear();
    }

    private void despawnEntity(UUID id) {
        if (id == null) {
            return;
        }
        var entity = Bukkit.getEntity(id);
        if (entity instanceof LivingEntity living && living.isValid() && !living.isDead()) {
            living.remove();
        }
    }

    private List<ItemStack> copyInventory(Player player) {
        List<ItemStack> all = new ArrayList<>();
        for (ItemStack stack : player.getInventory().getContents()) {
            if (stack != null && stack.getType() != org.bukkit.Material.AIR) {
                all.add(stack.clone());
            }
        }
        for (ItemStack stack : player.getInventory().getArmorContents()) {
            if (stack != null && stack.getType() != org.bukkit.Material.AIR) {
                all.add(stack.clone());
            }
        }
        ItemStack offhand = player.getInventory().getItemInOffHand();
        if (offhand != null && offhand.getType() != org.bukkit.Material.AIR) {
            all.add(offhand.clone());
        }
        return all;
    }

    private void deliverLoot(Player looter, List<ItemStack> loot) {
        if (loot == null || loot.isEmpty()) {
            return;
        }
        for (ItemStack stack : loot) {
            if (stack == null || stack.getType() == org.bukkit.Material.AIR) {
                continue;
            }
            Map<Integer, ItemStack> overflow = looter.getInventory().addItem(stack.clone());
            if (!overflow.isEmpty()) {
                for (ItemStack remain : overflow.values()) {
                    looter.getWorld().dropItemNaturally(looter.getLocation(), remain);
                }
            }
        }
    }

    private void cleanupCorpse(CorpseData corpse, boolean notifyOwner) {
        if (corpse == null) {
            return;
        }
        corpseByPlayer.remove(corpse.ownerPlayerId);
        corpseByEntity.remove(corpse.corpseEntityId);
        var entity = Bukkit.getEntity(corpse.corpseEntityId);
        if (entity instanceof ArmorStand stand && stand.isValid() && !stand.isDead()) {
            stand.remove();
        }
        if (notifyOwner) {
            Player owner = Bukkit.getPlayer(corpse.ownerPlayerId);
            if (owner != null && owner.isOnline()) {
                owner.sendMessage("§7Your corpse vanished.");
            }
        }
    }

    private void openExitPrompt(Player player, TowerRun run) {
        ExitMode mode = run.phase == Phase.VOTING ? ExitMode.VOTE_EXIT : ExitMode.ABANDON;
        String confirmName = mode == ExitMode.VOTE_EXIT ? "\u00A7aConfirm EXIT vote" : "\u00A7cConfirm ABANDON";
        String detail1 = mode == ExitMode.VOTE_EXIT
            ? "\u00A77You will leave after this round."
            : "\u00A77Leave now and lose banked WCOIN.";
        String detail2 = mode == ExitMode.VOTE_EXIT
            ? "\u00A77No vote means continue."
            : "\u00A77Use this if the run is too hard.";

        exitPromptByPlayer.put(player.getUniqueId(), new TowerExitPrompt(run.runId, mode));
        Inventory menu = Bukkit.createInventory(null, 9, EXIT_MENU_TITLE);
        menu.setItem(EXIT_MENU_CONFIRM_SLOT, menuItem(Material.LIME_DYE, confirmName, detail1, detail2));
        menu.setItem(EXIT_MENU_CANCEL_SLOT, menuItem(Material.BARRIER, "\u00A77Cancel", "\u00A77Stay in the tower."));
        player.openInventory(menu);
    }

    private ItemStack menuItem(Material material, String name, String... loreLines) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            List<String> lore = new ArrayList<>();
            if (loreLines != null) {
                for (String line : loreLines) {
                    if (line != null && !line.isBlank()) {
                        lore.add(line);
                    }
                }
            }
            if (!lore.isEmpty()) {
                meta.setLore(lore);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private void buildRunExitPortal(TowerRun run) {
        if (run == null || run.tower == null || run.tower.arenaSpawn == null || run.tower.arenaSpawn.getWorld() == null) {
            return;
        }
        Location anchor = run.tower.arenaSpawn.clone();
        World world = anchor.getWorld();
        Facing facing = Facing.fromYaw(anchor.getYaw());
        int baseX = anchor.getBlockX();
        int baseY = anchor.getBlockY();
        int baseZ = anchor.getBlockZ();
        int localZ = -4;

        for (int x = -1; x <= 1; x++) {
            for (int y = 0; y <= 3; y++) {
                boolean frame = Math.abs(x) == 1 || y == 3;
                Material material = frame ? Material.CRYING_OBSIDIAN : Material.AIR;
                setRunTrackedType(run.runId, world, baseX, baseY, baseZ, facing, x, y, localZ, material);
                registerRunExitTrigger(run.runId, world, baseX, baseY, baseZ, facing, x, y, localZ);
            }
            setRunTrackedType(run.runId, world, baseX, baseY, baseZ, facing, x, -1, localZ, Material.POLISHED_DEEPSLATE);
        }

        setRunTrackedType(run.runId, world, baseX, baseY, baseZ, facing, 0, 0, localZ, Material.RESPAWN_ANCHOR);
        setRunTrackedType(run.runId, world, baseX, baseY, baseZ, facing, -2, 0, localZ, Material.SOUL_CAMPFIRE);
        setRunTrackedType(run.runId, world, baseX, baseY, baseZ, facing, 2, 0, localZ, Material.SOUL_CAMPFIRE);
    }

    private void unregisterRunExitPortal(UUID runId) {
        Map<BlockKey, Material> original = runExitOriginalBlocks.remove(runId);
        if (original != null) {
            for (Map.Entry<BlockKey, Material> entry : original.entrySet()) {
                BlockKey key = entry.getKey();
                World world = Bukkit.getWorld(key.worldId);
                if (world == null) {
                    continue;
                }
                Block block = world.getBlockAt(key.x, key.y, key.z);
                block.setType(entry.getValue(), false);
            }
        }
        runExitTriggers.remove(runId);
    }

    private void registerRunExitTrigger(
        UUID runId,
        World world,
        int baseX,
        int baseY,
        int baseZ,
        Facing facing,
        int localX,
        int localY,
        int localZ
    ) {
        Block block = blockAt(world, baseX, baseY, baseZ, facing, localX, localY, localZ);
        runExitTriggers.computeIfAbsent(runId, ignored -> new HashSet<>()).add(BlockKey.of(block));
    }

    private void setRunTrackedType(
        UUID runId,
        World world,
        int baseX,
        int baseY,
        int baseZ,
        Facing facing,
        int localX,
        int localY,
        int localZ,
        Material material
    ) {
        Block block = blockAt(world, baseX, baseY, baseZ, facing, localX, localY, localZ);
        BlockKey blockKey = BlockKey.of(block);
        runExitOriginalBlocks
            .computeIfAbsent(runId, ignored -> new HashMap<>())
            .putIfAbsent(blockKey, block.getType());
        block.setType(material, false);
    }

    private Block blockAt(
        World world,
        int baseX,
        int baseY,
        int baseZ,
        Facing facing,
        int localX,
        int localY,
        int localZ
    ) {
        return switch (facing) {
            case NORTH -> world.getBlockAt(baseX + localX, baseY + localY, baseZ + localZ);
            case SOUTH -> world.getBlockAt(baseX - localX, baseY + localY, baseZ - localZ);
            case EAST -> world.getBlockAt(baseX - localZ, baseY + localY, baseZ + localX);
            case WEST -> world.getBlockAt(baseX + localZ, baseY + localY, baseZ - localX);
        };
    }

    private void scaleMob(LivingEntity mob, double healthMultiplier, double damageMultiplier) {
        AttributeInstance maxHealth = mob.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            double scaled = Math.max(2.0, maxHealth.getBaseValue() * Math.max(0.2, healthMultiplier));
            maxHealth.setBaseValue(scaled);
            mob.setHealth(scaled);
        }
        AttributeInstance attack = mob.getAttribute(Attribute.ATTACK_DAMAGE);
        if (attack != null) {
            double scaled = Math.max(1.0, attack.getBaseValue() * Math.max(0.2, damageMultiplier));
            attack.setBaseValue(scaled);
        }
    }

    private EntityType randomWaveType(int wave) {
        if (wave <= 2) return pick(EntityType.ZOMBIE, EntityType.HUSK, EntityType.SPIDER);
        if (wave <= 5) return pick(EntityType.HUSK, EntityType.CAVE_SPIDER, EntityType.PILLAGER, EntityType.SKELETON);
        if (wave <= 8) return pick(EntityType.WITHER_SKELETON, EntityType.PILLAGER, EntityType.VINDICATOR, EntityType.BLAZE);
        return pick(EntityType.WITHER_SKELETON, EntityType.BLAZE, EntityType.VINDICATOR, EntityType.PIGLIN_BRUTE);
    }

    private EntityType randomBossType(int wave) {
        if (wave <= 3) return pick(EntityType.VINDICATOR, EntityType.RAVAGER);
        if (wave <= 6) return pick(EntityType.WITHER_SKELETON, EntityType.PIGLIN_BRUTE, EntityType.EVOKER);
        return pick(EntityType.EVOKER, EntityType.WARDEN, EntityType.PIGLIN_BRUTE);
    }

    private EntityType pick(EntityType... candidates) {
        return candidates[ThreadLocalRandom.current().nextInt(candidates.length)];
    }

    private String displayName(EntityType type) {
        String[] parts = type.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private Location readLocation(ConfigurationSection section, World world, Location fallback) {
        if (section == null) return fallback.clone();
        return new Location(
            world,
            section.getDouble("x", fallback.getX()),
            section.getDouble("y", fallback.getY()),
            section.getDouble("z", fallback.getZ()),
            (float) section.getDouble("yaw", fallback.getYaw()),
            (float) section.getDouble("pitch", fallback.getPitch())
        );
    }

    private boolean pasteSchematicIfConfigured(ConfigurationSection mapSection, World world, String dungeonId, Location fallbackOrigin) {
        if (mapSection == null || world == null) return false;
        String schematicPath = mapSection.getString("schematic", "");
        if (schematicPath == null || schematicPath.isBlank()) return false;

        File schematic = resolveFile(schematicPath);
        if (schematic == null || !schematic.isFile()) {
            plugin.getLogger().warning("[WalhallaDungeons] Type3 map file missing for " + dungeonId + ": " + schematicPath);
            return false;
        }

        Location origin = readLocation(mapSection.getConfigurationSection("origin"), world, fallbackOrigin);
        if (pasteSchematic(world, schematic, origin)) {
            plugin.getLogger().info("[WalhallaDungeons] Type3 map pasted for " + dungeonId + ": " + schematic.getName());
            return true;
        } else {
            plugin.getLogger().warning("[WalhallaDungeons] Type3 map paste failed for " + dungeonId + ": " + schematic.getName());
            return false;
        }
    }

    private boolean pasteSchematic(World world, File schematic, Location origin) {
        try {
            ClipboardFormat format = ClipboardFormats.findByFile(schematic);
            if (format == null) return false;

            Clipboard clipboard;
            try (ClipboardReader reader = format.getReader(new FileInputStream(schematic))) {
                clipboard = reader.read();
            }
            BlockVector3 min = clipboard.getRegion().getMinimumPoint();
            int pasteX = origin.getBlockX() - min.getBlockX();
            int pasteY = origin.getBlockY() - min.getBlockY();
            int pasteZ = origin.getBlockZ() - min.getBlockZ();
            BlockVector3 to = BlockVector3.at(pasteX, pasteY, pasteZ);

            try (EditSession editSession = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(world))) {
                editSession.setFastMode(true);
                editSession.setTrackingHistory(false);
                editSession.setSideEffectApplier(SideEffectSet.none());
                Operation operation = new ClipboardHolder(clipboard)
                    .createPaste(editSession)
                    .to(to)
                    .ignoreAirBlocks(true)
                    .build();
                Operations.complete(operation);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private File resolveFile(String path) {
        if (path == null || path.isBlank()) return null;
        File configured = new File(path);
        if (configured.isAbsolute()) return configured;
        File resolved = new File(plugin.getDataFolder(), path);
        if (resolved.isFile()) return resolved;

        String resourcePath = path.replace('\\', '/');
        try (InputStream resource = plugin.getResource(resourcePath)) {
            if (resource == null) return resolved;
            File parent = resolved.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            Files.copy(resource, resolved.toPath(), StandardCopyOption.REPLACE_EXISTING);
            plugin.getLogger().info("[WalhallaDungeons] Extracted bundled Type3 schematic: " + resourcePath);
        } catch (IOException ex) {
            plugin.getLogger().warning("[WalhallaDungeons] Could not extract Type3 schematic " + resourcePath + ": " + ex.getMessage());
        }
        return resolved;
    }

    private enum ExitMode {
        ABANDON,
        VOTE_EXIT
    }

    private static final class TowerExitPrompt {
        private final UUID runId;
        private final ExitMode mode;

        private TowerExitPrompt(UUID runId, ExitMode mode) {
            this.runId = runId;
            this.mode = mode;
        }
    }

    private static final class BlockKey {
        private final UUID worldId;
        private final int x;
        private final int y;
        private final int z;

        private BlockKey(UUID worldId, int x, int y, int z) {
            this.worldId = worldId;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        private static BlockKey of(Block block) {
            return new BlockKey(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof BlockKey other)) {
                return false;
            }
            return x == other.x && y == other.y && z == other.z && worldId.equals(other.worldId);
        }

        @Override
        public int hashCode() {
            int result = worldId.hashCode();
            result = 31 * result + x;
            result = 31 * result + y;
            result = 31 * result + z;
            return result;
        }
    }

    private enum Facing {
        NORTH,
        SOUTH,
        EAST,
        WEST;

        private static Facing fromYaw(float yaw) {
            float normalized = yaw % 360f;
            if (normalized < 0f) {
                normalized += 360f;
            }
            if (normalized >= 45f && normalized < 135f) {
                return WEST;
            }
            if (normalized >= 135f && normalized < 225f) {
                return NORTH;
            }
            if (normalized >= 225f && normalized < 315f) {
                return EAST;
            }
            return SOUTH;
        }
    }

    private enum Phase {
        PREPARING,
        WAVE,
        BOSS,
        VOTING
    }

    private static final class TowerConfig {
        private final String id;
        private final String dungeonId;
        private final Location entry;
        private final Location arenaSpawn;
        private final int minPlayers;
        private final int maxPlayers;
        private final int baseMobs;
        private final int mobsPerWave;
        private final int maxMobs;
        private final int rewardBaseWcoin;
        private final int rewardPerWave;
        private final long startDelayMs;
        private final long voteDurationMs;
        private final int arenaRadius;
        private final String zoneMode;
        private final boolean lootOnCorpse;
        private final long corpseDurationMs;
        private volatile UUID activeRunId;

        private TowerConfig(
            String id,
            String dungeonId,
            Location entry,
            Location arenaSpawn,
            int minPlayers,
            int maxPlayers,
            int baseMobs,
            int mobsPerWave,
            int maxMobs,
            int rewardBaseWcoin,
            int rewardPerWave,
            long startDelayMs,
            long voteDurationMs,
            int arenaRadius,
            String zoneMode,
            boolean lootOnCorpse,
            long corpseDurationMs
        ) {
            this.id = id;
            this.dungeonId = dungeonId;
            this.entry = entry;
            this.arenaSpawn = arenaSpawn;
            this.minPlayers = minPlayers;
            this.maxPlayers = maxPlayers;
            this.baseMobs = baseMobs;
            this.mobsPerWave = mobsPerWave;
            this.maxMobs = maxMobs;
            this.rewardBaseWcoin = rewardBaseWcoin;
            this.rewardPerWave = rewardPerWave;
            this.startDelayMs = startDelayMs;
            this.voteDurationMs = voteDurationMs;
            this.arenaRadius = arenaRadius;
            this.zoneMode = zoneMode;
            this.lootOnCorpse = lootOnCorpse;
            this.corpseDurationMs = corpseDurationMs;
        }
    }

    private static final class CorpseData {
        private final UUID runId;
        private final UUID ownerPlayerId;
        private final UUID corpseEntityId;
        private final Location location;
        private final long expiresAtMs;
        private List<ItemStack> loot = List.of();
        private boolean looted;

        private CorpseData(UUID runId, UUID ownerPlayerId, UUID corpseEntityId, Location location, long durationMs) {
            this.runId = runId;
            this.ownerPlayerId = ownerPlayerId;
            this.corpseEntityId = corpseEntityId;
            this.location = location.clone();
            this.expiresAtMs = System.currentTimeMillis() + durationMs;
        }
    }

    private static final class TowerRun {
        private final UUID runId = UUID.randomUUID();
        private final TowerConfig tower;
        private final Set<UUID> players = new HashSet<>();
        private final Set<UUID> alivePlayers = new HashSet<>();
        private final Set<UUID> votedExit = new HashSet<>();
        private final Set<UUID> waveMobs = new HashSet<>();
        private final Map<UUID, Integer> wcoinBank = new HashMap<>();
        private int wave = 0;
        private Phase phase = Phase.PREPARING;
        private long nextPhaseAt = 0L;
        private UUID bossEntityId;

        private TowerRun(TowerConfig tower) {
            this.tower = tower;
        }
    }
}
