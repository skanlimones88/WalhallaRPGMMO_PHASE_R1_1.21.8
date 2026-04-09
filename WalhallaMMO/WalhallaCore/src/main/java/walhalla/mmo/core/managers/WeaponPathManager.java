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

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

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
    /** Shared PDC key written by WalhallaWeapons — allows cross-module weapon detection. */
    private static final NamespacedKey WEAPON_KEY_PDC = new NamespacedKey("walhalla", "weapon_key");

    /** Custom staves are detected via PDC; vanilla STICK/BLAZE_ROD must not grant STAFF affinity. */
    private static final Set<Material> STAFF_MATERIALS = EnumSet.noneOf(Material.class);
    private static final Set<Material> HAMMER_MATERIALS = EnumSet.of(
        // Hammers represented as maces/heavy items; using MACE if available
        Material.MACE
    );

    private final PlayerDataManager dataManager;

    public WeaponPathManager(PlayerDataManager dataManager) {
        this.dataManager = dataManager;
    }

    /**
     * Backward-compatible constructor used by branches that toggle vanilla stick/blaze-rod staff behavior.
     */
    public WeaponPathManager(PlayerDataManager dataManager, boolean allowVanillaStickAsStaff) {
        this(dataManager);
        STAFF_MATERIALS.clear();
        if (allowVanillaStickAsStaff) {
            STAFF_MATERIALS.add(Material.STICK);
            STAFF_MATERIALS.add(Material.BLAZE_ROD);
        }
    }

    /**
     * Detect weapon category from the material in hand and return its key.
     * Returns null if the item is not a tracked weapon.
     */
    public String getWeaponKey(ItemStack item) {
        if (item == null || item.getType().isAir()) return null;
        // PDC override: custom weapons (from WalhallaWeapons) store their weapon key directly.
        // This takes priority over material detection to prevent vanilla items from matching.
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            String pdcKey = meta.getPersistentDataContainer()
                .get(WEAPON_KEY_PDC, PersistentDataType.STRING);
            if (pdcKey != null) return pdcKey;
        }
        // Vanilla material fallback for players without custom weapons
        Material mat = item.getType();
        if (SWORD_MATERIALS.contains(mat)) return "SWORD";
        if (AXE_MATERIALS.contains(mat)) return "AXE";
        if (BOW_MATERIALS.contains(mat)) return "BOW";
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
     * Compatibility helper used by combat/boss systems to map weapon context to branch.
     */
    public Branch resolveCombatBranch(PlayerProfile profile, String weaponKey) {
        if (weaponKey != null) {
            return switch (weaponKey.toUpperCase()) {
                case "SWORD", "AXE", "HAMMER" -> Branch.GUERRERO;
                case "BOW" -> Branch.CAZADOR;
                case "STAFF" -> Branch.MAGO;
                default -> fallbackCombatBranch(profile);
            };
        }
        return fallbackCombatBranch(profile);
    }

    private Branch fallbackCombatBranch(PlayerProfile profile) {
        if (profile == null) return Branch.GUERRERO;
        if (profile.hasBranch(Branch.GUERRERO)) return Branch.GUERRERO;
        if (profile.hasBranch(Branch.CAZADOR)) return Branch.CAZADOR;
        if (profile.hasBranch(Branch.MAGO)) return Branch.MAGO;
        if (profile.hasBranch(Branch.TANQUE)) return Branch.TANQUE;
        return Branch.GUERRERO;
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
