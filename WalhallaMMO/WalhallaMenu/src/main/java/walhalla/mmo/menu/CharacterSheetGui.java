package walhalla.mmo.menu;

import dev.triumphteam.gui.guis.Gui;
import dev.triumphteam.gui.guis.GuiItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.managers.XPManager;

import java.util.ArrayList;
import java.util.List;

/**
 * 54-slot character sheet with stronger contrast and clearer sections.
 */
public class CharacterSheetGui {

    private static final Component TITLE =
        LegacyComponentSerializer.legacySection().deserialize("§0✦ §6§lFicha de Personaje");

    public static Gui build(Player player) {
        Gui gui = Gui.gui()
            .title(TITLE)
            .rows(6)
            .disableAllInteractions()
            .create();

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        XPManager xp = WalhallaAPI.get().getXP();

        paintTheme(gui);

        gui.setItem(4, new GuiItem(MenuUtil.item(Material.NAME_TAG,
            "§6§lEstado del Personaje",
            "§7Ramas, economía, afinidad y progreso.",
            MenuUtil.divider(),
            "§8Todo en una sola vista.")));

        gui.setItem(49, new GuiItem(
            MenuUtil.item(Material.ARROW, MenuUtil.UI_BACK, "§7← Volver al Nexus"),
            event -> {
                Player p = (Player) event.getWhoClicked();
                MainMenuGui.build(p).open(p);
            }
        ));

        gui.setItem(51, new GuiItem(
            MenuUtil.item(Material.BLAZE_ROD, MenuUtil.UI_SPELLS,
                "§d§lAbrir Hechizos",
                "§8Atajo para grimorio."),
            event -> {
                Player p = (Player) event.getWhoClicked();
                SpellBookGui.build(p).open(p);
            }
        ));

        if (profile == null) {
            gui.setItem(22, new GuiItem(MenuUtil.item(Material.BARRIER, "§cPerfil no cargado")));
            return gui;
        }

        long globalXP = xp.calculateGlobalXP(profile);
        double hp = player.getHealth();
        double maxHp = player.getAttribute(Attribute.MAX_HEALTH) != null
            ? player.getAttribute(Attribute.MAX_HEALTH).getValue()
            : 20.0D;

        List<String> summaryLore = new ArrayList<>();
        summaryLore.add("§7Jugador: §f" + player.getName());
        summaryLore.add("§7XP Global: §e" + String.format("%,d", globalXP));
        summaryLore.add(MenuUtil.divider());
        summaryLore.add("§6WCOIN: §f" + String.format("%,d", profile.getWcoin()));
        summaryLore.add("§3WCRAFT: §f" + String.format("%,d", profile.getWcraft()));
        summaryLore.add(MenuUtil.divider());
        summaryLore.add("§c❤ §f" + String.format("%.1f", hp) + " §8/ §f" + String.format("%.1f", maxHp));
        gui.setItem(10, new GuiItem(MenuUtil.item(Material.PLAYER_HEAD, "§6§l" + player.getName(), summaryLore)));

        gui.setItem(12, new GuiItem(MenuUtil.item(Material.CYAN_STAINED_GLASS_PANE, "§b§lRamas Activas")));
        if (!profile.hasBranchesSelected()) {
            gui.setItem(13, new GuiItem(MenuUtil.item(Material.BOOK,
                "§7Sin ramas seleccionadas",
                "§8Usa §e/branch §8para elegirlas.")));
        } else {
            int slot = 13;
            for (Branch branch : profile.getBranches()) {
                if (slot > 16) {
                    break;
                }
                int level = xp.getBranchLevel(profile, branch);
                int toNext = xp.getXPToNextBranchLevel(profile, branch);
                long branchXP = profile.getBranchXP(branch);
                List<String> branchLore = new ArrayList<>();
                branchLore.add("§7Tipo: " + (branch.isCombat() ? "§cCombate" : "§aOficio"));
                branchLore.add("§7Nivel: §e" + level + " §8/ 50");
                if (level >= XPManager.MAX_BRANCH_LEVEL) {
                    branchLore.add("§6✦ Máximo alcanzado");
                } else {
                    branchLore.add("§7XP: §f" + String.format("%,d", branchXP));
                    branchLore.add(MenuUtil.progressBar(branchXP, branchXP + toNext, 16, "§e", "§8"));
                    branchLore.add("§8Faltan §f" + String.format("%,d", toNext) + " §8XP");
                }
                gui.setItem(slot++, new GuiItem(MenuUtil.item(
                    branchIcon(branch),
                    "§f" + branch.getDisplayName() + " §8Nv." + level,
                    branchLore
                )));
            }
        }

        gui.setItem(21, new GuiItem(MenuUtil.item(Material.CYAN_STAINED_GLASS_PANE, "§6§lEconomía")));
        gui.setItem(22, new GuiItem(
            MenuUtil.item(Material.GOLD_INGOT, MenuUtil.UI_ECON,
                "§6WCOIN §8— §f" + String.format("%,d", profile.getWcoin()),
                "§7Moneda de combate y comercio.",
                "§fClick para abrir economía"),
            event -> {
                Player p = (Player) event.getWhoClicked();
                EconomyGui.build(p).open(p);
            }
        ));
        gui.setItem(23, new GuiItem(
            MenuUtil.item(Material.CYAN_DYE, MenuUtil.UI_ECON,
                "§3WCRAFT §8— §f" + String.format("%,d", profile.getWcraft()),
                "§7Moneda de producción.",
                "§fClick para abrir economía"),
            event -> {
                Player p = (Player) event.getWhoClicked();
                EconomyGui.build(p).open(p);
            }
        ));

        gui.setItem(28, new GuiItem(MenuUtil.item(Material.CYAN_STAINED_GLASS_PANE, "§e§lAfinidad de Armas")));
        String[] weaponKeys = {"SWORD", "AXE", "HAMMER", "BOW", "STAFF"};
        Material[] weaponIcons = {
            Material.IRON_SWORD,
            Material.IRON_AXE,
            Material.IRON_PICKAXE,
            Material.BOW,
            Material.BLAZE_ROD
        };
        int[] thresholds = {200, 750, 2_000, 5_000, 10_000};
        int affinitySlot = 30;
        for (int i = 0; i < weaponKeys.length; i++) {
            String key = weaponKeys[i];
            int points = profile.getWeaponAffinity(key);
            int tier = WalhallaAPI.get().getWeaponPath().getAffinityTier(profile, key);

            List<String> affinityLore = new ArrayList<>();
            affinityLore.add("§7Puntos: §f" + String.format("%,d", points));
            affinityLore.add("§7Tier: " + tierName(tier));
            if (tier < thresholds.length) {
                int next = thresholds[tier];
                affinityLore.add(MenuUtil.progressBar(points, next, 16, "§6", "§8"));
                affinityLore.add("§8" + String.format("%,d", points) + " / " + String.format("%,d", next));
            } else {
                affinityLore.add("§6✦ Afinidad máxima");
            }

            gui.setItem(affinitySlot++, new GuiItem(MenuUtil.item(
                weaponIcons[i],
                "§e" + key,
                affinityLore
            )));
        }

        return gui;
    }

    private static void paintTheme(Gui gui) {
        GuiItem black = new GuiItem(MenuUtil.glass(DyeColor.BLACK, "§0 "));
        for (int i = 0; i < 54; i++) {
            gui.setItem(i, black);
        }

        for (int col = 0; col < 9; col++) {
            GuiItem frame = new GuiItem(MenuUtil.glass(col % 2 == 0 ? DyeColor.GRAY : DyeColor.LIGHT_BLUE, "§0 "));
            gui.setItem(col, frame);
            gui.setItem(45 + col, frame);
        }
        for (int row = 1; row <= 4; row++) {
            GuiItem frame = new GuiItem(MenuUtil.glass(row % 2 == 0 ? DyeColor.LIGHT_BLUE : DyeColor.GRAY, "§0 "));
            gui.setItem(row * 9, frame);
            gui.setItem(row * 9 + 8, frame);
        }

        gui.setItem(11, new GuiItem(MenuUtil.glass(DyeColor.CYAN, "§0 ")));
        gui.setItem(20, new GuiItem(MenuUtil.glass(DyeColor.CYAN, "§0 ")));
        gui.setItem(29, new GuiItem(MenuUtil.glass(DyeColor.CYAN, "§0 ")));
    }

    private static String tierName(int tier) {
        return switch (tier) {
            case 0 -> "§7Sin afinidad";
            case 1 -> "§aAprendiz";
            case 2 -> "§eVeterano";
            case 3 -> "§6Experto";
            case 4 -> "§cMaestro";
            case 5 -> "§5§lLegendario";
            default -> "§f?" + tier;
        };
    }

    private static Material branchIcon(Branch branch) {
        return switch (branch) {
            case GUERRERO -> Material.IRON_SWORD;
            case MAGO -> Material.BLAZE_ROD;
            case TANQUE -> Material.IRON_CHESTPLATE;
            case CAZADOR -> Material.BOW;
            case LENYADOR -> Material.OAK_LOG;
            case MINERO -> Material.IRON_ORE;
            case HERRERO -> Material.ANVIL;
            case PESCADOR -> Material.COD;
            case DON_HIERBAS -> Material.WHEAT;
        };
    }
}
