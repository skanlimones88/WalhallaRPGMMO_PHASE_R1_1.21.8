package walhalla.mmo.dungeons;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executor;
import java.util.logging.Level;

/**
 * Phase 1 infrastructure for Type3 template-based runtime worlds.
 * This manager is intentionally additive: legacy Type3 paste flow remains untouched
 * until the runtime switch is enabled in a later phase.
 */
final class Type3TemplateRuntimeManager {

    private static final String CONFIG_ROOT = "type3.templates";
    private static final String DEFAULT_TEMPLATE_ROOT = "templates/type3";
    private static final String DEFAULT_RUN_WORLD_PREFIX = "walhalla_t3_run_";
    private static final int DEFAULT_ORPHAN_TTL_MINUTES = 60;

    private final JavaPlugin plugin;
    private final ConcurrentMap<String, Path> managedRunWorldFolders = new ConcurrentHashMap<>();

    private volatile boolean enabled = false;
    private volatile String templateRootRelative = DEFAULT_TEMPLATE_ROOT;
    private volatile String runWorldPrefix = DEFAULT_RUN_WORLD_PREFIX;
    private volatile int orphanTtlMinutes = DEFAULT_ORPHAN_TTL_MINUTES;

    Type3TemplateRuntimeManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    void reload(FileConfiguration config) {
        enabled = config.getBoolean(CONFIG_ROOT + ".enabled", false);
        templateRootRelative = nonBlank(config.getString(CONFIG_ROOT + ".template-root"), DEFAULT_TEMPLATE_ROOT);
        runWorldPrefix = nonBlank(config.getString(CONFIG_ROOT + ".run-world-prefix"), DEFAULT_RUN_WORLD_PREFIX);
        orphanTtlMinutes = Math.max(5, config.getInt(CONFIG_ROOT + ".orphan-ttl-minutes", DEFAULT_ORPHAN_TTL_MINUTES));

        try {
            Files.createDirectories(getTemplateRootPath());
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "[WalhallaDungeons] Could not create Type3 template root: " + getTemplateRootPath(), ex);
        }

        if (!enabled) {
            plugin.getLogger().info("[WalhallaDungeons] Type3 template runtime is disabled (legacy schematic runtime is active).");
            return;
        }

        plugin.getLogger().info("[WalhallaDungeons] Type3 template runtime enabled. templateRoot="
            + getTemplateRootPath() + ", runPrefix=" + runWorldPrefix + ", orphanTTL=" + orphanTtlMinutes + "m");
        cleanupOrphanRunWorldsAsync();
    }

    void shutdown() {
        managedRunWorldFolders.clear();
    }

    boolean isEnabled() {
        return enabled;
    }

    Path getTemplateRootPath() {
        return plugin.getDataFolder().toPath().resolve(templateRootRelative);
    }

    List<String> listTemplateIds() {
        Path root = getTemplateRootPath();
        if (!Files.isDirectory(root)) {
            return Collections.emptyList();
        }
        List<String> ids = new ArrayList<>();
        try (var stream = Files.list(root)) {
            stream.filter(Files::isDirectory)
                .map(path -> path.getFileName().toString())
                .forEach(ids::add);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "[WalhallaDungeons] Could not list Type3 templates from " + root, ex);
        }
        ids.sort(String::compareToIgnoreCase);
        return ids;
    }

    Path resolveTemplateStageWorld(String templateId, String stageId) {
        if (templateId == null || templateId.isBlank() || stageId == null || stageId.isBlank()) {
            return null;
        }
        return getTemplateRootPath()
            .resolve(templateId)
            .resolve(stageId)
            .resolve("world");
    }

    CompletableFuture<World> createRunWorldFromTemplate(String templateId, String stageId, UUID runId) {
        CompletableFuture<World> future = new CompletableFuture<>();
        if (!enabled) {
            future.completeExceptionally(new IllegalStateException("Type3 template runtime is disabled."));
            return future;
        }
        Path templateWorld = resolveTemplateStageWorld(templateId, stageId);
        if (templateWorld == null || !Files.isDirectory(templateWorld)) {
            future.completeExceptionally(new IllegalArgumentException(
                "Missing Type3 template world folder for " + templateId + "/" + stageId + ": " + templateWorld
            ));
            return future;
        }

        String safeStageId = sanitizeForWorldName(stageId);
        String worldName = runWorldPrefix + shortRunId(runId) + "_s" + safeStageId;
        Path worldTarget = Bukkit.getWorldContainer().toPath().resolve(worldName);

        CompletableFuture
            .runAsync(() -> {
                try {
                    if (Files.exists(worldTarget)) {
                        deleteDirectory(worldTarget);
                    }
                    copyDirectory(templateWorld, worldTarget);
                    managedRunWorldFolders.put(worldName, worldTarget);
                } catch (IOException ex) {
                    throw new RuntimeException(ex);
                }
            }, asyncExecutor())
            .thenCompose(ignored -> runSync(() -> {
                World existing = Bukkit.getWorld(worldName);
                if (existing != null) {
                    return existing;
                }
                World world = Bukkit.createWorld(new WorldCreator(worldName));
                if (world == null) {
                    throw new IllegalStateException("Bukkit.createWorld returned null for " + worldName);
                }
                return world;
            }))
            .whenComplete((world, throwable) -> {
                if (throwable != null) {
                    cleanupRunFolderQuietly(worldName, worldTarget);
                    future.completeExceptionally(unwrap(throwable));
                    return;
                }
                future.complete(world);
            });

        return future;
    }

    CompletableFuture<Void> unloadAndDeleteRunWorld(String worldName) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        if (worldName == null || worldName.isBlank()) {
            future.complete(null);
            return future;
        }
        Path worldFolder = managedRunWorldFolders.getOrDefault(worldName, Bukkit.getWorldContainer().toPath().resolve(worldName));
        runSync(() -> {
            World loaded = Bukkit.getWorld(worldName);
            if (loaded != null) {
                Bukkit.unloadWorld(loaded, false);
            }
            return null;
        }).thenRunAsync(() -> cleanupRunFolderQuietly(worldName, worldFolder), asyncExecutor())
            .whenComplete((ignored, throwable) -> {
                if (throwable != null) {
                    future.completeExceptionally(unwrap(throwable));
                    return;
                }
                future.complete(null);
            });
        return future;
    }

    void cleanupOrphanRunWorldsAsync() {
        if (!enabled) {
            return;
        }
        Set<String> loadedWorlds = new HashSet<>();
        for (World world : Bukkit.getWorlds()) {
            loadedWorlds.add(world.getName());
        }
        Instant cutoff = Instant.now().minus(orphanTtlMinutes, ChronoUnit.MINUTES);

        CompletableFuture.runAsync(() -> {
            Path worldContainer = Bukkit.getWorldContainer().toPath();
            List<Path> candidates = new ArrayList<>();
            try (var stream = Files.list(worldContainer)) {
                stream.filter(Files::isDirectory)
                    .filter(path -> path.getFileName().toString().startsWith(runWorldPrefix))
                    .forEach(candidates::add);
            } catch (IOException ex) {
                plugin.getLogger().log(Level.WARNING, "[WalhallaDungeons] Type3 orphan cleanup: could not list world container.", ex);
                return;
            }

            candidates.sort(Comparator.comparing(path -> path.getFileName().toString()));
            int removed = 0;
            for (Path candidate : candidates) {
                String worldName = candidate.getFileName().toString();
                if (loadedWorlds.contains(worldName)) {
                    continue;
                }
                try {
                    Instant modifiedAt = Files.getLastModifiedTime(candidate).toInstant();
                    if (modifiedAt.isAfter(cutoff)) {
                        continue;
                    }
                    deleteDirectory(candidate);
                    managedRunWorldFolders.remove(worldName);
                    removed++;
                } catch (IOException ex) {
                    plugin.getLogger().log(Level.WARNING, "[WalhallaDungeons] Type3 orphan cleanup failed for " + candidate, ex);
                }
            }

            if (removed > 0) {
                plugin.getLogger().info("[WalhallaDungeons] Type3 orphan cleanup removed " + removed + " stale run worlds.");
            }
        }, asyncExecutor());
    }

    private Executor asyncExecutor() {
        return command -> Bukkit.getScheduler().runTaskAsynchronously(plugin, command);
    }

    private <T> CompletableFuture<T> runSync(java.util.concurrent.Callable<T> task) {
        CompletableFuture<T> future = new CompletableFuture<>();
        Runnable run = () -> {
            try {
                future.complete(task.call());
            } catch (Throwable ex) {
                future.completeExceptionally(ex);
            }
        };
        if (Bukkit.isPrimaryThread()) {
            run.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, run);
        }
        return future;
    }

    private void cleanupRunFolderQuietly(String worldName, Path worldFolder) {
        managedRunWorldFolders.remove(worldName);
        if (worldFolder == null || !Files.exists(worldFolder)) {
            return;
        }
        try {
            deleteDirectory(worldFolder);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "[WalhallaDungeons] Could not delete Type3 run world folder: " + worldFolder, ex);
        }
    }

    private static String shortRunId(UUID runId) {
        String base = runId == null ? UUID.randomUUID().toString() : runId.toString();
        return base.replace("-", "").substring(0, 12);
    }

    private static String sanitizeForWorldName(String input) {
        String normalized = input == null ? "stage" : input.trim().toLowerCase();
        normalized = normalized.replaceAll("[^a-z0-9_\\-]", "_");
        return normalized.isBlank() ? "stage" : normalized;
    }

    private static String nonBlank(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value;
    }

    private static Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && (current instanceof RuntimeException || current instanceof java.util.concurrent.CompletionException)) {
            current = current.getCause();
        }
        return current;
    }

    private static void copyDirectory(Path sourceRoot, Path targetRoot) throws IOException {
        Files.walkFileTree(sourceRoot, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Path relative = sourceRoot.relativize(dir);
                Path targetDir = targetRoot.resolve(relative);
                Files.createDirectories(targetDir);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Path relative = sourceRoot.relativize(file);
                Path targetFile = targetRoot.resolve(relative);
                Files.copy(file, targetFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void deleteDirectory(Path root) throws IOException {
        if (root == null || !Files.exists(root)) {
            return;
        }
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                Files.deleteIfExists(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
