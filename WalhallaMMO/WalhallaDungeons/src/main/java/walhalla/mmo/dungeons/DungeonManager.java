package walhalla.mmo.dungeons;

import walhalla.mmo.dungeons.model.*;
import walhalla.mmo.core.integration.IntegrationBus;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.concurrent.ThreadLocalRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Central manager for dungeon definitions and active sessions.
 * Definitions are loaded from config.yml.
 */
public class DungeonManager {

    /** dungeonId → DungeonDefinition */
    private final Map<String, DungeonDefinition> definitions = new LinkedHashMap<>();
    /** sessionId → DungeonSession */
    private final Map<UUID, DungeonSession> activeSessions = new ConcurrentHashMap<>();
    /** playerUUID → sessionId (reverse lookup) */
    private final Map<UUID, UUID> playerSession = new ConcurrentHashMap<>();
    /** spawned encounter mob UUID → sessionId */
    private final Map<UUID, UUID> encounterMobSession = new ConcurrentHashMap<>();

    private final TokenManager tokenManager;
    private final walhalla.mmo.party.PartyManager partyManager;
    private final JavaPlugin plugin;

    private static final record DefaultEntry(double x, double y, double z, float yaw, float pitch) {}

    public DungeonManager(TokenManager tokenManager, walhalla.mmo.party.PartyManager partyManager) {
        this.tokenManager = tokenManager;
        this.partyManager = partyManager;
        this.plugin = null;
    }

    /**
     * Compatibility constructor used by the newer dungeon plugin wiring that also
     * passes blueprint/instance managers.
     */
    public DungeonManager(
        JavaPlugin plugin,
        TokenManager tokenManager,
        DungeonBlueprintManager blueprintManager,
        DungeonInstanceManager instanceManager,
        walhalla.mmo.party.PartyManager partyManager
    ) {
        this.tokenManager = tokenManager;
        this.partyManager = partyManager;
        this.plugin = plugin;
    }

    // ── Config loading ────────────────────────────────────────────────────────

    public void loadDefinitions(FileConfiguration config) {
        definitions.clear();
        ConfigurationSection sec = config.getConfigurationSection("dungeons");
        if (sec == null) {
            // Default built-in definitions
            registerDefault();
            return;
        }
        for (String id : sec.getKeys(false)) {
            ConfigurationSection d = sec.getConfigurationSection(id);
            if (d == null) continue;
            String displayName = d.getString("display-name", id);
            String typeName    = d.getString("type", "CONTESTED").toUpperCase();
            String worldName   = d.getString("world", "world");
            DungeonType type;
            try { type = DungeonType.valueOf(typeName); } catch (Exception e) { type = DungeonType.CONTESTED; }

            DefaultEntry fallback = defaultEntry(type);
            ConfigurationSection entry = d.getConfigurationSection("entry");
            double entryX = entry != null ? entry.getDouble("x", fallback.x()) : fallback.x();
            double entryY = entry != null ? entry.getDouble("y", fallback.y()) : fallback.y();
            double entryZ = entry != null ? entry.getDouble("z", fallback.z()) : fallback.z();
            float entryYaw = entry != null ? (float) entry.getDouble("yaw", fallback.yaw()) : fallback.yaw();
            float entryPitch = entry != null ? (float) entry.getDouble("pitch", fallback.pitch()) : fallback.pitch();
            List<DungeonMobSpawn> encounterMobs = parseEncounterMobs(d, type);

            definitions.put(id, new DungeonDefinition(
                id, displayName, type, worldName, entryX, entryY, entryZ, entryYaw, entryPitch, encounterMobs));
        }
        if (definitions.isEmpty()) registerDefault();
    }

    private void registerDefault() {
        putDefault("dungeon_contested_1", "The Hollow Crypt", DungeonType.CONTESTED);
        putDefault("dungeon_dangerous_1", "Ironwood Fortress", DungeonType.DANGEROUS);
        putDefault("dungeon_black_1", "Abyss of Shadows", DungeonType.BLACK);
        putDefault("dungeon_corrupted_1", "The Corrupted Spire", DungeonType.CORRUPTED);
    }

    private void putDefault(String id, String displayName, DungeonType type) {
        DefaultEntry entry = defaultEntry(type);
        List<DungeonMobSpawn> encounterMobs = defaultEncounter(type);
        definitions.put(id, new DungeonDefinition(
            id, displayName, type, "world", entry.x(), entry.y(), entry.z(), entry.yaw(), entry.pitch(), encounterMobs));
    }

    private DefaultEntry defaultEntry(DungeonType type) {
        return switch (type) {
            case CONTESTED -> new DefaultEntry(1500.5, 80.0, 1500.5, 180f, 0f);
            case DANGEROUS -> new DefaultEntry(1700.5, 82.0, 1700.5, 180f, 0f);
            case BLACK -> new DefaultEntry(1900.5, 84.0, 1900.5, 180f, 0f);
            case CORRUPTED -> new DefaultEntry(2100.5, 86.0, 2100.5, 180f, 0f);
        };
    }

    private List<DungeonMobSpawn> parseEncounterMobs(ConfigurationSection dungeonSection, DungeonType type) {
        ConfigurationSection encounterSection = dungeonSection.getConfigurationSection("encounter");
        if (encounterSection == null) return defaultEncounter(type);

        List<Map<?, ?>> rows = encounterSection.getMapList("mobs");
        List<DungeonMobSpawn> spawns = new ArrayList<>();
        for (Map<?, ?> row : rows) {
            Object typeObj = row.get("type");
            Object countObj = row.get("count");
            if (typeObj == null || countObj == null) continue;

            EntityType entityType;
            try {
                entityType = EntityType.valueOf(String.valueOf(typeObj).toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                continue;
            }
            if (entityType.getEntityClass() == null || !LivingEntity.class.isAssignableFrom(entityType.getEntityClass())) {
                continue;
            }

            int count;
            try {
                count = Integer.parseInt(String.valueOf(countObj));
            } catch (NumberFormatException ignored) {
                continue;
            }
            if (count <= 0) continue;
            spawns.add(new DungeonMobSpawn(entityType, count));
        }
        return spawns.isEmpty() ? defaultEncounter(type) : List.copyOf(spawns);
    }

    private List<DungeonMobSpawn> defaultEncounter(DungeonType type) {
        return switch (type) {
            case CONTESTED -> List.of(
                new DungeonMobSpawn(EntityType.HUSK, 6),
                new DungeonMobSpawn(EntityType.SPIDER, 3)
            );
            case DANGEROUS -> List.of(
                new DungeonMobSpawn(EntityType.HUSK, 8),
                new DungeonMobSpawn(EntityType.CAVE_SPIDER, 6),
                new DungeonMobSpawn(EntityType.PILLAGER, 4)
            );
            case BLACK -> List.of(
                new DungeonMobSpawn(EntityType.WITHER_SKELETON, 8),
                new DungeonMobSpawn(EntityType.BLAZE, 6),
                new DungeonMobSpawn(EntityType.VINDICATOR, 4)
            );
            case CORRUPTED -> List.of(
                new DungeonMobSpawn(EntityType.WITHER_SKELETON, 10),
                new DungeonMobSpawn(EntityType.BLAZE, 8),
                new DungeonMobSpawn(EntityType.EVOKER, 3)
            );
        };
    }

    // ── Queries ───────────────────────────────────────────────────────────────

    public DungeonDefinition getDefinition(String id) { return definitions.get(id); }
    public Collection<DungeonDefinition> getAllDefinitions() { return Collections.unmodifiableCollection(definitions.values()); }

    public List<DungeonDefinition> getDefinitionsByType(DungeonType type) {
        return definitions.values().stream()
            .filter(d -> d.getType() == type)
            .collect(Collectors.toList());
    }

    public DungeonSession getSessionOf(UUID playerUuid) {
        UUID sid = playerSession.get(playerUuid);
        return sid == null ? null : activeSessions.get(sid);
    }

    public boolean isInDungeon(UUID playerUuid) { return playerSession.containsKey(playerUuid); }

    public boolean isPartyIntegrationEnabled() { return partyManager != null; }

    public PartyRange getEffectivePartyRange(DungeonDefinition definition) {
        if (definition == null) {
            return new PartyRange(1, 4);
        }
        int min = Math.max(1, definition.getMinPlayers());
        int max = Math.max(min, definition.getMaxPlayers());
        return new PartyRange(min, max);
    }

    public String randomDungeonIdForTier(DungeonType type) {
        List<DungeonDefinition> defs = getDefinitionsByType(type);
        if (defs.isEmpty()) return null;
        return defs.get(ThreadLocalRandom.current().nextInt(defs.size())).getId();
    }

    /** Resolves dungeon party members from WalhallaParty as source-of-truth when available. */
    public List<Player> resolvePartyMembers(Player initiator) {
        if (partyManager == null) return List.of(initiator);

        List<Player> onlineMembers = new ArrayList<>();
        for (UUID memberId : partyManager.getPartyMembers(initiator.getUniqueId())) {
            Player online = Bukkit.getPlayer(memberId);
            if (online != null && online.isOnline()) {
                onlineMembers.add(online);
            }
        }

        if (onlineMembers.stream().noneMatch(player -> player.getUniqueId().equals(initiator.getUniqueId()))) {
            onlineMembers.add(initiator);
        }
        return onlineMembers;
    }

    // ── Session lifecycle ─────────────────────────────────────────────────────

    public enum StartResult {
        OK,
        DUNGEON_NOT_FOUND,
        WORLD_NOT_FOUND,
        ALREADY_IN_DUNGEON,
        NOT_ENOUGH_PLAYERS,
        TOO_MANY_PLAYERS,
        NO_KEY,
        INSTANCE_UNAVAILABLE
    }

    public record PartyRange(int minPlayers, int maxPlayers) {}

    /**
     * Start a dungeon run.
     * The initiating player must hold a valid key; all listed players join.
     */
    public StartResult startSession(Player initiator, String dungeonId, List<Player> party) {
        return startSession(initiator, dungeonId, party, false);
    }

    /**
     * Start a dungeon run with optional key requirement bypass (admin/testing flow).
     */
    public StartResult startSession(Player initiator, String dungeonId, List<Player> party, boolean bypassKeyRequirement) {
        DungeonDefinition def = definitions.get(dungeonId);
        if (def == null) return StartResult.DUNGEON_NOT_FOUND;
        World world = Bukkit.getWorld(def.getWorldName());
        if (world == null) return StartResult.WORLD_NOT_FOUND;
        PartyRange range = getEffectivePartyRange(def);
        if (party.size() < range.minPlayers()) return StartResult.NOT_ENOUGH_PLAYERS;
        if (party.size() > range.maxPlayers()) return StartResult.TOO_MANY_PLAYERS;
        for (Player member : party) {
            if (isInDungeon(member.getUniqueId())) return StartResult.ALREADY_IN_DUNGEON;
        }

        // Consume key from initiator's inventory unless an admin bypass is active.
        if (!bypassKeyRequirement && !consumeKey(initiator, dungeonId)) return StartResult.NO_KEY;

        List<UUID> uuids = party.stream().map(Player::getUniqueId).toList();
        DungeonSession session = new DungeonSession(def, uuids);
        for (Player member : party) {
            session.setReturnLocation(member.getUniqueId(), member.getLocation());
        }
        activeSessions.put(session.getSessionId(), session);
        uuids.forEach(uuid -> playerSession.put(uuid, session.getSessionId()));
        teleportPartyToDungeon(session, world, party);
        spawnEncounter(session, world, party);
        return StartResult.OK;
    }

    /** Mark session as cleared, reward players, and close. */
    public void completeSession(UUID sessionId) {
        DungeonSession session = activeSessions.get(sessionId);
        if (session == null || session.isCompleted()) return;
        session.markCompleted();
        tokenManager.rewardClear(session);
        long gloriaReward = switch (session.getDef().getType()) {
            case BLACK, CORRUPTED -> 40L;
            case DANGEROUS        -> 20L;
            default               -> 0L;
        };
        for (UUID playerUuid : session.getPlayers()) {
            IntegrationBus.fireQuestProgress(
                playerUuid,
                "COMPLETE_DUNGEON",
                session.getDef().getId(),
                1
            );
        }
        for (UUID playerUuid : session.getPlayers()) {
            IntegrationBus.fireDailyObjectiveIncrement(playerUuid, "DUNGEON", 1);
            if (gloriaReward > 0) {
                IntegrationBus.fireGloriaAward(playerUuid, gloriaReward,
                    "dungeon_" + session.getDef().getType().name().toLowerCase());
            }
        }
        teleportPlayersToReturn(session);
        closeSession(sessionId);
    }

    public void forceTowerExit(UUID sessionId) {
        DungeonSession session = activeSessions.get(sessionId);
        if (session == null) return;
        teleportPlayersToReturn(session);
        closeSession(sessionId);
    }

    public void failTowerSession(UUID sessionId, String reason) {
        DungeonSession session = activeSessions.get(sessionId);
        if (session == null) return;
        for (UUID playerUuid : session.getPlayers()) {
            Player online = Bukkit.getPlayer(playerUuid);
            if (online != null) {
                online.sendMessage("§cDungeon failed: " + reason);
            }
        }
        teleportPlayersToReturn(session);
        closeSession(sessionId);
    }

    public boolean decideTower(UUID leaderUuid, boolean continueRun) {
        DungeonSession session = getSessionOf(leaderUuid);
        if (session == null || session.isCompleted()) return false;
        if (session.getDef().getMode() != DungeonMode.CITY_TOWER) return false;
        if (!leaderUuid.equals(session.getLeader())) return false;
        if (!session.isWaitingTowerDecision()) return false;

        session.setWaitingTowerDecision(false);
        if (!continueRun) {
            forceTowerExit(session.getSessionId());
            return true;
        }

        session.nextWave();
        World world = Bukkit.getWorld(session.getDef().getWorldName());
        if (world != null) {
            List<Player> party = session.getPlayers().stream()
                .map(Bukkit::getPlayer)
                .filter(Objects::nonNull)
                .toList();
            spawnEncounter(session, world, party);
            return true;
        }
        return false;
    }

    public boolean isTowerDecisionPendingForLeader(UUID playerUuid) {
        DungeonSession session = getSessionOf(playerUuid);
        if (session == null || session.isCompleted()) return false;
        return session.getDef().getMode() == DungeonMode.CITY_TOWER
            && session.isWaitingTowerDecision()
            && playerUuid.equals(session.getLeader());
    }

    public void tickActiveSessions() {
        for (DungeonSession session : new ArrayList<>(activeSessions.values())) {
            for (UUID playerUuid : new ArrayList<>(session.getPlayers())) {
                Player online = Bukkit.getPlayer(playerUuid);
                if (online == null || !online.isOnline()) {
                    removePlayerFromSession(playerUuid);
                }
            }
        }
    }

    public boolean isTrackedDungeonMob(UUID entityId) {
        return encounterMobSession.containsKey(entityId);
    }

    public boolean isBuildLocked(UUID playerUuid) {
        DungeonSession session = getSessionOf(playerUuid);
        if (session == null || session.isCompleted()) return false;
        return session.getDef().isIndestructibleMap();
    }

    public boolean isIndestructibleDungeonLocation(Location location) {
        if (location == null || location.getWorld() == null) return false;
        for (DungeonSession session : activeSessions.values()) {
            if (session.isCompleted()) continue;
            if (!session.getDef().isIndestructibleMap()) continue;
            World world = Bukkit.getWorld(session.getDef().getWorldName());
            if (world == null || !world.getUID().equals(location.getWorld().getUID())) continue;
            Location entry = resolveEntryLocation(session.getDef(), world);
            double radius = Math.max(8.0, session.getDef().getSessionRadius());
            if (entry.distanceSquared(location) <= (radius * radius)) {
                return true;
            }
        }
        return false;
    }

    public int adminCleanupSessions() {
        int closed = activeSessions.size();
        for (UUID sessionId : new ArrayList<>(activeSessions.keySet())) {
            closeSession(sessionId);
        }
        return closed;
    }

    public int adminPurgeTaggedDungeonMobs() {
        int purged = 0;
        for (UUID mobId : new ArrayList<>(encounterMobSession.keySet())) {
            var entity = Bukkit.getEntity(mobId);
            if (entity instanceof LivingEntity living && !living.isDead()) {
                living.remove();
                purged++;
            }
            encounterMobSession.remove(mobId);
        }
        return purged;
    }

    public void removePlayerFromSession(UUID playerUuid) {
        UUID sid = playerSession.remove(playerUuid);
        if (sid == null) return;
        DungeonSession session = activeSessions.get(sid);
        if (session == null) return;
        session.removePlayer(playerUuid);
        if (session.isEmpty()) closeSession(sid);
    }

    public void handleEncounterMobDeath(LivingEntity entity) {
        UUID sessionId = encounterMobSession.remove(entity.getUniqueId());
        if (sessionId == null) return;

        DungeonSession session = activeSessions.get(sessionId);
        if (session == null || session.isCompleted()) return;
        session.removeEncounterMob(entity.getUniqueId());

        int remaining = session.getRemainingEncounterMobs();
        if (remaining > 0) {
            notifySessionProgress(session, remaining);
            return;
        }

        for (UUID playerUuid : session.getPlayers()) {
            Player online = Bukkit.getPlayer(playerUuid);
            if (online != null) {
                online.sendMessage("§aDungeon cleared! Returning to your previous location...");
            }
        }
        completeSession(sessionId);
    }

    private void closeSession(UUID sessionId) {
        DungeonSession session = activeSessions.remove(sessionId);
        if (session != null) {
            cleanupEncounterMobs(session);
            session.getPlayers().forEach(playerSession::remove);
        }
    }

    private void teleportPartyToDungeon(DungeonSession session, World world, List<Player> party) {
        Location entry = resolveEntryLocation(session.getDef(), world);
        if (!entry.getChunk().isLoaded()) entry.getChunk().load();

        for (int i = 0; i < party.size(); i++) {
            Player member = party.get(i);
            double angle = (Math.PI * 2.0 * i) / Math.max(1, party.size());
            double radius = party.size() <= 1 ? 0.0 : 1.5;
            Location target = entry.clone().add(Math.cos(angle) * radius, 0.0, Math.sin(angle) * radius);
            member.sendTitle("§6¡Dungeon!", "§eSiendo teletransportado...", 5, 30, 5);
            member.sendMessage("§e[Dungeon] §fSiendo teletransportado al dungeon por el líder de tu party.");
            member.teleport(target);
        }
    }

    private void spawnEncounter(DungeonSession session, World world, List<Player> party) {
        Location center = resolveEntryLocation(session.getDef(), world);
        List<DungeonMobSpawn> encounter = session.getDef().getEncounterMobs();
        if (encounter.isEmpty()) {
            for (Player player : party) {
                player.sendMessage("§cNo encounter configured for this dungeon. Use /dungeon complete for now.");
            }
            return;
        }

        for (DungeonMobSpawn spawn : encounter) {
            for (int i = 0; i < spawn.count(); i++) {
                Location spawnLocation = randomSpawnLocation(world, center);
                LivingEntity mob;
                try {
                    mob = (LivingEntity) world.spawnEntity(spawnLocation, spawn.type());
                } catch (Exception ex) {
                    continue;
                }
                mob.setCustomName("§c[Dungeon] §f" + toDisplayName(spawn.type()));
                mob.setRemoveWhenFarAway(false);
                session.addEncounterMob(mob.getUniqueId());
                encounterMobSession.put(mob.getUniqueId(), session.getSessionId());
            }
        }

        int total = session.getRemainingEncounterMobs();
        for (Player player : party) {
            player.sendMessage("§6Dungeon Objective: §fDefeat all enemies §7(" + total + " total)");
        }
    }

    private Location randomSpawnLocation(World world, Location center) {
        double angle = ThreadLocalRandom.current().nextDouble(0.0, Math.PI * 2.0);
        double radius = ThreadLocalRandom.current().nextDouble(4.0, 9.0);
        int x = (int) Math.floor(center.getX() + Math.cos(angle) * radius);
        int z = (int) Math.floor(center.getZ() + Math.sin(angle) * radius);
        int y = world.getHighestBlockYAt(x, z) + 1;
        int minSafeY = world.getMinHeight() + 1;
        if (y <= minSafeY) y = Math.max(minSafeY, center.getBlockY());
        return new Location(world, x + 0.5, y, z + 0.5, center.getYaw(), center.getPitch());
    }

    private void notifySessionProgress(DungeonSession session, int remaining) {
        if (remaining > 3 && remaining % 5 != 0) return;
        for (UUID playerUuid : session.getPlayers()) {
            Player online = Bukkit.getPlayer(playerUuid);
            if (online != null) {
                online.sendMessage("§7Dungeon mobs remaining: §c" + remaining);
            }
        }
    }

    private void cleanupEncounterMobs(DungeonSession session) {
        for (UUID mobId : new ArrayList<>(session.getEncounterMobs())) {
            encounterMobSession.remove(mobId);
            var entity = Bukkit.getEntity(mobId);
            if (entity instanceof LivingEntity living && !living.isDead()) {
                living.remove();
            }
            session.removeEncounterMob(mobId);
        }
    }

    private String toDisplayName(EntityType type) {
        String raw = type.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        String[] parts = raw.split(" ");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    private Location resolveEntryLocation(DungeonDefinition def, World world) {
        Location configured = def.createEntryLocation(world);
        int minSafeY = world.getMinHeight() + 1;
        if (configured.getY() <= minSafeY) {
            int safeY = world.getHighestBlockYAt(configured.getBlockX(), configured.getBlockZ()) + 1;
            configured.setY(Math.max(safeY, minSafeY));
        }
        return configured;
    }

    private void teleportPlayersToReturn(DungeonSession session) {
        for (UUID playerUuid : session.getPlayers()) {
            Player online = Bukkit.getPlayer(playerUuid);
            if (online == null) continue;

            Location returnLocation = session.getReturnLocation(playerUuid);
            if (returnLocation == null || returnLocation.getWorld() == null) continue;
            online.teleport(returnLocation);
        }
    }

    // ── Key consumption ───────────────────────────────────────────────────────

    public boolean hasKey(Player player, String dungeonId) {
        return findKeySlot(player, dungeonId) >= 0;
    }

    private boolean consumeKey(Player player, String dungeonId) {
        int slot = findKeySlot(player, dungeonId);
        if (slot < 0) return false;

        var inv = player.getInventory();
        var item = inv.getItem(slot);
        if (item == null) return false;
        item.setAmount(item.getAmount() - 1);
        if (item.getAmount() <= 0) inv.setItem(slot, null);
        return true;
    }

    private int findKeySlot(Player player, String dungeonId) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            var item = inv.getItem(i);
            if (DungeonKey.isKey(item) && dungeonId.equals(DungeonKey.getDungeonId(item))) {
                return i;
            }
        }
        return -1;
    }
}
