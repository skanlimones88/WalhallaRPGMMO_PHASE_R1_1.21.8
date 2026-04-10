package walhalla.mmo.menu;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.configuration.file.YamlConfiguration;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.events.PlayerFirstJoinEvent;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.io.File;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles first-join onboarding prompt and handoff timing.
 */
public class FirstJoinBranchOnboardingListener implements Listener {

    private final JavaPlugin plugin;
    private final Set<UUID> inFlight = ConcurrentHashMap.newKeySet();
    private boolean warnedMissingBetonPackage;

    public FirstJoinBranchOnboardingListener(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFirstJoin(PlayerFirstJoinEvent event) {
        Player player = event.getPlayer();
        if (!inFlight.add(player.getUniqueId())) return; // already scheduled
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            inFlight.remove(player.getUniqueId());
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

            if (isBetonFirstJoinEventReady()) {
                // Full quest path: NPC gives onboarding quest, ends with walhalla onboarding branch.
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    "walhalla onboarding locate " + player.getName());
                player.sendMessage("§6[Walhalla] §fHabla con §eWalhallaGuide §fen spawn para iniciar tu primera misión.");
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    "q event " + player.getName() + " walhalla_core.first_join");
            } else {
                // BetonQuest package not deployed — skip NPC quest, go straight to branch selection.
                plugin.getLogger().info("[Onboarding] BetonQuest not ready; skipping quest for "
                    + player.getName() + " and opening branch selection directly.");
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    "walhalla onboarding branch " + player.getName());
            }
        }, 30L);
    }

    private boolean isBetonFirstJoinEventReady() {
        if (!Bukkit.getPluginManager().isPluginEnabled("BetonQuest")) {
            return false;
        }

        File packageRoot = new File(plugin.getDataFolder().getParentFile(), "BetonQuest/QuestPackages/walhalla_core");
        if (!packageRoot.isDirectory()) {
            warnMissingBetonPackage("QuestPackages/walhalla_core missing");
            return false;
        }

        File events = new File(packageRoot, "events.yml");
        if (!events.isFile()) {
            warnMissingBetonPackage("walhalla_core/events.yml missing");
            return false;
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(events);
        if (!yml.isString("events.first_join")) {
            warnMissingBetonPackage("events.first_join missing in walhalla_core/events.yml");
            return false;
        }

        return true;
    }

    private void warnMissingBetonPackage(String reason) {
        if (warnedMissingBetonPackage) {
            return;
        }
        warnedMissingBetonPackage = true;
        plugin.getLogger().warning("[Onboarding] BetonQuest package not ready (" + reason
            + "). Skipping walhalla_core.first_join event.");
    }
}
