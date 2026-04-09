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
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.world.block.BlockTypes;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.WorldCreator;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.dungeons.model.DungeonBlueprint;
import walhalla.mmo.dungeons.model.DungeonDefinition;
import walhalla.mmo.dungeons.model.DungeonMode;
import walhalla.mmo.dungeons.model.DungeonSession;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runtime visual instance engine:
 * - allocates isolated slots in a dedicated world
 * - pastes blueprint schematics per session
 * - clears slots when runs end
 */
public class DungeonInstanceManager {

    private static final class PasteResult {
        private final boolean pasted;
        private final Location spawnHint;

        private PasteResult(boolean pasted, Location spawnHint) {
            this.pasted = pasted;
            this.spawnHint = spawnHint;
        }
    }

    private static final class SlotReservation {
        private final int slotIndex;
        private final Location anchor;
        private final int minX;
        private final int maxX;
        private final int minY;
        private final int maxY;
        private final int minZ;
        private final int maxZ;

        private SlotReservation(int slotIndex, Location anchor, int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
            this.slotIndex = slotIndex;
            this.anchor = anchor.clone();
            this.minX = minX;
            this.maxX = maxX;
            this.minY = minY;
            this.maxY = maxY;
            this.minZ = minZ;
            this.maxZ = maxZ;
        }
    }

    private final JavaPlugin plugin;
    private final DungeonBlueprintManager blueprintManager;
    private final Map<UUID, SlotReservation> activeReservations = new ConcurrentHashMap<>();
    private final Set<Integer> occupiedSlots = ConcurrentHashMap.newKeySet();

    private boolean enabled;
    private boolean clearOnClose;
    private boolean clearBeforePaste;
    private boolean ignoreAirWhenPasting;
    private String instanceWorldName;
    private int baseX;
    private int baseY;
    private int baseZ;
    private int slotSize;
    private int slotsPerRow;
    private int maxSlots;
    private int floorMinOffset;
    private int floorMaxOffset;
    private final Map<Integer, String> towerFloorBlueprints = new ConcurrentHashMap<>();

    public DungeonInstanceManager(JavaPlugin plugin, DungeonBlueprintManager blueprintManager) {
        this.plugin = plugin;
        this.blueprintManager = blueprintManager;
    }

    public void reload() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("instances");
        if (section == null) {
            enabled = false;
            plugin.getLogger().warning("Dungeon visual instances disabled: missing config section 'instances'.");
            return;
        }
        enabled = section.getBoolean("enabled", true);
        clearOnClose = section.getBoolean("clear-on-close", false);
        clearBeforePaste = section.getBoolean("clear-before-paste", false);
        ignoreAirWhenPasting = section.getBoolean("paste-ignore-air", false);
        // Default to overworld for smoother teleports with client minimap plugins.
        instanceWorldName = section.getString("world", "world");
        baseX = section.getInt("base-x", 7000);
        baseY = section.getInt("base-y", 70);
        baseZ = section.getInt("base-z", 7000);
        slotSize = Math.max(64, section.getInt("slot-size", 128));
        slotsPerRow = Math.max(1, section.getInt("slots-per-row", 8));
        maxSlots = Math.max(1, section.getInt("max-slots", 32));
        floorMinOffset = Math.max(4, section.getInt("floor-min-offset", 8));
        floorMaxOffset = Math.max(floorMinOffset + 16, section.getInt("floor-max-offset", 80));
        boolean forceClearBeforePaste = section.getBoolean("clear-before-paste-force", false);
        long estimatedClearVolume = (long) slotSize * slotSize * (long) (floorMinOffset + floorMaxOffset + 1);
        if (clearBeforePaste && !forceClearBeforePaste && estimatedClearVolume > 1_500_000L) {
            clearBeforePaste = false;
            plugin.getLogger().warning(
                "instances.clear-before-paste auto-disabled (estimated volume=" + estimatedClearVolume
                    + "). Set instances.clear-before-paste-force=true only if you accept watchdog risk."
            );
        }

        towerFloorBlueprints.clear();
        ConfigurationSection floors = section.getConfigurationSection("tower-floor-blueprints");
        if (floors != null) {
            for (String key : floors.getKeys(false)) {
                try {
                    int floor = Integer.parseInt(key);
                    String blueprintId = floors.getString(key, "").trim().toLowerCase(Locale.ROOT);
                    if (!blueprintId.isBlank()) {
                        towerFloorBlueprints.put(floor, blueprintId);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }

        ensureInstanceWorldLoaded();
    }

    public Location prepareSessionArena(DungeonSession session) {
        if (!enabled || session == null || session.getDef() == null) {
            return null;
        }
        DungeonDefinition def = session.getDef();
        if (!def.getMode().isPortalDriven()) {
            return null;
        }

        World world = ensureInstanceWorldLoaded();
        if (world == null) {
            return null;
        }

        int slotIndex = reserveFreeSlot();
        if (slotIndex < 0) {
            plugin.getLogger().warning("No free dungeon instance slots available (max=" + maxSlots + ").");
            return null;
        }

        SlotReservation reservation = buildReservation(world, slotIndex);
        activeReservations.put(session.getSessionId(), reservation);
        int purgedBeforeStart = purgeSlotEntities(reservation);
        if (purgedBeforeStart > 0) {
            plugin.getLogger().info("Purged " + purgedBeforeStart + " leftover entities in dungeon slot " + reservation.slotIndex + ".");
        }

        if (clearBeforePaste) {
            if (!clearSlot(reservation)) {
                releaseSession(session.getSessionId());
                return null;
            }
        }

        DungeonBlueprint blueprint = resolveBlueprintForSession(session);
        PasteResult pasteResult = pasteBlueprintIfAvailable(blueprint, reservation.anchor);
        if (!pasteResult.pasted) {
            createFallbackPad(reservation.anchor, Math.max(8, Math.min(32, (int) Math.ceil(def.getSessionRadius() / 2.5))));
        }
        if (pasteResult.spawnHint != null) {
            plugin.getLogger().info("Dungeon spawn resolved from blueprint at "
                + pasteResult.spawnHint.getBlockX() + "," + pasteResult.spawnHint.getBlockY() + "," + pasteResult.spawnHint.getBlockZ()
                + " in world " + pasteResult.spawnHint.getWorld().getName());
            return pasteResult.spawnHint;
        }
        Location fallback = resolveSafeSpawn(reservation);
        plugin.getLogger().info("Dungeon spawn resolved from slot fallback at "
            + fallback.getBlockX() + "," + fallback.getBlockY() + "," + fallback.getBlockZ()
            + " in world " + fallback.getWorld().getName());
        return fallback;
    }

    public void advanceTowerFloor(DungeonSession session) {
        if (!enabled || session == null || session.getDef().getMode() != DungeonMode.CITY_TOWER) {
            return;
        }
        SlotReservation reservation = activeReservations.get(session.getSessionId());
        if (reservation == null) {
            return;
        }
        if (clearBeforePaste) {
            clearSlot(reservation);
        }
        DungeonBlueprint floorBlueprint = resolveTowerBlueprint(session.getCurrentWave(), session.getDef().getBlueprintId());
        PasteResult pasteResult = pasteBlueprintIfAvailable(floorBlueprint, reservation.anchor);
        if (!pasteResult.pasted) {
            createFallbackPad(reservation.anchor, 14);
        }
    }

    public void releaseSession(UUID sessionId) {
        if (sessionId == null) {
            return;
        }
        SlotReservation reservation = activeReservations.remove(sessionId);
        if (reservation == null) {
            return;
        }
        purgeSlotEntities(reservation);
        occupiedSlots.remove(reservation.slotIndex);
        if (clearOnClose) {
            clearSlot(reservation);
        }
    }

    public String debugStatus() {
        return "enabled=" + enabled
            + ", world=" + instanceWorldName
            + ", active=" + activeReservations.size()
            + ", occupied=" + occupiedSlots.size()
            + ", maxSlots=" + maxSlots
            + ", clearBeforePaste=" + clearBeforePaste
            + ", clearOnClose=" + clearOnClose;
    }

    private DungeonBlueprint resolveBlueprintForSession(DungeonSession session) {
        DungeonDefinition def = session.getDef();
        if (def.getMode() == DungeonMode.CITY_TOWER) {
            return resolveTowerBlueprint(1, def.getBlueprintId());
        }
        DungeonBlueprint byId = blueprintManager.get(def.getBlueprintId());
        if (byId != null) {
            return byId;
        }
        return blueprintManager.get(def.getMapPresetId());
    }

    private DungeonBlueprint resolveTowerBlueprint(int floor, String fallbackBlueprintId) {
        String explicit = towerFloorBlueprints.get(floor);
        if (explicit != null) {
            DungeonBlueprint mapped = blueprintManager.get(explicit);
            if (mapped != null) {
                return mapped;
            }
        }
        String auto = String.format(Locale.ROOT, "v3_tower_floor_%02d", floor);
        DungeonBlueprint autoMatch = blueprintManager.get(auto);
        if (autoMatch != null) {
            return autoMatch;
        }
        DungeonBlueprint fallback = blueprintManager.get(fallbackBlueprintId);
        if (fallback != null) {
            return fallback;
        }
        return blueprintManager.get("default");
    }

    private int reserveFreeSlot() {
        for (int slot = 0; slot < maxSlots; slot++) {
            if (occupiedSlots.add(slot)) {
                return slot;
            }
        }
        return -1;
    }

    private SlotReservation buildReservation(World world, int slotIndex) {
        int row = slotIndex / slotsPerRow;
        int col = slotIndex % slotsPerRow;
        int slotOriginX = baseX + (col * slotSize);
        int slotOriginZ = baseZ + (row * slotSize);
        int minX = slotOriginX;
        int maxX = slotOriginX + slotSize - 1;
        int minZ = slotOriginZ;
        int maxZ = slotOriginZ + slotSize - 1;
        int minY = Math.max(world.getMinHeight() + 1, baseY - floorMinOffset);
        int maxY = Math.min(world.getMaxHeight() - 1, baseY + floorMaxOffset);
        Location anchor = new Location(
            world,
            slotOriginX + (slotSize / 2.0),
            baseY,
            slotOriginZ + (slotSize / 2.0),
            180.0f,
            0.0f
        );
        return new SlotReservation(slotIndex, anchor, minX, maxX, minY, maxY, minZ, maxZ);
    }

    private PasteResult pasteBlueprintIfAvailable(DungeonBlueprint blueprint, Location anchor) {
        if (blueprint == null || blueprint.schematicPath().isBlank()) {
            return new PasteResult(false, null);
        }
        File file = blueprintManager.resolveBlueprintSchematicFile(blueprint.schematicPath());
        if (!file.exists()) {
            plugin.getLogger().warning("Blueprint schematic not found: " + file.getAbsolutePath());
            return new PasteResult(false, null);
        }
        ClipboardFormat format = ClipboardFormats.findByFile(file);
        if (format == null) {
            plugin.getLogger().warning("Unsupported schematic format: " + file.getName());
            return new PasteResult(false, null);
        }

        try (ClipboardReader reader = format.getReader(new FileInputStream(file))) {
            Clipboard clipboard = reader.read();
            BlockVector3 target = BlockVector3.at(anchor.getBlockX(), anchor.getBlockY(), anchor.getBlockZ());
            try (EditSession editSession = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(anchor.getWorld()))) {
                Operation operation = new ClipboardHolder(clipboard)
                    .createPaste(editSession)
                    .to(target)
                    .ignoreAirBlocks(ignoreAirWhenPasting)
                    .build();
                Operations.complete(operation);
            }
            plugin.getLogger().info("Pasted dungeon blueprint '" + blueprint.id() + "' at "
                + anchor.getBlockX() + "," + anchor.getBlockY() + "," + anchor.getBlockZ());
            Location spawnHint = resolveSpawnFromPastedBlueprint(clipboard, target, anchor);
            return new PasteResult(true, spawnHint);
        } catch (Exception ex) {
            plugin.getLogger().warning("Failed to paste blueprint '" + blueprint.id() + "': " + ex.getMessage());
            return new PasteResult(false, null);
        }
    }

    private Location resolveSpawnFromPastedBlueprint(Clipboard clipboard, BlockVector3 target, Location anchor) {
        if (anchor.getWorld() == null) {
            return null;
        }

        Region region = clipboard.getRegion();
        BlockVector3 origin = clipboard.getOrigin();
        BlockVector3 min = region.getMinimumPoint();
        BlockVector3 max = region.getMaximumPoint();

        int worldMinX = target.getBlockX() + (min.x() - origin.x());
        int worldMaxX = target.getBlockX() + (max.x() - origin.x());
        int worldMinY = target.getBlockY() + (min.y() - origin.y());
        int worldMaxY = target.getBlockY() + (max.y() - origin.y());
        int worldMinZ = target.getBlockZ() + (min.z() - origin.z());
        int worldMaxZ = target.getBlockZ() + (max.z() - origin.z());

        return findSafeSpawnInBounds(
            anchor.getWorld(),
            worldMinX, worldMaxX,
            worldMinY, worldMaxY,
            worldMinZ, worldMaxZ,
            anchor.getYaw(), anchor.getPitch(),
            target.getBlockY()
        );
    }

    private boolean clearSlot(SlotReservation reservation) {
        try (EditSession editSession = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(reservation.anchor.getWorld()))) {
            CuboidRegion region = new CuboidRegion(
                BlockVector3.at(reservation.minX, reservation.minY, reservation.minZ),
                BlockVector3.at(reservation.maxX, reservation.maxY, reservation.maxZ)
            );
            editSession.setBlocks(region, BlockTypes.AIR.getDefaultState());
            return true;
        } catch (Exception ex) {
            plugin.getLogger().warning("Failed to clear instance slot " + reservation.slotIndex + ": " + ex.getMessage());
            return false;
        }
    }

    private void createFallbackPad(Location anchor, int radius) {
        World world = anchor.getWorld();
        if (world == null) {
            return;
        }
        int y = anchor.getBlockY() - 1;
        int centerX = anchor.getBlockX();
        int centerZ = anchor.getBlockZ();
        for (int x = centerX - radius; x <= centerX + radius; x++) {
            for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                int dx = x - centerX;
                int dz = z - centerZ;
                if ((dx * dx) + (dz * dz) > radius * radius) {
                    continue;
                }
                world.getBlockAt(x, y, z).setType(Material.STONE_BRICKS, false);
                world.getBlockAt(x, y + 1, z).setType(Material.AIR, false);
                world.getBlockAt(x, y + 2, z).setType(Material.AIR, false);
            }
        }
    }

    private Location resolveSafeSpawn(SlotReservation reservation) {
        World world = reservation.anchor.getWorld();
        if (world == null) {
            return reservation.anchor.clone().add(0.5, 1.0, 0.5);
        }

        int centerX = reservation.anchor.getBlockX();
        int centerZ = reservation.anchor.getBlockZ();
        int minY = Math.max(reservation.minY, reservation.anchor.getBlockY() - 20);
        int maxY = Math.min(reservation.maxY - 2, reservation.anchor.getBlockY() + 48);
        int maxRadius = Math.max(6, Math.min((slotSize / 2) - 2, 24));

        for (int radius = 0; radius <= maxRadius; radius++) {
            for (int x = centerX - radius; x <= centerX + radius; x++) {
                for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                    if (Math.max(Math.abs(x - centerX), Math.abs(z - centerZ)) != radius) {
                        continue;
                    }
                    if (x <= reservation.minX + 1 || x >= reservation.maxX - 1
                        || z <= reservation.minZ + 1 || z >= reservation.maxZ - 1) {
                        continue;
                    }
                    int topY = Math.min(maxY, world.getHighestBlockYAt(x, z));
                    Location safe = firstSafeInColumn(world, x, z, topY, minY, reservation.anchor.getYaw(), reservation.anchor.getPitch());
                    if (safe != null) {
                        return safe;
                    }
                }
            }
        }

        ensureSpawnPad(world, centerX, reservation.anchor.getBlockY(), centerZ);
        return new Location(
            world,
            centerX + 0.5,
            reservation.anchor.getBlockY() + 1.0,
            centerZ + 0.5,
            reservation.anchor.getYaw(),
            reservation.anchor.getPitch()
        );
    }

    private Location findSafeSpawnInBounds(
        World world,
        int minX,
        int maxX,
        int minY,
        int maxY,
        int minZ,
        int maxZ,
        float yaw,
        float pitch,
        int preferredY
    ) {
        int boundedMinY = Math.max(world.getMinHeight() + 1, minY);
        int boundedMaxY = Math.min(world.getMaxHeight() - 2, maxY);
        if (boundedMaxY < boundedMinY) {
            return null;
        }

        int centerX = (minX + maxX) / 2;
        int centerZ = (minZ + maxZ) / 2;
        int maxRadius = Math.max(Math.abs(maxX - centerX), Math.abs(maxZ - centerZ));
        int clampedPreferredY = Math.max(boundedMinY, Math.min(boundedMaxY, preferredY));

        for (int radius = 0; radius <= maxRadius; radius++) {
            for (int x = centerX - radius; x <= centerX + radius; x++) {
                if (x < minX || x > maxX) continue;
                for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                    if (z < minZ || z > maxZ) continue;
                    if (Math.max(Math.abs(x - centerX), Math.abs(z - centerZ)) != radius) continue;

                    Location preferredRange = firstSafeInColumnAroundPreferred(
                        world, x, z, clampedPreferredY, boundedMinY, boundedMaxY, yaw, pitch
                    );
                    if (preferredRange != null) return preferredRange;

                    Location fullRange = firstSafeInColumn(world, x, z, boundedMaxY, boundedMinY, yaw, pitch);
                    if (fullRange != null) return fullRange;
                }
            }
        }
        return null;
    }

    private Location firstSafeInColumnAroundPreferred(
        World world,
        int x,
        int z,
        int preferredY,
        int minY,
        int maxY,
        float yaw,
        float pitch
    ) {
        int downRange = Math.max(0, preferredY - minY);
        int upRange = Math.max(0, maxY - preferredY);
        int sweep = Math.max(downRange, upRange);

        for (int offset = 0; offset <= sweep; offset++) {
            int yDown = preferredY - offset;
            if (yDown >= minY) {
                Block floor = world.getBlockAt(x, yDown, z);
                if (isSafeFloor(floor)) {
                    Block feet = world.getBlockAt(x, yDown + 1, z);
                    Block head = world.getBlockAt(x, yDown + 2, z);
                    if (isSafeAir(feet) && isSafeAir(head)) {
                        return new Location(world, x + 0.5, yDown + 1.0, z + 0.5, yaw, pitch);
                    }
                }
            }

            if (offset == 0) continue;

            int yUp = preferredY + offset;
            if (yUp <= maxY) {
                Block floor = world.getBlockAt(x, yUp, z);
                if (isSafeFloor(floor)) {
                    Block feet = world.getBlockAt(x, yUp + 1, z);
                    Block head = world.getBlockAt(x, yUp + 2, z);
                    if (isSafeAir(feet) && isSafeAir(head)) {
                        return new Location(world, x + 0.5, yUp + 1.0, z + 0.5, yaw, pitch);
                    }
                }
            }
        }
        return null;
    }

    private Location firstSafeInColumn(World world, int x, int z, int startY, int minY, float yaw, float pitch) {
        for (int y = startY; y >= minY; y--) {
            Block floor = world.getBlockAt(x, y, z);
            if (!isSafeFloor(floor)) {
                continue;
            }
            Block feet = world.getBlockAt(x, y + 1, z);
            Block head = world.getBlockAt(x, y + 2, z);
            if (isSafeAir(feet) && isSafeAir(head)) {
                return new Location(world, x + 0.5, y + 1.0, z + 0.5, yaw, pitch);
            }
        }
        return null;
    }

    private boolean isSafeFloor(Block block) {
        Material type = block.getType();
        if (!type.isSolid()) {
            return false;
        }
        return !block.isLiquid();
    }

    private boolean isSafeAir(Block block) {
        if (block.isLiquid()) {
            return false;
        }
        Material type = block.getType();
        return type.isAir() || block.isPassable();
    }

    private void ensureSpawnPad(World world, int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                world.getBlockAt(x + dx, y, z + dz).setType(Material.STONE_BRICKS, false);
                world.getBlockAt(x + dx, y + 1, z + dz).setType(Material.AIR, false);
                world.getBlockAt(x + dx, y + 2, z + dz).setType(Material.AIR, false);
            }
        }
    }

    private int purgeSlotEntities(SlotReservation reservation) {
        World world = reservation.anchor.getWorld();
        if (world == null) {
            return 0;
        }
        double halfX = (reservation.maxX - reservation.minX + 1) / 2.0;
        double halfZ = (reservation.maxZ - reservation.minZ + 1) / 2.0;
        double halfY = (reservation.maxY - reservation.minY + 1) / 2.0;
        int removed = 0;

        for (Entity entity : new ArrayList<>(world.getNearbyEntities(reservation.anchor, halfX + 1.0, halfY + 1.0, halfZ + 1.0))) {
            if (entity instanceof Player) {
                continue;
            }
            if (!isInsideReservation(entity.getLocation(), reservation)) {
                continue;
            }
            if (entity instanceof LivingEntity living) {
                if (!(living instanceof Monster) && !hasDungeonTag(entity)) {
                    continue;
                }
                living.remove();
                removed++;
                continue;
            }
            if (hasDungeonTag(entity)) {
                entity.remove();
                removed++;
            }
        }
        return removed;
    }

    private boolean isInsideReservation(Location location, SlotReservation reservation) {
        if (location == null || location.getWorld() == null || reservation.anchor.getWorld() == null) {
            return false;
        }
        if (!location.getWorld().getUID().equals(reservation.anchor.getWorld().getUID())) {
            return false;
        }
        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();
        return x >= reservation.minX && x <= reservation.maxX
            && y >= reservation.minY && y <= reservation.maxY
            && z >= reservation.minZ && z <= reservation.maxZ;
    }

    private boolean hasDungeonTag(Entity entity) {
        return entity.getScoreboardTags().contains("walhalla_dungeon_mob")
            || entity.getScoreboardTags().contains("walhalla_dungeon_boss");
    }

    private World ensureInstanceWorldLoaded() {
        if (!enabled) {
            return null;
        }
        World world = Bukkit.getWorld(instanceWorldName);
        if (world != null) {
            configureInstanceWorld(world);
            return world;
        }
        WorldCreator creator = new WorldCreator(instanceWorldName);
        creator.generateStructures(false);
        world = Bukkit.createWorld(creator);
        if (world == null) {
            plugin.getLogger().warning("Could not load instance world '" + instanceWorldName + "'.");
        } else {
            configureInstanceWorld(world);
        }
        return world;
    }

    private void configureInstanceWorld(World world) {
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setStorm(false);
        world.setThundering(false);
        world.setTime(6000L);
    }
}
