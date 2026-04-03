package walhalla.mmo.menu;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps onboarding players guided toward WalhallaGuide and branch selection.
 */
public class OnboardingAssistListener implements Listener {

    private final JavaPlugin plugin;
    private final Map<UUID, BukkitTask> tasks = new ConcurrentHashMap<>();

    public OnboardingAssistListener(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        start(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        stop(event.getPlayer().getUniqueId());
    }

    private void start(Player player) {
        stop(player.getUniqueId());
        BukkitTask task = plugin.getServer().getScheduler().runTaskTimer(plugin, new Runnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    stop(player.getUniqueId());
                    return;
                }

                PlayerProfile profile;
                try {
                    profile = WalhallaAPI.get().getPlayerData().get(player);
                } catch (IllegalStateException ignored) {
                    return;
                }
                if (profile == null) return;
                if (profile.hasBranchesSelected()) {
                    stop(player.getUniqueId());
                    return;
                }

                if (profile.isOnboardingComplete()) {
                    player.sendActionBar(Component.text("§6[Walhalla] §fElige tus §e4 ramas §fcon §e/branch"));
                    ticks++;
                    if (ticks % 4 == 0) {
                        player.sendMessage("§6[Walhalla] §fCompleta la configuración final con §e/branch§f.");
                    }
                    return;
                }

                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    "walhalla onboarding track " + player.getName());
                ticks++;
                if (ticks % 4 == 0) {
                    player.sendMessage("§6[Walhalla] §fSi te perdiste, usa §e/guide §fpara volver al WalhallaGuide.");
                }
            }
        }, 80L, 20L * 15);
        tasks.put(player.getUniqueId(), task);
    }

    private void stop(UUID uuid) {
        BukkitTask task = tasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }
}
