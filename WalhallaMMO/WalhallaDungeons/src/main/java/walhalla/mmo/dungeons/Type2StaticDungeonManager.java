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
import org.bukkit.block.Container;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.dungeons.model.DungeonDefinition;
import walhalla.mmo.dungeons.model.DungeonMobSpawn;
import walhalla.mmo.dungeons.model.DungeonType;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
public final class Type2StaticDungeonManager {
    private static final String ROOT = "type2.dungeons";
    private static final Set<DungeonType> SUPPORTED = EnumSet.of(DungeonType.DANGEROUS, DungeonType.BLACK, DungeonType.CORRUPTED);

    private final JavaPlugin plugin;
    private final DungeonManager dungeonManager;
    private final TokenManager tokenManager;
    private final Map<String, State> byDungeon = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerDungeon = new ConcurrentHashMap<>();
    private final Map<UUID, Location> playerReturn = new ConcurrentHashMap<>();
    private final Map<BlockKey, String> exitTriggers = new ConcurrentHashMap<>();
    private final Map<UUID, Set<BlockKey>> playerPlacedBlocks = new ConcurrentHashMap<>();
    private final Map<BlockKey, UUID> placedBlockOwner = new ConcurrentHashMap<>();
    private final Map<UUID, Set<UUID>> playerDroppedItems = new ConcurrentHashMap<>();
    private int tickTaskId = -1;

    public Type2StaticDungeonManager(JavaPlugin plugin, DungeonManager dungeonManager, TokenManager tokenManager) {
        this.plugin = plugin;
        this.dungeonManager = dungeonManager;
        this.tokenManager = tokenManager;
    }

    public void reload(FileConfiguration config) {
        shutdown();
        byDungeon.clear();
        exitTriggers.clear();

        ConfigurationSection root = config.getConfigurationSection(ROOT);
        if (root == null) return;

        for (String dungeonId : root.getKeys(false)) {
            DungeonDefinition def = dungeonManager.getDefinition(dungeonId);
            if (def == null || !SUPPORTED.contains(def.getType())) continue;

            ConfigurationSection section = root.getConfigurationSection(dungeonId);
            if (section == null || !section.getBoolean("enabled", true)) continue;

            World world = Bukkit.getWorld(section.getString("world", def.getWorldName()));
            if (world == null) continue;

            Location entry = readLocation(section.getConfigurationSection("entry"), world, def.createEntryLocation(world));
            Location exit = readLocation(section.getConfigurationSection("exit"), world, entry);
            Location bossSpawn = readLocation(section.getConfigurationSection("boss.spawn"), world, entry.clone().add(0.0, 0.0, 10.0));
            pasteSchematicIfConfigured(section.getConfigurationSection("map"), world, dungeonId, entry);

            String bossId = section.getString("boss.id", def.getBossId());
            int rewardWcoin = Math.max(0, section.getInt("reward.wcoin", def.getType().baseWcoin));
            int rewardTokens = Math.max(0, section.getInt("reward.tokens", def.getType().baseTokens));
            int spawnRadius = Math.max(8, section.getInt("spawn-radius", 28));
            int protectRadius = Math.max(20, section.getInt("protect-radius", 120));
            int leaveRadius = Math.max(protectRadius, section.getInt("leave-radius", protectRadius + 48));
            long bossRespawnMs = Math.max(30, section.getInt("boss.respawn-seconds", 300)) * 1000L;
            String zoneMode = section.getString("zone-mode", "safe_pve");
            DifficultyProfile difficulty = DifficultyProfile.fromKey(section.getString("difficulty", "normal"));
            EntityType bossType = parseBossType(section.getString("boss.type", ""), fallbackBossType(def.getType()));
            List<Location> manualMobSpawns = readMobSpawns(section.getMapList("mob-spawns"), world);
            List<ChestTemplate> chestTemplates = readChestTemplates(section.getMapList("chests"), world);

            State state = new State(
                dungeonId,
                def,
                entry,
                bossSpawn,
                bossType,
                bossId,
                zoneMode,
                rewardWcoin,
                rewardTokens,
                spawnRadius,
                protectRadius,
                leaveRadius,
                bossRespawnMs,
                difficulty,
                manualMobSpawns,
                chestTemplates
            );
            byDungeon.put(dungeonId, state);
            registerExitTrigger(dungeonId, exit);
        }

        if (!byDungeon.isEmpty()) {
            tickTaskId = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, this::tick, 20L, 40L);
            plugin.getLogger().info("[WalhallaDungeons] Type2 static dungeons enabled: " + byDungeon.size());
        }
    }

    public void shutdown() {
        if (tickTaskId != -1) {
            Bukkit.getScheduler().cancelTask(tickTaskId);
            tickTaskId = -1;
        }
    }

    public boolean isStaticDungeon(String dungeonId) {
        return byDungeon.containsKey(dungeonId);
    }

    public boolean handlePortalEnter(Player player, String dungeonId) {
        State state = byDungeon.get(dungeonId);
        if (state == null || player == null) return false;
        playerReturn.put(player.getUniqueId(), player.getLocation().clone());
        playerDungeon.put(player.getUniqueId(), dungeonId);
        player.teleport(state.entry.clone());
        player.sendMessage("§aEntered static dungeon: §e" + state.definition.getDisplayName());
        player.sendMessage("§7Mode: §f" + state.zoneMode);
        return true;
    }

    public boolean handleExitInteract(Player player, Block clickedBlock) {
        if (player == null || clickedBlock == null) return false;
        String triggerDungeon = exitTriggers.get(BlockKey.of(clickedBlock.getLocation()));
        if (triggerDungeon == null) return false;
        if (!triggerDungeon.equals(playerDungeon.get(player.getUniqueId()))) {
            player.sendMessage("§cThis exit portal is not linked to your current static dungeon.");
            return true;
        }
        forceExit(player);
        return true;
    }

    public boolean forceExit(Player player) {
        if (player == null) return false;
        UUID playerId = player.getUniqueId();
        String dungeonId = playerDungeon.remove(playerId);
        Location back = playerReturn.remove(playerId);
        if (dungeonId == null) return false;
        clearPlayerArtifacts(playerId);
        if (back != null && back.getWorld() != null) {
            player.teleport(back);
        }
        player.sendMessage("§aYou left the static dungeon.");
        return true;
    }

    public int forceExitPlayers(String dungeonId) {
        if (dungeonId == null || dungeonId.isBlank()) return 0;
        int affected = 0;
        for (Map.Entry<UUID, String> entry : new ArrayList<>(playerDungeon.entrySet())) {
            if (!dungeonId.equalsIgnoreCase(entry.getValue())) continue;
            UUID playerId = entry.getKey();
            Player player = Bukkit.getPlayer(playerId);
            if (player != null && player.isOnline()) {
                forceExit(player);
            } else {
                clearPlayerState(playerId);
            }
            affected++;
        }
        return affected;
    }

    public void clearPlayerState(UUID playerId) {
        if (playerId == null) return;
        playerDungeon.remove(playerId);
        playerReturn.remove(playerId);
        clearPlayerArtifacts(playerId);
    }

    public void handlePlayerRelocation(Player player) {
        if (player == null) return;
        String dungeonId = playerDungeon.get(player.getUniqueId());
        if (dungeonId == null) return;
        State state = byDungeon.get(dungeonId);
        if (state == null || !state.contains(player.getLocation(), state.leaveRadius)) {
            clearPlayerState(player.getUniqueId());
        }
    }

    public boolean shouldBlockPvp(Player attacker, Player victim) {
        if (attacker == null || victim == null) return false;
        State attackerState = stateForPlayer(attacker.getUniqueId());
        State victimState = stateForPlayer(victim.getUniqueId());
        return isSafePve(attackerState) || isSafePve(victimState);
    }

    public boolean shouldKeepInventoryOnDeath(Player player) {
        if (player == null) return false;
        State state = stateForPlayer(player.getUniqueId());
        if (state == null) return false;
        return isSafePve(state) || isOrangeNoLoss(state);
    }

    public void trackDroppedItem(Player player, Item item) {
        if (player == null || item == null) return;
        State state = stateForPlayer(player.getUniqueId());
        if (state == null) return;
        if (!state.contains(item.getLocation(), state.leaveRadius)) return;
        playerDroppedItems
            .computeIfAbsent(player.getUniqueId(), ignored -> ConcurrentHashMap.newKeySet())
            .add(item.getUniqueId());
    }

    public boolean handleBlockPlace(Player player, Block block, Block replaced) {
        if (player == null || block == null) return false;
        State state = stateAt(block.getLocation());
        if (state == null) return false;
        if (player.hasPermission("walhalla.admin")) return false;

        String currentDungeon = playerDungeon.get(player.getUniqueId());
        if (!state.dungeonId.equals(currentDungeon)) return true;
        if (replaced != null && !replaced.isPassable()) return true;

        BlockKey key = BlockKey.of(block.getLocation());
        placedBlockOwner.put(key, player.getUniqueId());
        playerPlacedBlocks.computeIfAbsent(player.getUniqueId(), ignored -> ConcurrentHashMap.newKeySet()).add(key);
        return false;
    }

    public boolean handleBlockBreak(Player player, Block block) {
        if (player == null || block == null) return false;
        State state = stateAt(block.getLocation());
        if (state == null) return false;

        BlockKey key = BlockKey.of(block.getLocation());
        if (player.hasPermission("walhalla.admin")) {
            UUID ownerId = placedBlockOwner.remove(key);
            if (ownerId != null) {
                Set<BlockKey> owned = playerPlacedBlocks.get(ownerId);
                if (owned != null) {
                    owned.remove(key);
                    if (owned.isEmpty()) playerPlacedBlocks.remove(ownerId);
                }
            }
            return false;
        }
        UUID owner = placedBlockOwner.get(key);
        if (owner == null) return true;
        placedBlockOwner.remove(key);
        Set<BlockKey> owned = playerPlacedBlocks.get(owner);
        if (owned != null) {
            owned.remove(key);
            if (owned.isEmpty()) playerPlacedBlocks.remove(owner);
        }
        return false;
    }

    public void filterExplosion(List<Block> blocks) {
        if (blocks == null || blocks.isEmpty()) return;
        blocks.removeIf(block -> {
            State state = stateAt(block.getLocation());
            if (state == null) return false;
            BlockKey key = BlockKey.of(block.getLocation());
            return !placedBlockOwner.containsKey(key);
        });
    }

    public boolean handleEntityChangeBlock(Block block) {
        if (block == null) return false;
        State state = stateAt(block.getLocation());
        if (state == null) return false;
        BlockKey key = BlockKey.of(block.getLocation());
        return !placedBlockOwner.containsKey(key);
    }

    public void handleEntityDeath(LivingEntity entity) {
        if (entity == null) return;
        UUID dead = entity.getUniqueId();
        for (State state : byDungeon.values()) {
            if (state.mobEntities.remove(dead)) return;
            if (!dead.equals(state.bossEntity)) continue;
            state.bossEntity = null;
            state.nextBossSpawnAt = System.currentTimeMillis() + state.bossRespawnMs;
            Player killer = entity.getKiller();
            if (killer != null && killer.isOnline()) {
                tokenManager.rewardDirect(killer, state.rewardWcoin, state.rewardTokens, "static_boss:" + state.definition.getId());
                killer.sendMessage("§6Static boss defeated!");
            }
            return;
        }
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (State state : byDungeon.values()) {
            state.mobEntities.removeIf(uuid -> {
                var entity = Bukkit.getEntity(uuid);
                return !(entity instanceof LivingEntity living) || living.isDead() || !living.isValid();
            });
            ensureCyclicMobs(state);
            ensureBoss(state, now);
            ensureConfiguredChests(state);
        }
    }

    private void ensureCyclicMobs(State state) {
        List<EntityType> targets = new ArrayList<>();
        for (DungeonMobSpawn spawn : state.definition.getEncounterMobs()) {
            for (int i = 0; i < spawn.count(); i++) targets.add(spawn.type());
        }
        if (targets.isEmpty()) return;

        int desiredCount = Math.max(1, (int) Math.round(targets.size() * state.difficulty.mobCountMultiplier));
        int missing = Math.max(0, desiredCount - state.mobEntities.size());
        for (int i = 0; i < missing; i++) {
            EntityType type = targets.get(ThreadLocalRandom.current().nextInt(targets.size()));
            Location spawnLoc = nextMobSpawn(state);
            LivingEntity mob = (LivingEntity) state.entry.getWorld().spawnEntity(spawnLoc, type);
            mob.addScoreboardTag("walhalla_type2_static_mob");
            applyDifficultyAttributes(mob, state.difficulty, false);
            state.mobEntities.add(mob.getUniqueId());
        }
    }

    private void ensureBoss(State state, long now) {
        if (state.bossEntity != null) {
            var entity = Bukkit.getEntity(state.bossEntity);
            if (entity instanceof LivingEntity living && living.isValid() && !living.isDead()) return;
            state.bossEntity = null;
            state.nextBossSpawnAt = Math.max(state.nextBossSpawnAt, now + state.bossRespawnMs);
        }
        if (now < state.nextBossSpawnAt) return;
        LivingEntity boss = (LivingEntity) state.entry.getWorld().spawnEntity(state.bossSpawn, state.bossType);
        String label = state.bossId == null || state.bossId.isBlank() ? state.definition.getDisplayName() + " Boss" : state.bossId;
        boss.setCustomName("§5[Boss] " + label);
        boss.setCustomNameVisible(true);
        boss.addScoreboardTag("walhalla_type2_static_boss");
        applyDifficultyAttributes(boss, state.difficulty, true);
        state.bossEntity = boss.getUniqueId();
    }

    private Location nextMobSpawn(State state) {
        if (state.manualMobSpawns.isEmpty()) {
            return randomSpawn(state.entry, state.spawnRadius);
        }
        int idx = ThreadLocalRandom.current().nextInt(state.manualMobSpawns.size());
        Location base = state.manualMobSpawns.get(idx).clone();
        if (isSafe(base)) {
            return base;
        }
        return randomSpawn(base, Math.max(2, Math.min(8, state.spawnRadius / 3)));
    }

    private Location randomSpawn(Location center, int radius) {
        World world = center.getWorld();
        if (world == null) return center.clone();
        for (int attempt = 0; attempt < 20; attempt++) {
            int x = center.getBlockX() + ThreadLocalRandom.current().nextInt(-radius, radius + 1);
            int z = center.getBlockZ() + ThreadLocalRandom.current().nextInt(-radius, radius + 1);
            int y = world.getHighestBlockYAt(x, z) + 1;
            Location probe = new Location(world, x + 0.5, y, z + 0.5, center.getYaw(), center.getPitch());
            if (isSafe(probe)) return probe;
        }
        return center.clone();
    }

    private boolean isSafe(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        Material below = loc.clone().add(0.0, -1.0, 0.0).getBlock().getType();
        return below.isSolid() && loc.getBlock().isPassable() && loc.clone().add(0.0, 1.0, 0.0).getBlock().isPassable();
    }

    private void registerExitTrigger(String dungeonId, Location exit) {
        for (int x = -1; x <= 1; x++) {
            for (int y = 0; y <= 3; y++) {
                for (int z = -1; z <= 1; z++) {
                    exitTriggers.put(BlockKey.of(exit.clone().add(x, y, z)), dungeonId);
                }
            }
        }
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

    private EntityType parseBossType(String raw, EntityType fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            EntityType parsed = EntityType.valueOf(raw.toUpperCase(Locale.ROOT));
            return parsed.getEntityClass() != null && LivingEntity.class.isAssignableFrom(parsed.getEntityClass()) ? parsed : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private EntityType fallbackBossType(DungeonType type) {
        return switch (type) {
            case CONTESTED -> EntityType.HUSK;
            case DANGEROUS -> EntityType.VINDICATOR;
            case BLACK -> EntityType.WITHER_SKELETON;
            case CORRUPTED -> EntityType.EVOKER;
        };
    }

    private record BlockKey(UUID worldId, int x, int y, int z) {
        private static BlockKey of(Location location) {
            return new BlockKey(location.getWorld().getUID(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
        }
    }

    private State stateAt(Location location) {
        if (location == null || location.getWorld() == null) return null;
        for (State state : byDungeon.values()) {
            if (state.contains(location, state.protectRadius)) return state;
        }
        return null;
    }

    private void removePlacedBlocks(UUID playerId) {
        Set<BlockKey> keys = playerPlacedBlocks.remove(playerId);
        if (keys == null) return;
        for (BlockKey key : keys) {
            UUID owner = placedBlockOwner.get(key);
            if (!playerId.equals(owner)) continue;
            World world = Bukkit.getWorld(key.worldId);
            if (world == null) continue;
            world.getBlockAt(key.x, key.y, key.z).setType(Material.AIR, false);
            placedBlockOwner.remove(key);
        }
    }

    private void removeDroppedItems(UUID playerId) {
        Set<UUID> drops = playerDroppedItems.remove(playerId);
        if (drops == null) return;
        for (UUID entityId : drops) {
            var entity = Bukkit.getEntity(entityId);
            if (entity instanceof Item item && item.isValid() && !item.isDead()) {
                item.remove();
            }
        }
    }

    private void clearPlayerArtifacts(UUID playerId) {
        removePlacedBlocks(playerId);
        removeDroppedItems(playerId);
    }

    private State stateForPlayer(UUID playerId) {
        if (playerId == null) return null;
        String dungeonId = playerDungeon.get(playerId);
        if (dungeonId == null) return null;
        return byDungeon.get(dungeonId);
    }

    private boolean isSafePve(State state) {
        return state != null && "safe_pve".equalsIgnoreCase(state.zoneMode);
    }

    private boolean isOrangeNoLoss(State state) {
        return state != null && "orange_pvp_no_loss".equalsIgnoreCase(state.zoneMode);
    }

    private void applyDifficultyAttributes(LivingEntity entity, DifficultyProfile difficulty, boolean boss) {
        if (entity == null || difficulty == null) return;
        double healthMultiplier = boss ? difficulty.bossHealthMultiplier : difficulty.mobHealthMultiplier;
        double damageMultiplier = boss ? difficulty.bossDamageMultiplier : difficulty.mobDamageMultiplier;
        scaleAttribute(entity, Attribute.MAX_HEALTH, healthMultiplier, true);
        scaleAttribute(entity, Attribute.ATTACK_DAMAGE, damageMultiplier, false);
        scaleAttribute(entity, Attribute.ARMOR, Math.max(1.0, healthMultiplier * 0.85), false);
    }

    private void scaleAttribute(LivingEntity entity, Attribute attribute, double multiplier, boolean refillHealth) {
        if (multiplier <= 0.0) return;
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) return;

        double base = instance.getBaseValue();
        double scaled = Math.max(1.0D, base * multiplier);
        instance.setBaseValue(scaled);
        if (refillHealth && attribute == Attribute.MAX_HEALTH) {
            double effectiveMax = instance.getValue();
            double healthTarget = Math.max(1.0D, Math.min(effectiveMax, scaled));
            try {
                entity.setHealth(healthTarget);
            } catch (IllegalArgumentException ex) {
                // Attribute modifiers drove effective max below the floor.
            }
        }
    }

    private void ensureConfiguredChests(State state) {
        if (state.chestTemplates.isEmpty()) return;
        for (ChestTemplate template : state.chestTemplates) {
            World world = Bukkit.getWorld(template.location.getWorld().getUID());
            if (world == null) continue;
            Block block = world.getBlockAt(
                template.location.getBlockX(),
                template.location.getBlockY(),
                template.location.getBlockZ()
            );
            if (!(block.getState() instanceof Container container)) continue;
            Inventory inv = container.getInventory();
            ItemStack[] desired = new ItemStack[inv.getSize()];
            for (Map.Entry<Integer, ItemStack> row : template.itemsBySlot.entrySet()) {
                int slot = row.getKey();
                if (slot < 0 || slot >= desired.length) continue;
                desired[slot] = row.getValue() == null ? null : row.getValue().clone();
            }
            if (!inventoryDiffers(inv.getContents(), desired)) continue;
            inv.setContents(desired);
            container.update(true, false);
        }
    }

    private boolean inventoryDiffers(ItemStack[] current, ItemStack[] desired) {
        int size = Math.max(current == null ? 0 : current.length, desired == null ? 0 : desired.length);
        for (int i = 0; i < size; i++) {
            ItemStack a = (current != null && i < current.length) ? current[i] : null;
            ItemStack b = (desired != null && i < desired.length) ? desired[i] : null;
            if (!itemEquals(a, b)) {
                return true;
            }
        }
        return false;
    }

    private boolean itemEquals(ItemStack a, ItemStack b) {
        if (a == null || a.getType().isAir()) return b == null || b.getType().isAir();
        if (b == null || b.getType().isAir()) return false;
        return a.isSimilar(b) && a.getAmount() == b.getAmount();
    }

    private List<Location> readMobSpawns(List<Map<?, ?>> rows, World world) {
        if (rows == null || rows.isEmpty()) return List.of();
        List<Location> result = new ArrayList<>();
        for (Map<?, ?> row : rows) {
            double x = readMapDouble(row, "x", Double.NaN);
            double y = readMapDouble(row, "y", Double.NaN);
            double z = readMapDouble(row, "z", Double.NaN);
            if (Double.isNaN(x) || Double.isNaN(y) || Double.isNaN(z)) continue;
            float yaw = (float) readMapDouble(row, "yaw", 0.0);
            float pitch = (float) readMapDouble(row, "pitch", 0.0);
            result.add(new Location(world, x, y, z, yaw, pitch));
        }
        return result;
    }

    private List<ChestTemplate> readChestTemplates(List<Map<?, ?>> rows, World world) {
        if (rows == null || rows.isEmpty()) return List.of();
        List<ChestTemplate> result = new ArrayList<>();
        for (Map<?, ?> row : rows) {
            double x = readMapDouble(row, "x", Double.NaN);
            double y = readMapDouble(row, "y", Double.NaN);
            double z = readMapDouble(row, "z", Double.NaN);
            if (Double.isNaN(x) || Double.isNaN(y) || Double.isNaN(z)) continue;
            float yaw = (float) readMapDouble(row, "yaw", 0.0);
            float pitch = (float) readMapDouble(row, "pitch", 0.0);
            Location loc = new Location(world, x, y, z, yaw, pitch);

            Map<Integer, ItemStack> itemsBySlot = new LinkedHashMap<>();
            Object rawItems = row.get("items");
            if (rawItems instanceof List<?> list) {
                for (Object raw : list) {
                    if (!(raw instanceof Map<?, ?> itemRow)) continue;
                    int slot = (int) Math.floor(readMapDouble(itemRow, "slot", -1));
                    Object itemObj = itemRow.get("item");
                    if (slot < 0 || !(itemObj instanceof ItemStack item)) continue;
                    itemsBySlot.put(slot, item.clone());
                }
            }
            result.add(new ChestTemplate(loc, itemsBySlot));
        }
        return result;
    }

    private double readMapDouble(Map<?, ?> row, String key, double fallback) {
        Object raw = row.get(key);
        if (raw instanceof Number number) return number.doubleValue();
        try {
            return raw == null ? fallback : Double.parseDouble(String.valueOf(raw));
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private void pasteSchematicIfConfigured(ConfigurationSection mapSection, World world, String dungeonId, Location fallbackOrigin) {
        if (mapSection == null || world == null) return;
        String schematicPath = mapSection.getString("schematic", "");
        if (schematicPath == null || schematicPath.isBlank()) return;

        File schematic = resolveFile(schematicPath);
        if (schematic == null || !schematic.isFile()) {
            plugin.getLogger().warning("[WalhallaDungeons] Type2 map file missing for " + dungeonId + ": " + schematicPath);
            return;
        }

        Location origin = readLocation(mapSection.getConfigurationSection("origin"), world, fallbackOrigin);
        if (pasteSchematic(world, schematic, origin)) {
            plugin.getLogger().info("[WalhallaDungeons] Type2 map pasted for " + dungeonId + ": " + schematic.getName());
        } else {
            plugin.getLogger().warning("[WalhallaDungeons] Type2 map paste failed for " + dungeonId + ": " + schematic.getName());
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
            plugin.getLogger().info("[WalhallaDungeons] Extracted bundled schematic: " + resourcePath);
        } catch (IOException ex) {
            plugin.getLogger().warning("[WalhallaDungeons] Could not extract schematic " + resourcePath + ": " + ex.getMessage());
        }
        return resolved;
    }

    private static final class State {
        private final String dungeonId;
        private final DungeonDefinition definition;
        private final Location entry;
        private final Location bossSpawn;
        private final EntityType bossType;
        private final String bossId;
        private final String zoneMode;
        private final int rewardWcoin;
        private final int rewardTokens;
        private final int spawnRadius;
        private final int protectRadius;
        private final int leaveRadius;
        private final long bossRespawnMs;
        private final DifficultyProfile difficulty;
        private final List<Location> manualMobSpawns;
        private final List<ChestTemplate> chestTemplates;
        private final Set<UUID> mobEntities = new HashSet<>();
        private UUID bossEntity;
        private long nextBossSpawnAt = System.currentTimeMillis();

        private State(
            String dungeonId,
            DungeonDefinition definition,
            Location entry,
            Location bossSpawn,
            EntityType bossType,
            String bossId,
            String zoneMode,
            int rewardWcoin,
            int rewardTokens,
            int spawnRadius,
            int protectRadius,
            int leaveRadius,
            long bossRespawnMs,
            DifficultyProfile difficulty,
            List<Location> manualMobSpawns,
            List<ChestTemplate> chestTemplates
        ) {
            this.dungeonId = dungeonId;
            this.definition = definition;
            this.entry = entry;
            this.bossSpawn = bossSpawn;
            this.bossType = bossType;
            this.bossId = bossId;
            this.zoneMode = zoneMode;
            this.rewardWcoin = rewardWcoin;
            this.rewardTokens = rewardTokens;
            this.spawnRadius = spawnRadius;
            this.protectRadius = protectRadius;
            this.leaveRadius = leaveRadius;
            this.bossRespawnMs = bossRespawnMs;
            this.difficulty = difficulty == null ? DifficultyProfile.NORMAL : difficulty;
            this.manualMobSpawns = List.copyOf(manualMobSpawns == null ? List.of() : manualMobSpawns);
            this.chestTemplates = List.copyOf(chestTemplates == null ? List.of() : chestTemplates);
        }

        private boolean contains(Location location, int radius) {
            if (location == null || location.getWorld() == null) return false;
            if (entry.getWorld() == null) return false;
            if (!entry.getWorld().getUID().equals(location.getWorld().getUID())) return false;
            return entry.distanceSquared(location) <= (double) radius * radius;
        }
    }

    private static final class ChestTemplate {
        private final Location location;
        private final Map<Integer, ItemStack> itemsBySlot;

        private ChestTemplate(Location location, Map<Integer, ItemStack> itemsBySlot) {
            this.location = location;
            this.itemsBySlot = Map.copyOf(itemsBySlot == null ? Map.of() : itemsBySlot);
        }
    }

    private enum DifficultyProfile {
        EASY("easy", 0.80, 0.90, 0.90, 0.90, 0.90),
        NORMAL("normal", 1.00, 1.00, 1.00, 1.00, 1.00),
        HARD("hard", 1.35, 1.20, 1.20, 1.45, 1.30),
        ELITE("elite", 1.80, 1.35, 1.35, 2.00, 1.60);

        private final String key;
        private final double mobCountMultiplier;
        private final double mobHealthMultiplier;
        private final double mobDamageMultiplier;
        private final double bossHealthMultiplier;
        private final double bossDamageMultiplier;

        DifficultyProfile(
            String key,
            double mobCountMultiplier,
            double mobHealthMultiplier,
            double mobDamageMultiplier,
            double bossHealthMultiplier,
            double bossDamageMultiplier
        ) {
            this.key = key;
            this.mobCountMultiplier = mobCountMultiplier;
            this.mobHealthMultiplier = mobHealthMultiplier;
            this.mobDamageMultiplier = mobDamageMultiplier;
            this.bossHealthMultiplier = bossHealthMultiplier;
            this.bossDamageMultiplier = bossDamageMultiplier;
        }

        private static DifficultyProfile fromKey(String raw) {
            if (raw == null || raw.isBlank()) return NORMAL;
            String normalized = raw.toLowerCase(Locale.ROOT);
            for (DifficultyProfile profile : values()) {
                if (profile.key.equals(normalized)) {
                    return profile;
                }
            }
            return switch (normalized) {
                case "facil", "f\u00E1cil", "easy" -> EASY;
                case "normal", "medium", "medio" -> NORMAL;
                case "hard", "dificil", "dif\u00EDcil" -> HARD;
                case "elite", "extreme", "extremo" -> ELITE;
                default -> NORMAL;
            };
        }
    }
}
