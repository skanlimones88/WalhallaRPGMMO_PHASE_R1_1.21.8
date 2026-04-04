package walhalla.mmo.core.listeners;

import net.kyori.adventure.text.Component;
import org.bukkit.Sound;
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

    private final WeaponPathManager weaponPathManager;
    private static final int AFFINITY_PER_HIT = 1;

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

        // Tier-up celebration
        if (tierAfter > tierBefore) {
            String skillUnlocked = switch (tierAfter) {
                case 1 -> "¡Skill 2 desbloqueada! [F]";
                case 2 -> "¡Skill 3 desbloqueada! [Snk+Click]";
                case 3 -> "¡Ultimate desbloqueada! [Shft+F]";
                case 4 -> "¡Tier máximo! Pasiva activa";
                default -> "¡Tier " + tierAfter + "!";
            };
            player.sendTitle(
                "§6§l⚔ Tier " + tierAfter,
                "§e" + weaponKey + " §7— " + skillUnlocked,
                10, 60, 10);
            player.getWorld().playSound(player.getLocation(),
                Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.0f);
            player.sendMessage("§6[Walhalla] §e" + weaponKey
                + " §7→ §6Tier " + tierAfter + " §7(" + skillUnlocked + ")");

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
                int width = 20;
                int filled = (int) ((double) (current % (nextAt / (tierAfter + 1) + 1))
                    / ((double) nextAt / (tierAfter + 1) + 1) * width);
                player.sendActionBar(Component.text(
                    "§e" + weaponKey + " §8[§6" + "▪".repeat(Math.min(filled, width))
                    + "§8" + "▫".repeat(Math.max(0, width - filled)) + "§8] §7"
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
}
