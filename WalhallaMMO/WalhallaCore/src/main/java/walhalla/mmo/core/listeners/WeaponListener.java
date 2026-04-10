package walhalla.mmo.core.listeners;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.integration.IntegrationBus;
import walhalla.mmo.core.managers.WeaponPathManager;

public class WeaponListener implements Listener {

    private static final int AFFINITY_PER_HIT = 1;
    private static final int BAR_WIDTH = 20;

    private final WeaponPathManager weaponPathManager;

    public WeaponListener(WeaponPathManager weaponPathManager) {
        this.weaponPathManager = weaponPathManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) return;

        String weaponKey = weaponPathManager.getWeaponKey(player.getInventory().getItemInMainHand());
        if (weaponKey == null) return;

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null || !profile.hasBranchesSelected()) return;

        int tierBefore = weaponPathManager.getAffinityTier(profile, weaponKey);
        weaponPathManager.grantAffinity(player, weaponKey, AFFINITY_PER_HIT);
        int tierAfter = weaponPathManager.getAffinityTier(profile, weaponKey);

        if (tierAfter > tierBefore) {
            String skillUnlocked = switch (tierAfter) {
                case 1 -> "Skill 2 unlocked [F]";
                case 2 -> "Skill 3 unlocked [Sneak+Click]";
                case 3 -> "Ultimate unlocked [Shift+F]";
                case 4 -> "Max tier reached";
                default -> "Tier " + tierAfter + " reached";
            };
            player.sendMessage("§6[Walhalla] §e" + weaponKey
                + " §7-> §6Tier " + tierAfter + " §7- " + skillUnlocked);

            IntegrationBus.fireQuestProgress(
                player.getUniqueId(),
                "REACH_AFFINITY",
                weaponKey,
                tierAfter
            );
        }

        // Periodic progress bar (every 25 hits to avoid spam)
        int current = profile.getWeaponAffinity(weaponKey);
        if (current % 25 == 0 && tierAfter < 5) {
            int nextAt = nextTierPoints(tierAfter);
            if (nextAt > 0) {
                int tierStart = pointsForTierStart(tierAfter);
                int tierSpan = Math.max(1, nextAt - tierStart);
                int progressInTier = Math.max(0, current - tierStart);
                int filled = (int) Math.round((progressInTier / (double) tierSpan) * BAR_WIDTH);
                filled = Math.max(0, Math.min(BAR_WIDTH, filled));

                player.sendActionBar(Component.text(
                    "§e" + weaponKey + " §8[§6" + "▪".repeat(filled)
                        + "§8" + "▫".repeat(BAR_WIDTH - filled) + "§8] §7"
                        + current + "§8/§7" + nextAt));
            }
        }
    }

    private int nextTierPoints(int currentTier) {
        return switch (currentTier) {
            case 0 -> 200;
            case 1 -> 750;
            case 2 -> 2000;
            case 3 -> 5000;
            case 4 -> 10000;
            default -> 0;
        };
    }

    private int pointsForTierStart(int tier) {
        return switch (tier) {
            case 0 -> 0;
            case 1 -> 200;
            case 2 -> 750;
            case 3 -> 2000;
            case 4 -> 5000;
            default -> 10000;
        };
    }
}
