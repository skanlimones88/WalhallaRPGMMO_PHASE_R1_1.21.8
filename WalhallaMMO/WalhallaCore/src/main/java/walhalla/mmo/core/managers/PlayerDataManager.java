package walhalla.mmo.core.managers;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.PendingPayoutProvider;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.persistence.DatabaseManager;

import java.sql.SQLException;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

public class PlayerDataManager {

    private final JavaPlugin plugin;
    private final DatabaseManager db;
    private final Logger log;

    private final Map<UUID, PlayerProfile> cache = new ConcurrentHashMap<>();

    private BukkitTask flushTask;
    private static final long FLUSH_INTERVAL_TICKS = 20L * 60 * 5; // 5 minutes

    public PlayerDataManager(JavaPlugin plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        this.log = plugin.getLogger();
    }

    public void startAutoFlush() {
        flushTask = plugin.getServer().getScheduler().runTaskTimerAsynchronously(
            plugin,
            this::flushDirty,
            FLUSH_INTERVAL_TICKS,
            FLUSH_INTERVAL_TICKS
        );
    }

    public void stopAutoFlush() {
        if (flushTask != null) {
            flushTask.cancel();
            flushTask = null;
        }
    }

    // ── Load / Unload ─────────────────────────────────────────────────────────

    /** Load a player's profile asynchronously on join. */
    public void loadAsync(Player player) {
        UUID uuid = player.getUniqueId();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                PlayerProfile profile = db.loadProfile(uuid, player.getName());
                cache.put(uuid, profile);
                long pendingPayout = 0L;
                PendingPayoutProvider payoutProvider = WalhallaAPI.get().getPendingPayoutProvider();
                if (payoutProvider != null) {
                    try {
                        pendingPayout = payoutProvider.claimPendingPayouts(uuid);
                    } catch (Exception e) {
                        log.warning("[WalhallaMarket] Failed to claim pending payouts for " + uuid + ": " + e.getMessage());
                    }
                }
                final long claimedPayout = pendingPayout;
                if (claimedPayout > 0) {
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        Player online = plugin.getServer().getPlayer(uuid);
                        if (online != null && online.isOnline()) {
                            WalhallaAPI.get().getEconomy().addCoins(online, claimedPayout);
                            profile.markDirty();
                            log.info("[WalhallaMarket] Credited pending payout of "
                                + claimedPayout + " WCOIN to " + online.getName());
                        } else {
                            profile.depositWcoin(claimedPayout);
                            profile.markDirty();
                        }
                    });
                }
                if (profile.isFirstJoin()) {
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        Player p = plugin.getServer().getPlayer(uuid);
                        if (p == null || !p.isOnline()) return;
                        p.sendTitle(
                            "§6§lBienvenido a Walhalla",
                            "§7Lee la guía para empezar.",
                            20, 80, 20);
                        p.sendMessage("§6[Walhalla] §f¡Bienvenido, §a" + p.getName() + "§f! Recibes §6100 WCOIN §fde bienvenida.");
                        p.sendMessage("§7Usa §e/menu §7para elegir tus 4 ramas (selección permanente) y desbloquear habilidades.");
                        p.sendMessage("§7Si no encuentras al guía inicial, usa §e/guide §7para localizarlo.");
                        // Give and auto-open the welcome guide
                        ItemStack guide = walhalla.mmo.core.WelcomeBook.create();
                        p.getInventory().addItem(guide);
                        // Fire first-join event so other plugins (e.g. WalhallaMenu) can react
                        plugin.getServer().getPluginManager().callEvent(
                            new walhalla.mmo.core.api.events.PlayerFirstJoinEvent(p));
                        // Small delay then open book
                        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                            if (p.isOnline()) walhalla.mmo.core.WelcomeBook.openFor(p);
                        }, 20L);
                    });
                } else if (!profile.hasBranchesSelected() && !profile.isOnboardingComplete()) {
                    // Returning player who never finished onboarding (e.g. joined before system was ready).
                    // Re-fire PlayerFirstJoinEvent so the onboarding flow triggers again.
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        Player p = plugin.getServer().getPlayer(uuid);
                        if (p == null || !p.isOnline()) return;
                        plugin.getServer().getPluginManager().callEvent(
                            new walhalla.mmo.core.api.events.PlayerFirstJoinEvent(p));
                    });
                }
            } catch (SQLException e) {
                log.severe("[WalhallaCore] Failed to load profile for " + player.getName() + ": " + e.getMessage());
            }
        });
    }

    /**
     * Loads a profile without requiring the player to be online.
     * Useful for admin tools and integrations that operate on offline users.
     */
    public CompletableFuture<PlayerProfile> loadOfflineAsync(UUID uuid, String nameHint) {
        CompletableFuture<PlayerProfile> future = new CompletableFuture<>();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                PlayerProfile cached = cache.get(uuid);
                if (cached != null) {
                    future.complete(cached);
                    return;
                }
                String resolvedName = resolveOfflineName(uuid, nameHint);
                PlayerProfile profile = db.loadProfile(uuid, resolvedName);
                future.complete(profile);
            } catch (SQLException e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    public CompletableFuture<PlayerProfile> loadOfflineAsync(UUID uuid) {
        return loadOfflineAsync(uuid, null);
    }

    /**
     * Persists a profile without requiring it to be present in the online cache.
     */
    public CompletableFuture<Void> saveOfflineAsync(PlayerProfile profile) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                db.saveProfile(profile);
                future.complete(null);
            } catch (SQLException e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    /** Save and remove a player's profile on quit. */
    public void saveAndUnload(UUID uuid) {
        PlayerProfile profile = cache.remove(uuid);
        if (profile == null) return;

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                db.saveProfile(profile);
            } catch (SQLException e) {
                log.severe("[WalhallaCore] Failed to save profile for " + uuid + ": " + e.getMessage());
            }
        });
    }

    /** Flush all dirty profiles to DB (called by timer and on shutdown). */
    public void flushDirty() {
        for (PlayerProfile profile : cache.values()) {
            if (profile.isDirty()) {
                try {
                    db.saveProfile(profile);
                } catch (SQLException e) {
                    log.severe("[WalhallaCore] Flush failed for " + profile.getUuid() + ": " + e.getMessage());
                }
            }
        }
    }

    /** Save all profiles synchronously on shutdown. */
    public void saveAll() {
        stopAutoFlush();
        for (PlayerProfile profile : cache.values()) {
            try {
                db.saveProfile(profile);
            } catch (SQLException e) {
                log.severe("[WalhallaCore] saveAll failed for " + profile.getUuid() + ": " + e.getMessage());
            }
        }
        cache.clear();
    }

    // ── Access ────────────────────────────────────────────────────────────────

    public PlayerProfile get(UUID uuid) {
        return cache.get(uuid);
    }

    public PlayerProfile get(Player player) {
        return cache.get(player.getUniqueId());
    }

    public boolean isLoaded(UUID uuid) {
        return cache.containsKey(uuid);
    }

    public Collection<PlayerProfile> getAll() {
        return cache.values();
    }

    private String resolveOfflineName(UUID uuid, String nameHint) {
        if (nameHint != null && !nameHint.isBlank()) {
            return nameHint;
        }
        var offline = plugin.getServer().getOfflinePlayer(uuid);
        String name = offline.getName();
        return (name == null || name.isBlank()) ? uuid.toString() : name;
    }
}
