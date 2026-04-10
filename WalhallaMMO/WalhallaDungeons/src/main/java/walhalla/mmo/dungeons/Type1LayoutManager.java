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
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Builds Type 1 contested layouts.
 * - SCHEMATIC: paste a full dungeon map
 * - MODULAR: assemble a run from schematic modules in a folder
 */
final class Type1LayoutManager {

    private static final int SLOT_RADIUS = 104;
    private static final int FLOOR_Y_OFFSET = -2;
    private static final int CEILING_HEIGHT = 8;
    private static final int MODULAR_MAX_MODULE_DIM_FOR_CHAIN = 88;
    private static final int MIN_MODULAR_MODULE_COUNT = 3;
    private static final int MIN_FULL_LAYOUT_DIM = 20;
    private static final int MIN_FULL_LAYOUT_AREA = 800;
    private static final int MAX_FULL_LAYOUT_DIM = (SLOT_RADIUS * 2) - 8;
    private static final int MIN_PRIMARY_SPAWN_SCORE = 52;
    private static final int MIN_FALLBACK_SPAWN_SCORE = 36;
    private static final int MIN_INTERIOR_OPEN_CELLS = 18;
    private static final int MAX_INTERIOR_OPEN_CELLS = 56;

    private final JavaPlugin plugin;
    private final List<LayoutOption> options = new ArrayList<>();

    Type1LayoutManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    void reload(FileConfiguration config) {
        options.clear();

        List<Map<?, ?>> rows = config.getMapList("type1.layouts");
        for (Map<?, ?> row : rows) {
            String id = value(row.get("id"), "").trim();
            if (id.isBlank()) {
                continue;
            }
            String displayName = value(row.get("display-name"), id).trim();
            String modeRaw = value(row.get("mode"), "schematic").trim().toLowerCase(Locale.ROOT);
            int weight = intValue(row.get("weight"), 1);
            String schematic = value(row.get("schematic"), "").trim();
            String folder = value(row.get("folder"), "").trim();

            LayoutMode mode = "modular".equals(modeRaw) ? LayoutMode.MODULAR : LayoutMode.SCHEMATIC;
            addOptionIfAvailable(new LayoutOption(id, displayName, mode, Math.max(1, weight), schematic, folder));
        }

        if (options.isEmpty()) {
            addOptionIfAvailable(new LayoutOption(
                "map2_dungeon_cave", "Dungeon Cave", LayoutMode.SCHEMATIC, 1,
                "blueprints/type1/map2_dungeon_cave.schem", ""
            ));
            addOptionIfAvailable(new LayoutOption(
                "map5_modular_catacomb", "Modular Catacomb Labyrinth", LayoutMode.MODULAR, 1,
                "", "blueprints/type1/map5_modular"
            ));
            addOptionIfAvailable(new LayoutOption(
                "map6_ender_cave", "Ender Cave", LayoutMode.SCHEMATIC, 1,
                "blueprints/type1/map6_ender_cave.schem", ""
            ));
        }
    }

    private void addOptionIfAvailable(LayoutOption option) {
        if (option == null) {
            return;
        }
        if (option.mode == LayoutMode.SCHEMATIC) {
            File schem = resolveFile(option.schematicPath);
            if (schem == null || !schem.isFile()) {
                plugin.getLogger().warning("[WalhallaDungeons] Type1 schematic option skipped (file missing): "
                    + option.id + " -> " + option.schematicPath);
                return;
            }
        } else {
            File folder = resolveFile(option.modularFolder);
            if (folder == null || !folder.isDirectory()) {
                plugin.getLogger().warning("[WalhallaDungeons] Type1 modular option skipped (folder missing): "
                    + option.id + " -> " + option.modularFolder);
                return;
            }
        }
        options.add(option);
    }


    PreparedLayout prepareLayout(World world, int centerX, int centerY, int centerZ) {
        if (world == null) {
            return null;
        }
        List<LayoutOption> candidates = weightedShuffle();
        if (candidates.isEmpty()) {
            return generateProceduralLabyrinth(world, centerX, centerY, centerZ, "type1_fallback", "Type1 Procedural");
        }

        for (LayoutOption selected : candidates) {
            plugin.getLogger().info("[WalhallaDungeons] Type1 layout selected: " + selected.id + " (" + selected.mode + ")");
            PreparedLayout built = selected.mode == LayoutMode.SCHEMATIC
                ? buildFromSingleSchematic(world, centerX, centerY, centerZ, selected)
                : buildModularFromFolder(world, centerX, centerY, centerZ, selected);
            if (built != null) {
                return built;
            }
            plugin.getLogger().warning("[WalhallaDungeons] Type1 layout candidate failed: " + selected.id);
        }

        plugin.getLogger().warning("[WalhallaDungeons] All Type1 layout candidates failed. Falling back to procedural cave.");
        return generateProceduralLabyrinth(world, centerX, centerY, centerZ, "type1_fallback", "Type1 Procedural");
    }

    private PreparedLayout buildFromSingleSchematic(World world, int centerX, int centerY, int centerZ, LayoutOption option) {
        File schem = resolveFile(option.schematicPath);
        if (schem == null || !schem.isFile()) {
            plugin.getLogger().warning("[WalhallaDungeons] Missing schematic for " + option.id + ": " + option.schematicPath);
            return null;
        }

        ModuleClip module = loadModule(schem);
        if (module == null) {
            return null;
        }
        return buildFromModuleClip(world, centerX, centerY, centerZ, option.id, option.displayName, module);
    }

    private PreparedLayout buildModularFromFolder(World world, int centerX, int centerY, int centerZ, LayoutOption option) {
        File folder = resolveFile(option.modularFolder);
        if (folder == null || !folder.isDirectory()) {
            plugin.getLogger().warning("[WalhallaDungeons] Modular folder not found for " + option.id + ": " + option.modularFolder);
            return null;
        }

        File[] files = folder.listFiles(f -> {
            if (!f.isFile()) return false;
            String n = f.getName().toLowerCase(Locale.ROOT);
            return n.endsWith(".schem") || n.endsWith(".schematic");
        });
        if (files == null || files.length == 0) {
            plugin.getLogger().warning("[WalhallaDungeons] Modular folder is empty for " + option.id + ": " + folder.getAbsolutePath());
            return null;
        }

        List<ModuleClip> modules = new ArrayList<>();
        for (File file : files) {
            ModuleClip module = loadModule(file);
            if (module != null) {
                modules.add(module);
            }
        }
        if (modules.isEmpty()) {
            return null;
        }

        int maxDim = modules.stream().mapToInt(m -> Math.max(m.width, m.length)).max().orElse(32);

        // A "modular" set with too few modules or oversized chunks becomes repetitive/flat.
        // In that case we still try to use one of the modules as full layout
        // before falling back to procedural generation.
        if (modules.size() < MIN_MODULAR_MODULE_COUNT || maxDim > MODULAR_MAX_MODULE_DIM_FOR_CHAIN) {
            plugin.getLogger().warning("[WalhallaDungeons] Modular layout '" + option.id
                + "' has low modular variety (" + modules.size()
                + " module(s), maxDim=" + maxDim
                + "). Trying single-module full layout mode.");

            List<ModuleClip> shuffled = new ArrayList<>(modules);
            Collections.shuffle(shuffled);
            for (ModuleClip module : shuffled) {
                PreparedLayout asFullLayout = buildFromModuleClip(
                    world,
                    centerX,
                    centerY,
                    centerZ,
                    option.id + "_single",
                    option.displayName,
                    module
                );
                if (asFullLayout != null) {
                    return asFullLayout;
                }
            }

            plugin.getLogger().warning("[WalhallaDungeons] Single-module mode failed for '" + option.id
                + "'. Using procedural labyrinth fallback.");
            return generateProceduralLabyrinth(
                world,
                centerX,
                centerY,
                centerZ,
                option.id + "_procedural",
                option.displayName + " Procedural"
            );
        }

        // True modular chain: each run generates a different route.
        int step = Math.max(24, maxDim + 10);
        int halfCells = Math.max(2, Math.min(4, (SLOT_RADIUS - 12) / Math.max(1, step)));
        int segments = ThreadLocalRandom.current().nextInt(5, 9);
        int maxHeight = modules.stream().mapToInt(m -> m.height).max().orElse(26);
        clearVolume(world, centerX, centerY, centerZ, SLOT_RADIUS, 16, Math.min(96, maxHeight + 26));

        List<GridNode> nodes = new ArrayList<>();
        Set<String> occupied = new HashSet<>();
        int gx = 0;
        int gz = 0;
        nodes.add(new GridNode(gx, gz));
        occupied.add(key(gx, gz));

        for (int i = 0; i < segments; i++) {
            int[] move = pickNextMove(gx, gz, halfCells, occupied);
            if (move == null) {
                break;
            }
            gx += move[0];
            gz += move[1];
            nodes.add(new GridNode(gx, gz));
            occupied.add(key(gx, gz));
        }

        for (GridNode node : nodes) {
            ModuleClip module = modules.get(ThreadLocalRandom.current().nextInt(modules.size()));
            int px = centerX + (node.x * step);
            int pz = centerZ + (node.z * step);
            pasteCentered(world, module.clipboard, px, centerY, pz);
        }
        for (int i = 1; i < nodes.size(); i++) {
            GridNode a = nodes.get(i - 1);
            GridNode b = nodes.get(i);
            carveCorridor(
                world,
                centerX + (a.x * step),
                centerY + FLOOR_Y_OFFSET,
                centerZ + (a.z * step),
                centerX + (b.x * step),
                centerZ + (b.z * step)
            );
        }

        int minOpenCells = minInteriorOpenCells(maxDim, maxDim);
        SpawnChoice spawnChoice = findBestInteriorSpawn(world, centerX, centerY, centerZ, SLOT_RADIUS - 8, minOpenCells);
        Location entry = spawnChoice != null
            ? spawnChoice.location
            : findFallbackInteriorSpawn(world, centerX, centerY, centerZ, 46, minOpenCells);
        if (entry == null) {
            plugin.getLogger().warning("[WalhallaDungeons] Could not resolve a playable interior entry for " + option.id);
            return null;
        }
        double spawnRadius = spawnChoice != null
            ? spawnChoice.recommendedSpawnRadius
            : Math.max(30.0, Math.min(92.0, (halfCells + 1) * step * 0.55));
        return new PreparedLayout(option.id, option.displayName, entry, spawnRadius);
    }

    private PreparedLayout buildFromModuleClip(
        World world,
        int centerX,
        int centerY,
        int centerZ,
        String layoutId,
        String displayName,
        ModuleClip module
    ) {
        if (!isUsableFullLayout(module, layoutId)) {
            return null;
        }

        clearForModule(world, centerX, centerY, centerZ, module, 18, 26);
        if (!pasteCentered(world, module.clipboard, centerX, centerY, centerZ)) {
            return null;
        }

        int minOpenCells = minInteriorOpenCells(module.width, module.length);
        SpawnChoice spawnChoice = findBestInteriorSpawn(world, centerX, centerY, centerZ, SLOT_RADIUS - 8, minOpenCells);
        Location entry = spawnChoice != null ? spawnChoice.location : null;
        if (entry == null) {
            entry = findFallbackInteriorSpawn(world, centerX, centerY, centerZ, 42, minOpenCells);
        }
        if (entry == null) {
            plugin.getLogger().warning("[WalhallaDungeons] Could not resolve a playable interior entry for " + layoutId);
            return null;
        }

        double spawnRadius = spawnChoice != null
            ? spawnChoice.recommendedSpawnRadius
            : Math.max(26.0, Math.min(90.0, Math.max(module.width, module.length) * 0.42));
        return new PreparedLayout(layoutId, displayName, entry, spawnRadius);
    }


    private ModuleClip loadModule(File file) {
        try {
            ClipboardFormat format = ClipboardFormats.findByFile(file);
            if (format == null) {
                plugin.getLogger().warning("[WalhallaDungeons] Unsupported schematic format: " + file.getName());
                return null;
            }
            Clipboard clipboard;
            try (ClipboardReader reader = format.getReader(new FileInputStream(file))) {
                clipboard = reader.read();
            }
            BlockVector3 min = clipboard.getRegion().getMinimumPoint();
            BlockVector3 max = clipboard.getRegion().getMaximumPoint();
            int width = max.getBlockX() - min.getBlockX() + 1;
            int height = max.getBlockY() - min.getBlockY() + 1;
            int length = max.getBlockZ() - min.getBlockZ() + 1;
            return new ModuleClip(clipboard, width, length, height);
        } catch (Throwable throwable) {
            plugin.getLogger().warning("[WalhallaDungeons] Failed loading schematic '" + file.getName() + "': " + throwable.getMessage());
            return null;
        }
    }

    private boolean pasteCentered(World world, Clipboard clipboard, int centerX, int centerY, int centerZ) {
        try {
            BlockVector3 min = clipboard.getRegion().getMinimumPoint();
            BlockVector3 max = clipboard.getRegion().getMaximumPoint();
            int width = max.getBlockX() - min.getBlockX() + 1;
            int length = max.getBlockZ() - min.getBlockZ() + 1;

            int pasteX = centerX - (width / 2) - min.getBlockX();
            int pasteY = (centerY + FLOOR_Y_OFFSET + 1) - min.getBlockY();
            int pasteZ = centerZ - (length / 2) - min.getBlockZ();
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
        } catch (Throwable throwable) {
            plugin.getLogger().warning("[WalhallaDungeons] Paste failed: " + throwable.getMessage());
            return false;
        }
    }

    private int[] pickNextMove(int x, int z, int halfCells, Set<String> occupied) {
        int[][] dirs = new int[][]{
            {1, 0}, {-1, 0}, {0, 1}, {0, -1}
        };
        for (int i = 0; i < dirs.length; i++) {
            int j = ThreadLocalRandom.current().nextInt(i, dirs.length);
            int[] tmp = dirs[i];
            dirs[i] = dirs[j];
            dirs[j] = tmp;
        }
        for (int[] dir : dirs) {
            int nx = x + dir[0];
            int nz = z + dir[1];
            if (Math.abs(nx) > halfCells || Math.abs(nz) > halfCells) {
                continue;
            }
            if (occupied.contains(key(nx, nz))) {
                continue;
            }
            return dir;
        }
        return null;
    }

    private String key(int x, int z) {
        return x + ":" + z;
    }

    private LayoutOption pickRandom() {
        List<LayoutOption> list = weightedShuffle();
        return list.isEmpty() ? null : list.get(0);
    }

    private PreparedLayout generateProceduralLabyrinth(
        World world,
        int centerX,
        int centerY,
        int centerZ,
        String layoutId,
        String displayName
    ) {
        int floorY = centerY + FLOOR_Y_OFFSET;
        int carvedMinY = floorY + 1;
        int carvedMaxY = floorY + CEILING_HEIGHT;
        int radius = 72;

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int x = centerX + dx;
                int z = centerZ + dz;
                world.getBlockAt(x, floorY - 2, z).setType(Material.DEEPSLATE_BRICKS, false);
                world.getBlockAt(x, floorY - 1, z).setType(Material.DEEPSLATE_TILES, false);
                for (int y = carvedMinY; y <= carvedMaxY; y++) {
                    world.getBlockAt(x, y, z).setType(Material.STONE, false);
                }
            }
        }

        int grid = 13;
        int cellSize = 10;
        int originX = centerX - (grid / 2) * cellSize;
        int originZ = centerZ - (grid / 2) * cellSize;
        boolean[][] visited = new boolean[grid][grid];

        int cx = grid / 2;
        int cz = grid / 2;
        int farX = cx;
        int farZ = cz;
        int farDist = 0;

        for (int step = 0; step < 42; step++) {
            visited[cx][cz] = true;
            int roomRadius = ThreadLocalRandom.current().nextInt(2, 4);
            carveRoom(world, originX + cx * cellSize, floorY, originZ + cz * cellSize, roomRadius);

            int[] dir = randomDirection();
            int nx = cx + dir[0];
            int nz = cz + dir[1];
            if (nx < 1 || nz < 1 || nx >= grid - 1 || nz >= grid - 1) {
                continue;
            }

            carveCorridor(
                world,
                originX + cx * cellSize,
                floorY,
                originZ + cz * cellSize,
                originX + nx * cellSize,
                originZ + nz * cellSize
            );
            cx = nx;
            cz = nz;
            int dist = Math.abs(cx - grid / 2) + Math.abs(cz - grid / 2);
            if (dist > farDist) {
                farDist = dist;
                farX = cx;
                farZ = cz;
            }
        }

        for (int branch = 0; branch < 20; branch++) {
            int bx = ThreadLocalRandom.current().nextInt(1, grid - 1);
            int bz = ThreadLocalRandom.current().nextInt(1, grid - 1);
            if (!visited[bx][bz]) {
                continue;
            }
            int[] dir = randomDirection();
            int nx = bx + dir[0];
            int nz = bz + dir[1];
            if (nx < 1 || nz < 1 || nx >= grid - 1 || nz >= grid - 1) {
                continue;
            }
            carveCorridor(
                world,
                originX + bx * cellSize,
                floorY,
                originZ + bz * cellSize,
                originX + nx * cellSize,
                originZ + nz * cellSize
            );
            carveRoom(world, originX + nx * cellSize, floorY, originZ + nz * cellSize, ThreadLocalRandom.current().nextInt(2, 5));
        }

        carveRoom(world, originX + farX * cellSize, floorY, originZ + farZ * cellSize, 6);
        world.getBlockAt(originX + farX * cellSize, floorY, originZ + farZ * cellSize).setType(Material.CHISELED_DEEPSLATE, false);
        world.getBlockAt(originX + farX * cellSize, floorY + 1, originZ + farZ * cellSize).setType(Material.SOUL_LANTERN, false);

        carveRoom(world, centerX, floorY, centerZ, 5);
        Location entry = ensureEntryChamber(world, centerX, centerY, centerZ);
        return new PreparedLayout(layoutId, displayName, entry, 50.0);
    }

    private void carveRoom(World world, int cx, int floorY, int cz, int radius) {
        int minY = floorY + 1;
        int maxY = floorY + 5;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if ((dx * dx) + (dz * dz) > radius * radius) {
                    continue;
                }
                int x = cx + dx;
                int z = cz + dz;
                world.getBlockAt(x, floorY, z).setType(randomFloor(), false);
                for (int y = minY; y <= maxY; y++) {
                    world.getBlockAt(x, y, z).setType(Material.AIR, false);
                }
            }
        }
    }

    private void carveCorridor(World world, int x1, int floorY, int z1, int x2, int z2) {
        int x = x1;
        int z = z1;
        while (x != x2 || z != z2) {
            if (x != x2) {
                x += Integer.compare(x2, x);
            } else if (z != z2) {
                z += Integer.compare(z2, z);
            }
            carveCorridorCell(world, x, floorY, z);
        }
        carveCorridorCell(world, x2, floorY, z2);
    }

    private void carveCorridorCell(World world, int cx, int floorY, int cz) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int x = cx + dx;
                int z = cz + dz;
                world.getBlockAt(x, floorY, z).setType(randomFloor(), false);
                for (int y = floorY + 1; y <= floorY + 4; y++) {
                    world.getBlockAt(x, y, z).setType(Material.AIR, false);
                }
            }
        }
    }

    private Material randomFloor() {
        Material[] floor = {
            Material.COBBLED_DEEPSLATE,
            Material.DEEPSLATE_TILES,
            Material.POLISHED_DEEPSLATE,
            Material.STONE_BRICKS
        };
        return floor[ThreadLocalRandom.current().nextInt(floor.length)];
    }

    private int[] randomDirection() {
        return switch (ThreadLocalRandom.current().nextInt(4)) {
            case 0 -> new int[]{1, 0};
            case 1 -> new int[]{-1, 0};
            case 2 -> new int[]{0, 1};
            default -> new int[]{0, -1};
        };
    }

    private void clearVolume(World world, int centerX, int centerY, int centerZ, int radius, int below, int above) {
        int minY = Math.max(world.getMinHeight(), centerY - below);
        int maxY = Math.min(world.getMaxHeight() - 1, centerY + above);
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int x = centerX + dx;
                int z = centerZ + dz;
                for (int y = minY; y <= maxY; y++) {
                    world.getBlockAt(x, y, z).setType(Material.AIR, false);
                }
            }
        }
    }

    private void clearForModule(World world, int centerX, int centerY, int centerZ, ModuleClip module, int extraRadius, int extraHeight) {
        int radiusX = Math.min(SLOT_RADIUS, Math.max(24, (module.width / 2) + extraRadius));
        int radiusZ = Math.min(SLOT_RADIUS, Math.max(24, (module.length / 2) + extraRadius));
        int radius = Math.max(radiusX, radiusZ);
        int above = Math.min(120, Math.max(36, module.height + extraHeight));
        clearVolume(world, centerX, centerY, centerZ, radius, 18, above);
    }

    private void baseFloor(World world, int centerX, int floorY, int centerZ, int radius, Material material) {
        int y = Math.max(world.getMinHeight() + 1, floorY);
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                world.getBlockAt(centerX + dx, y, centerZ + dz).setType(material, false);
                world.getBlockAt(centerX + dx, y - 1, centerZ + dz).setType(Material.DEEPSLATE_BRICKS, false);
            }
        }
    }

    private void baseFloorRect(World world, int centerX, int floorY, int centerZ, int halfX, int halfZ, Material material) {
        int y = Math.max(world.getMinHeight() + 1, floorY);
        for (int dx = -halfX; dx <= halfX; dx++) {
            for (int dz = -halfZ; dz <= halfZ; dz++) {
                world.getBlockAt(centerX + dx, y, centerZ + dz).setType(material, false);
                world.getBlockAt(centerX + dx, y - 1, centerZ + dz).setType(Material.DEEPSLATE_BRICKS, false);
            }
        }
    }

    private Location ensureEntryChamber(World world, int centerX, int centerY, int centerZ) {
        int floorY = centerY + FLOOR_Y_OFFSET;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int x = centerX + dx;
                int z = centerZ + dz;
                boolean boundary = Math.abs(dx) == 3 || Math.abs(dz) == 3;
                world.getBlockAt(x, floorY, z).setType(Material.POLISHED_DEEPSLATE, false);
                for (int y = floorY + 1; y <= floorY + 3; y++) {
                    world.getBlockAt(x, y, z).setType(boundary ? Material.DEEPSLATE_BRICKS : Material.AIR, false);
                }
                world.getBlockAt(x, floorY + 4, z).setType(Material.DEEPSLATE_TILES, false);
            }
        }
        // Keep one doorway so players do not get trapped by fallback chamber.
        for (int x = centerX - 1; x <= centerX + 1; x++) {
            world.getBlockAt(x, floorY + 1, centerZ + 3).setType(Material.AIR, false);
            world.getBlockAt(x, floorY + 2, centerZ + 3).setType(Material.AIR, false);
        }
        return new Location(world, centerX + 0.5, floorY + 1.0, centerZ + 0.5, 180f, 0f);
    }

    private List<LayoutOption> weightedShuffle() {
        if (options.isEmpty()) {
            return List.of();
        }
        List<LayoutOption> pool = new ArrayList<>();
        for (LayoutOption option : options) {
            int weight = Math.max(1, option.weight);
            for (int i = 0; i < weight; i++) {
                pool.add(option);
            }
        }
        Collections.shuffle(pool);
        List<LayoutOption> ordered = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (LayoutOption option : pool) {
            if (seen.add(option.id)) {
                ordered.add(option);
            }
        }
        return ordered;
    }

    private boolean isUsableFullLayout(ModuleClip module, String id) {
        if (module == null) {
            return false;
        }
        int width = module.width;
        int length = module.length;
        int area = width * length;
        if (width > MAX_FULL_LAYOUT_DIM || length > MAX_FULL_LAYOUT_DIM) {
            plugin.getLogger().warning("[WalhallaDungeons] Layout rejected for " + id
                + " (too large for slot): " + width + "x" + length);
            return false;
        }
        if (Math.min(width, length) < MIN_FULL_LAYOUT_DIM || area < MIN_FULL_LAYOUT_AREA) {
            plugin.getLogger().warning("[WalhallaDungeons] Layout rejected for " + id
                + " (too small/non-playable): " + width + "x" + length + ", area=" + area);
            return false;
        }
        return true;
    }

    private int minInteriorOpenCells(int width, int length) {
        int minDim = Math.max(8, Math.min(width, length));
        int target = minDim + 6;
        return Math.max(MIN_INTERIOR_OPEN_CELLS, Math.min(MAX_INTERIOR_OPEN_CELLS, target));
    }

    private Location findFallbackInteriorSpawn(
        World world,
        int centerX,
        int centerY,
        int centerZ,
        int maxRadius,
        int minOpenCells
    ) {
        int baseY = centerY + FLOOR_Y_OFFSET + 1;
        Location best = null;
        int bestScore = Integer.MIN_VALUE;
        for (int radius = 0; radius <= maxRadius; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (radius > 0 && Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
                        continue;
                    }
                    int x = centerX + dx;
                    int z = centerZ + dz;
                    for (int y = baseY - 6; y <= baseY + 18; y++) {
                        Location candidate = new Location(world, x + 0.5, y, z + 0.5, 180f, 0f);
                        int score = scoreInteriorCandidate(candidate, centerX, centerZ, minOpenCells);
                        if (score > bestScore) {
                            best = candidate;
                            bestScore = score;
                        }
                    }
                }
            }
        }
        return bestScore >= MIN_FALLBACK_SPAWN_SCORE ? best : null;
    }

    private Location findSafeStanding(World world, int centerX, int centerY, int centerZ, int maxRadius) {
        int startY = centerY + FLOOR_Y_OFFSET + 1;
        for (int radius = 0; radius <= maxRadius; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (radius > 0 && Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
                        continue;
                    }
                    int x = centerX + dx;
                    int z = centerZ + dz;
                    Location candidate = new Location(world, x + 0.5, startY, z + 0.5, 180f, 0f);
                    if (isSafe(candidate)) {
                        return candidate;
                    }
                }
            }
        }
        return null;
    }

    private SpawnChoice findBestInteriorSpawn(
        World world,
        int centerX,
        int centerY,
        int centerZ,
        int maxRadius,
        int minOpenCells
    ) {
        Location best = null;
        int bestScore = Integer.MIN_VALUE;
        double bestDistSq = 0.0;

        int baseY = centerY + FLOOR_Y_OFFSET + 1;
        for (int radius = 0; radius <= maxRadius; radius += 2) {
            for (int dx = -radius; dx <= radius; dx += 2) {
                for (int dz = -radius; dz <= radius; dz += 2) {
                    if (radius > 0 && Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
                        continue;
                    }
                    int x = centerX + dx;
                    int z = centerZ + dz;
                    for (int y = baseY - 6; y <= baseY + 18; y++) {
                        Location candidate = new Location(world, x + 0.5, y, z + 0.5, 180f, 0f);
                        int score = scoreInteriorCandidate(candidate, centerX, centerZ, minOpenCells);
                        if (score > bestScore) {
                            best = candidate;
                            bestScore = score;
                            bestDistSq = (dx * dx) + (dz * dz);
                        }
                    }
                }
            }
        }

        if (best == null || bestScore < MIN_PRIMARY_SPAWN_SCORE) {
            return null;
        }

        double recRadius = Math.max(24.0, Math.min(86.0, Math.sqrt(bestDistSq) + 30.0));
        return new SpawnChoice(best, recRadius);
    }

    private int scoreInteriorCandidate(Location candidate, int centerX, int centerZ, int minOpenCells) {
        if (!isSafe(candidate)) {
            return Integer.MIN_VALUE;
        }
        int roof = roofDistance(candidate, 14);
        if (roof < 3 || roof > 14) {
            return Integer.MIN_VALUE;
        }

        int sideCover = sideCoverScore(candidate);
        if (sideCover < 1 || sideCover > 6) {
            return Integer.MIN_VALUE;
        }

        int openAdj = adjacentWalkableCount(candidate);
        if (openAdj < 4) {
            return Integer.MIN_VALUE;
        }
        int openDirs = openDirections(candidate, 2);
        if (openDirs < 2) {
            return Integer.MIN_VALUE;
        }
        int nearbyOpen = walkableAreaScore(candidate, 5);
        if (nearbyOpen < minOpenCells) {
            return Integer.MIN_VALUE;
        }
        int nearbyTight = walkableAreaScore(candidate, 3);
        if (nearbyTight < 10) {
            return Integer.MIN_VALUE;
        }
        int reach = corridorReach(candidate, 5);

        int score = 0;
        score += openAdj * 6;
        score += openDirs * 10;
        score += reach * 2;
        score += nearbyOpen * 2;
        score += nearbyTight * 3;
        score += (10 - Math.abs(roof - 6)) * 3;
        score += (6 - Math.abs(sideCover - 4)) * 3;

        int dx = candidate.getBlockX() - centerX;
        int dz = candidate.getBlockZ() - centerZ;
        score -= (int) (Math.sqrt((dx * dx) + (dz * dz)) / 3.5);
        return score;
    }

    private int walkableAreaScore(Location candidate, int radius) {
        World world = candidate.getWorld();
        if (world == null) {
            return 0;
        }
        int x = candidate.getBlockX();
        int y = candidate.getBlockY();
        int z = candidate.getBlockZ();
        int open = 0;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if ((dx * dx) + (dz * dz) > radius * radius) {
                    continue;
                }
                if (isSafeAtNearbyHeight(world, x + dx, y, z + dz, 1)) {
                    open++;
                }
            }
        }
        return open;
    }

    private boolean isSafeAtNearbyHeight(World world, int x, int y, int z, int verticalRange) {
        for (int dy = 0; dy <= verticalRange; dy++) {
            int up = y + dy;
            if (isSafeBlock(world, x, up, z)) {
                return true;
            }
            if (dy > 0) {
                int down = y - dy;
                if (isSafeBlock(world, x, down, z)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isSafeBlock(World world, int x, int y, int z) {
        if (world == null) {
            return false;
        }
        if (y <= world.getMinHeight() || y >= world.getMaxHeight() - 1) {
            return false;
        }
        return world.getBlockAt(x, y - 1, z).getType().isSolid()
            && world.getBlockAt(x, y, z).isPassable()
            && world.getBlockAt(x, y + 1, z).isPassable();
    }


    private int roofDistance(Location candidate, int max) {
        if (candidate == null || candidate.getWorld() == null) {
            return -1;
        }
        World world = candidate.getWorld();
        int x = candidate.getBlockX();
        int z = candidate.getBlockZ();
        int y = candidate.getBlockY();
        for (int dy = 2; dy <= max; dy++) {
            if (!world.getBlockAt(x, y + dy, z).isPassable()) {
                return dy;
            }
        }
        return -1;
    }

    private int sideCoverScore(Location candidate) {
        World world = candidate.getWorld();
        if (world == null) {
            return 0;
        }
        int x = candidate.getBlockX();
        int y = candidate.getBlockY();
        int z = candidate.getBlockZ();
        int[][] dirs = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
        };
        int score = 0;
        for (int[] dir : dirs) {
            int x2 = x + (dir[0] * 2);
            int z2 = z + (dir[1] * 2);
            boolean covered = !world.getBlockAt(x2, y, z2).isPassable()
                || !world.getBlockAt(x2, y + 1, z2).isPassable();
            if (covered) {
                score++;
            }
        }
        return score;
    }

    private int adjacentWalkableCount(Location candidate) {
        World world = candidate.getWorld();
        if (world == null) {
            return 0;
        }
        int x = candidate.getBlockX();
        int y = candidate.getBlockY();
        int z = candidate.getBlockZ();
        int[][] dirs = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
        };
        int open = 0;
        for (int[] dir : dirs) {
            Location probe = new Location(world, x + dir[0] + 0.5, y, z + dir[1] + 0.5, candidate.getYaw(), candidate.getPitch());
            if (isSafe(probe)) {
                open++;
            }
        }
        return open;
    }

    private int openDirections(Location candidate, int minSteps) {
        World world = candidate.getWorld();
        if (world == null) {
            return 0;
        }
        int[][] dirs = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1}
        };
        int count = 0;
        for (int[] dir : dirs) {
            int steps = contiguousSafeSteps(candidate, dir[0], dir[1], minSteps);
            if (steps >= minSteps) {
                count++;
            }
        }
        return count;
    }

    private int corridorReach(Location candidate, int maxSteps) {
        int[][] dirs = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1}
        };
        int score = 0;
        for (int[] dir : dirs) {
            score += contiguousSafeSteps(candidate, dir[0], dir[1], maxSteps);
        }
        return score;
    }

    private int contiguousSafeSteps(Location origin, int dx, int dz, int maxSteps) {
        World world = origin.getWorld();
        if (world == null) {
            return 0;
        }
        int x = origin.getBlockX();
        int y = origin.getBlockY();
        int z = origin.getBlockZ();
        int steps = 0;
        for (int i = 1; i <= maxSteps; i++) {
            Location probe = new Location(world, x + (dx * i) + 0.5, y, z + (dz * i) + 0.5, origin.getYaw(), origin.getPitch());
            if (!isSafe(probe)) {
                break;
            }
            steps++;
        }
        return steps;
    }

    private boolean isSafe(Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }
        return isSafeBlock(
            location.getWorld(),
            location.getBlockX(),
            location.getBlockY(),
            location.getBlockZ()
        );
    }

    private File resolveFile(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            return null;
        }
        File configured = new File(relativePath);
        if (configured.isAbsolute()) {
            return configured;
        }
        return new File(plugin.getDataFolder(), relativePath);
    }

    private String value(Object raw, String fallback) {
        return raw == null ? fallback : String.valueOf(raw);
    }

    private int intValue(Object raw, int fallback) {
        if (raw == null) return fallback;
        try {
            return Integer.parseInt(String.valueOf(raw));
        } catch (Exception ignored) {
            return fallback;
        }
    }

    record PreparedLayout(String layoutId, String layoutDisplayName, Location entry, double spawnRadius) {}

    private record LayoutOption(
        String id,
        String displayName,
        LayoutMode mode,
        int weight,
        String schematicPath,
        String modularFolder
    ) {}

    private record ModuleClip(Clipboard clipboard, int width, int length, int height) {}

    private record GridNode(int x, int z) {}

    private record SpawnChoice(Location location, double recommendedSpawnRadius) {}

    private enum LayoutMode {
        SCHEMATIC,
        MODULAR
    }
}
