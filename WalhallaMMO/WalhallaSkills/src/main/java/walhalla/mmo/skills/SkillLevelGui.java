package walhalla.mmo.skills;

import dev.triumphteam.gui.guis.Gui;
import dev.triumphteam.gui.guis.GuiItem;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.skills.model.SkillDefinition;
import walhalla.mmo.skills.model.SkillSlot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 54-slot skill level progression GUI.
 *
 * Layout (rows 0-5):
 *   Row 0 : weapon header @4, gray border
 *   Row 1 : SLOT_1 skill  @10 (icon) @11 (level) @12-16 (XP bar segments)
 *   Row 2 : SLOT_2 skill  @19 @20 @21-25
 *   Row 3 : SLOT_3 skill  @28 @29 @30-34
 *   Row 4 : SLOT_4 skill  @37 @38 @39-43
 *   Row 5 : gray border + Back @49
 */
public class SkillLevelGui {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private static final int[] ICON_SLOTS  = {10, 19, 28, 37};
    private static final int[] LEVEL_SLOTS = {11, 20, 29, 38};
    private static final int[][] BAR_SLOTS = {
        {12, 13, 14, 15, 16},
        {21, 22, 23, 24, 25},
        {30, 31, 32, 33, 34},
        {39, 40, 41, 42, 43}
    };

    public static Gui build(Player player, WalhallaSkillsPlugin plugin) {
        String weaponKey = WalhallaAPI.get().getWeaponPath()
            .getWeaponKey(player.getInventory().getItemInMainHand());

        Component title = LEGACY.deserialize("§8§lHabilidades §r§8— " + (weaponKey != null ? weaponKey : "Sin arma"));
        Gui gui = Gui.gui()
            .title(title)
            .rows(6)
            .disableAllInteractions()
            .create();

        GuiItem gray = new GuiItem(glass(DyeColor.GRAY));

        gui.getFiller().fillTop(gray);
        gui.getFiller().fillBottom(gray);
        // Side edges rows 1-4
        for (int row = 1; row <= 4; row++) {
            gui.setItem(row * 9, gray);
            gui.setItem(row * 9 + 8, gray);
        }

        // Back button — just close (main menu navigation would require WalhallaMenu dep)
        gui.setItem(49, new GuiItem(
            item(Material.ARROW, "§7← Cerrar"),
            event -> event.getWhoClicked().closeInventory()
        ));

        if (weaponKey == null) {
            gui.setItem(22, new GuiItem(item(Material.BARRIER,
                "§cSostén un arma para ver tus habilidades")));
            return gui;
        }

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        SkillXPManager xpMgr  = plugin.getSkillEngine().getSkillXPManager();
        SubramaManager subraMgr = plugin.getSkillEngine().getSubramaManager();
        SkillRegistry registry  = plugin.getSkillEngine().getRegistry();
        String subrama = subraMgr.getSubrama(player.getUniqueId(), weaponKey);

        // Weapon header
        gui.setItem(4, new GuiItem(item(weaponMaterial(weaponKey),
            "§e§l" + weaponKey,
            "§7Subrama: " + (subrama != null ? "§a" + subrama : "§8ninguna"))));

        SkillSlot[] slots = SkillSlot.values();
        for (int i = 0; i < slots.length; i++) {
            SkillSlot slot = slots[i];
            SkillDefinition skill = registry.resolve(weaponKey, slot, subrama);

            if (skill == null) {
                gui.setItem(ICON_SLOTS[i], new GuiItem(item(
                    Material.GRAY_STAINED_GLASS_PANE,
                    "§8" + slotLabel(slot) + " §8— Bloqueado")));
                continue;
            }

            int level  = profile != null ? xpMgr.getLevel(profile, skill.id) : 1;
            int xp     = profile != null ? profile.getSkillXP(skill.id) : 0;
            int toNext = profile != null ? xpMgr.getXPToNextLevel(profile, skill.id) : SkillXPManager.THRESHOLDS[1];
            boolean maxed = level >= SkillXPManager.MAX_LEVEL;
            int xpForNext = maxed
                ? SkillXPManager.THRESHOLDS[SkillXPManager.MAX_LEVEL - 1]
                : SkillXPManager.THRESHOLDS[level];
            int xpPrevLevel = level > 1 ? SkillXPManager.THRESHOLDS[level - 1] : 0;

            // Skill icon
            List<String> iconLore = new ArrayList<>();
            iconLore.add("§7Slot: §e" + slotLabel(slot));
            iconLore.add("§7Nivel: §6" + level + (maxed ? " §6§l[MAX]" : " §8/ " + SkillXPManager.MAX_LEVEL));
            iconLore.add("§7XP: §f" + String.format("%,d", xp));
            if (!maxed) iconLore.add("§7Falta: §f" + String.format("%,d", toNext) + " XP para nivel " + (level + 1));
            iconLore.add("");
            iconLore.add("§8" + skill.description);
            gui.setItem(ICON_SLOTS[i], new GuiItem(itemLore(weaponMaterial(weaponKey),
                "§e§l" + skill.displayName, iconLore)));

            // Level display
            String levelColor = maxed ? "§6" : "§a";
            gui.setItem(LEVEL_SLOTS[i], new GuiItem(item(
                Material.EXPERIENCE_BOTTLE,
                levelColor + "Nivel " + level,
                maxed ? "§6§l✦ MÁXIMO"
                      : "§7" + String.format("%,d", xp) + " §8/ §7" + String.format("%,d", xpForNext)
            )));

            // XP bar (5 segments)
            long rangeInLevel = maxed ? 1 : (xpForNext - xpPrevLevel);
            long progressInLevel = maxed ? rangeInLevel : (xp - xpPrevLevel);
            int filledSlots = maxed ? 5 : (int) Math.min(5, (progressInLevel * 5) / Math.max(1, rangeInLevel));
            for (int b = 0; b < 5; b++) {
                boolean filled = b < filledSlots;
                gui.setItem(BAR_SLOTS[i][b], new GuiItem(item(
                    filled ? Material.LIME_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE,
                    filled ? "§a▓" : "§8░"
                )));
            }
        }

        return gui;
    }

    // ── Item helpers (no WalhallaMenu dependency) ─────────────────────────────

    private static ItemStack glass(DyeColor color) {
        Material mat = switch (color) {
            case GRAY -> Material.GRAY_STAINED_GLASS_PANE;
            case CYAN -> Material.CYAN_STAINED_GLASS_PANE;
            default   -> Material.WHITE_STAINED_GLASS_PANE;
        };
        ItemStack is = new ItemStack(mat);
        ItemMeta m = is.getItemMeta();
        m.displayName(Component.empty());
        is.setItemMeta(m);
        return is;
    }

    private static ItemStack item(Material mat, String name, String... lore) {
        return itemLore(mat, name, Arrays.asList(lore));
    }

    private static ItemStack itemLore(Material mat, String name, List<String> lore) {
        ItemStack is = new ItemStack(mat);
        ItemMeta m = is.getItemMeta();
        m.displayName(LegacyComponentSerializer.legacySection().deserialize(name));
        if (!lore.isEmpty()) {
            m.lore(lore.stream()
                .map(l -> LegacyComponentSerializer.legacySection().deserialize(l))
                .toList());
        }
        is.setItemMeta(m);
        return is;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static String slotLabel(SkillSlot slot) {
        return switch (slot) {
            case SLOT_1 -> "[Q]";
            case SLOT_2 -> "[F]";
            case SLOT_3 -> "[Snk+R]";
            case SLOT_4 -> "[Shft+F]";
        };
    }

    private static Material weaponMaterial(String weaponKey) {
        return switch (weaponKey) {
            case "SWORD"  -> Material.IRON_SWORD;
            case "AXE"    -> Material.IRON_AXE;
            case "HAMMER" -> Material.IRON_PICKAXE;
            case "BOW"    -> Material.BOW;
            case "STAFF"  -> Material.BLAZE_ROD;
            default       -> Material.STICK;
        };
    }
}
