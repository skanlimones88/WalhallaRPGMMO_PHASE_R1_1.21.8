package walhalla.mmo.menu;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.events.PlayerFirstJoinEvent;
import walhalla.mmo.core.api.player.PlayerProfile;

/**
 * Handles first-join onboarding prompt and handoff timing.
 */
public class FirstJoinBranchOnboardingListener implements Listener {

    private final JavaPlugin plugin;

    public FirstJoinBranchOnboardingListener(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFirstJoin(PlayerFirstJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
            if (profile == null || profile.hasBranchesSelected()) {
                return;
            }

            if (profile.isOnboardingComplete()) {
                player.sendMessage("§6[Walhalla] §fÚltimo paso: elige tus §e4 ramas§f para comenzar.");
                BranchSelectionListener.openBranchGui(player);
                return;
            }

            Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                "walhalla onboarding locate " + player.getName());
            player.sendMessage("§6[Walhalla] §fHabla con §eWalhallaGuide §fen spawn para iniciar tu primera misión.");
            if (Bukkit.getPluginManager().isPluginEnabled("BetonQuest")) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    "q event " + player.getName() + " walhalla_core.first_join");
            }
        }, 30L);
    }
}
