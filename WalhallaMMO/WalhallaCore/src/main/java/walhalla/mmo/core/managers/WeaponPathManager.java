package walhalla.mmo.core.managers;

import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import walhalla.mmo.core.api.events.WeaponAffinityGainEvent;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.util.EnumSet;
import java.util.Set;

public class WeaponPathManager {

    private static final Set<Material> SWORD_MATERIALS = EnumSet.of(
        Material.WOODEN_SWORD, Material.STONE_SWORD, Material.IRON_SWORD,
        Material.GOLDEN_SWORD, Material.DIAMOND_SWORD, Material.NETHERITE_SWORD
    );
    private static final Set<Material> AXE_MATERIALS = EnumSet.of(
        Material.WOODEN_AXE, Material.STONE_AXE, Material.IRON_AXE,
        Material.GOLDEN_AXE, Material.DIAMOND_AXE, Material.NETHERITE_AXE
    );
    private static final Set<Material> BOW_MATERIALS = EnumSet.of(
        Material.BOW, Material.CROSSBOW
    );
    private static final Set<Material> STAFF_MATERIALS = EnumSet.of(
        Material.BLAZE_ROD
    );
    private static final Set<Material> HAMMER_MATERIALS = EnumSet.of(
        // Hammers represented as maces/heavy items; using MACE if available
        Material.MACE
    );

    private final PlayerDataManager dataManager;
    private final boolean allowVanillaStickAsStaff;

    public WeaponPathManager(PlayerDataManager dataManager, boolean allowVanillaStickAsStaff) {
        this.dataManager = dataManager;
        this.allowVanillaStickAsStaff = allowVanillaStickAsStaff;
    }

    /**
     * Detect weapon category from the material in hand and return its key.
     * Returns null if the item is not a tracked weapon.
     */
    public String getWeaponKey(ItemStack item) {
        if (item == null || item.getType().isAir()) return null;
        Material mat = item.getType();
        if (SWORD_MATERIALS.contains(mat)) return "SWORD";
        if (AXE_MATERIALS.contains(mat)) return "AXE";
        if (BOW_MATERIALS.contains(mat)) return "BOW";
        if (mat == Material.STICK && allowVanillaStickAsStaff) return "STAFF";
        if (STAFF_MATERIALS.contains(mat)) return "STAFF";
        if (HAMMER_MATERIALS.contains(mat)) return "HAMMER";
        return null;
    }

    /**
     * Check if player has the required branch for a weapon key.
     */
    public boolean canUseWeapon(PlayerProfile profile, String weaponKey) {
        return switch (weaponKey) {
            case "SWORD", "AXE", "HAMMER" -> profile.hasBranch(Branch.GUERRERO) || profile.hasBranch(Branch.TANQUE);
            case "BOW" -> profile.hasBranch(Branch.CAZADOR);
            case "STAFF" -> profile.hasBranch(Branch.MAGO);
            default -> true;
        };
    }

    /**
     * Resolve which combat branch should receive XP rewards for the current weapon key.
     *
     * <p>Priority rules are intentionally explicit to avoid drift across modules:
     * <ul>
     *   <li>SWORD/AXE prefer GUERRERO, fallback TANQUE.</li>
     *   <li>HAMMER prefers TANQUE, fallback GUERRERO.</li>
     *   <li>BOW requires CAZADOR, STAFF requires MAGO.</li>
     * </ul>
     *
     * <p>Returns {@code null} when the profile cannot receive branch XP for that key.
     */
    public Branch resolveCombatBranch(PlayerProfile profile, String weaponKey) {
        if (profile == null || weaponKey == null) return null;
        return switch (weaponKey) {
            case "SWORD", "AXE" -> {
                if (profile.hasBranch(Branch.GUERRERO)) yield Branch.GUERRERO;
                if (profile.hasBranch(Branch.TANQUE))  yield Branch.TANQUE;
                yield null;
            }
            case "HAMMER" -> {
                if (profile.hasBranch(Branch.TANQUE))  yield Branch.TANQUE;
                if (profile.hasBranch(Branch.GUERRERO)) yield Branch.GUERRERO;
                yield null;
            }
            case "BOW" -> profile.hasBranch(Branch.CAZADOR) ? Branch.CAZADOR : null;
            case "STAFF" -> profile.hasBranch(Branch.MAGO) ? Branch.MAGO : null;
            default -> null;
        };
    }

    /**
     * Grant weapon affinity to a player. Fires WeaponAffinityGainEvent.
     */
    private static final int[] TIER_THRESHOLDS = {200, 750, 2000, 5000, 10000};

    public void grantAffinity(Player player, String weaponKey, int amount) {
        PlayerProfile profile = dataManager.get(player);
        if (profile == null) return;
        if (!profile.hasBranchesSelected()) return;

        int before = profile.getWeaponAffinity(weaponKey);

        WeaponAffinityGainEvent event = new WeaponAffinityGainEvent(player, weaponKey, amount);
        player.getServer().getPluginManager().callEvent(event);
        if (event.isCancelled()) return;

        profile.addWeaponAffinity(weaponKey, event.getAmount());
        int after = profile.getWeaponAffinity(weaponKey);

        // Check if we just crossed a tier threshold
        for (int i = 0; i < TIER_THRESHOLDS.length; i++) {
            int threshold = TIER_THRESHOLDS[i];
            if (before < threshold && after >= threshold) {
                fireTierUpEffect(player, weaponKey, i + 1);
                break;
            }
        }
    }

    private void fireTierUpEffect(Player player, String weaponKey, int newTier) {
        String tierName = switch (newTier) {
            case 1 -> "§aAprendiz";
            case 2 -> "§eVeterano";
            case 3 -> "§6Experto";
            case 4 -> "§cMaestro";
            case 5 -> "§5§lLegendario";
            default -> "§fRango " + newTier;
        };
        Color tierColor = switch (newTier) {
            case 1 -> Color.GREEN;
            case 2 -> Color.YELLOW;
            case 3 -> Color.ORANGE;
            case 4 -> Color.RED;
            case 5 -> Color.PURPLE;
            default -> Color.WHITE;
        };

        player.sendTitle(
            tierName + " §7(" + weaponKey + ")",
            "§7Afinidad Nivel " + newTier + " — ¡Nueva habilidad desbloqueada!",
            5, 60, 20
        );
        player.getWorld().playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        player.sendActionBar(Component.text(tierName + " §7— §f" + weaponKey + " Tier " + newTier));

        // Firework at player location
        Firework fw = player.getWorld().spawn(player.getLocation().add(0, 1, 0), Firework.class);
        FireworkMeta meta = fw.getFireworkMeta();
        meta.addEffect(FireworkEffect.builder()
            .with(newTier >= 4 ? FireworkEffect.Type.STAR : FireworkEffect.Type.BALL_LARGE)
            .withColor(tierColor)
            .withFade(Color.WHITE)
            .flicker(newTier >= 3)
            .trail(newTier >= 2)
            .build());
        meta.setPower(1);
        fw.setFireworkMeta(meta);
    }

    /**
     * Return affinity tier (0-5) based on total points.
     * Other modules use this to determine damage bonuses / skill unlocks.
     */
    public int getAffinityTier(PlayerProfile profile, String weaponKey) {
        int points = profile.getWeaponAffinity(weaponKey);
        if (points >= 10000) return 5;
        if (points >= 5000)  return 4;
        if (points >= 2000)  return 3;
        if (points >= 750)   return 2;
        if (points >= 200)   return 1;
        return 0;
    }
}
