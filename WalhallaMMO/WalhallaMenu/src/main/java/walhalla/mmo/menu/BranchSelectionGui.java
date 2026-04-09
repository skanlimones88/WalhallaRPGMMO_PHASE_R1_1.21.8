package walhalla.mmo.menu;

import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 54-slot branch selection GUI.
 * Players must choose exactly 4 branches.
 */
public class BranchSelectionGui {

    public static final String TITLE = "§0✦ §6§lForja tu Identidad";

    static final int SLOT_CONFIRM = 49;
    static final int SLOT_CANCEL  = 45;
    static final int SLOT_COUNTER = 40;

    private static final int[] COMBAT_SLOTS = {10, 12, 14, 16};
    private static final Branch[] COMBAT_BRANCHES = {
        Branch.GUERRERO, Branch.MAGO, Branch.TANQUE, Branch.CAZADOR
    };

    private static final int[] TRADE_SLOTS = {28, 29, 30, 31, 32};
    private static final Branch[] TRADE_BRANCHES = {
        Branch.LENYADOR, Branch.MINERO, Branch.HERRERO, Branch.PESCADOR, Branch.DON_HIERBAS
    };

    public static Inventory build(Player player, Set<Branch> selected) {
        Inventory inv = Bukkit.createInventory(null, 54, TITLE);

        ItemStack gray = MenuUtil.glass(DyeColor.GRAY, "§0 ");
        ItemStack cyan = MenuUtil.glass(DyeColor.CYAN, "§0 ");
        ItemStack dark = MenuUtil.glass(DyeColor.BLACK, "§0 ");
        for (int i = 0; i < 9; i++) {
            inv.setItem(i, i % 2 == 0 ? gray : cyan);
        }
        for (int i = 45; i < 54; i++) {
            inv.setItem(i, i % 2 == 0 ? gray : cyan);
        }
        for (int i = 9; i < 45; i++) {
            inv.setItem(i, dark);
        }

        inv.setItem(0, MenuUtil.item(Material.IRON_SWORD, "§c§lRamas de Combate",
            MenuUtil.divider(),
            "§7GUERRERO — DPS cuerpo a cuerpo",
            "§7MAGO — DPS mágico a distancia",
            "§7TANQUE — Defensa y control",
            "§7CAZADOR — DPS físico a distancia"));

        inv.setItem(4, MenuUtil.item(Material.IRON_PICKAXE, "§e§lRamas de Oficio",
            MenuUtil.divider(),
            "§7LEÑADOR — Madera y construcción",
            "§7MINERO — Minerales y metales",
            "§7HERRERO — Crafteo y reparación",
            "§7PESCADOR — Comida y pociones",
            "§7DON HIERBAS — Hierbas y alquimia"));

        for (int i = 0; i < COMBAT_BRANCHES.length; i++) {
            inv.setItem(COMBAT_SLOTS[i], branchItem(COMBAT_BRANCHES[i], selected));
        }
        for (int i = 0; i < TRADE_BRANCHES.length; i++) {
            inv.setItem(TRADE_SLOTS[i], branchItem(TRADE_BRANCHES[i], selected));
        }

        inv.setItem(22, MenuUtil.item(Material.BOOK,
            "§f§lCómo elegir",
            MenuUtil.divider(),
            "§7Click en cada rama para seleccionar o quitar.",
            "§7Necesitas exactamente §e4 ramas§7.",
            "§8Consejo: mezcla combate + oficio.",
            "",
            "§cEsta elección es permanente."));

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile != null && profile.hasBranchesSelected()) {
            inv.setItem(36, MenuUtil.item(Material.ORANGE_DYE,
                "§6§lAtención",
                "§7Ya tienes ramas seleccionadas:",
                "§f" + profile.getBranches().stream()
                    .map(Branch::getDisplayName)
                    .reduce((a, b) -> a + ", " + b).orElse(""),
                "",
                "§8Confirmar agrega solo ramas nuevas."));
        }

        updateCounter(inv, selected);
        inv.setItem(SLOT_CANCEL, MenuUtil.item(Material.BARRIER, MenuUtil.UI_CLOSE, "§cCancelar", "§7Cerrar sin cambios"));
        updateConfirm(inv, selected);
        return inv;
    }

    static void updateCounter(Inventory inv, Set<Branch> selected) {
        int count = selected.size();
        String color = count == 4 ? "§a" : count > 4 ? "§c" : "§e";
        inv.setItem(SLOT_COUNTER, MenuUtil.item(
            count == 4 ? Material.LIME_DYE : Material.YELLOW_DYE,
            color + count + "§8/§f4 §7ramas elegidas",
            MenuUtil.progressBar(count, 4, 12, "§a", "§8"),
            count < 4 ? "§7Elige §e" + (4 - count) + " §7más"
                : count == 4 ? "§a¡Listo! Confirma abajo" : "§cMáximo 4 ramas"));
    }

    static void updateConfirm(Inventory inv, Set<Branch> selected) {
        boolean ready = selected.size() == 4;
        List<String> lore = new ArrayList<>();
        if (ready) {
            lore.add("§7Se asignarán estas ramas:");
            lore.add(MenuUtil.divider());
            selected.stream().map(Branch::getDisplayName).sorted()
                .forEach(name -> lore.add("  §f" + name));
            lore.add("");
            lore.add("§c¡Esta elección es permanente!");
        } else {
            lore.add("§8Seleccionadas: §e" + selected.size() + "§8/§f4");
            lore.add(MenuUtil.progressBar(selected.size(), 4, 12, "§e", "§8"));
        }

        inv.setItem(SLOT_CONFIRM, MenuUtil.item(
            ready ? Material.EMERALD_BLOCK : Material.GRAY_STAINED_GLASS_PANE,
            ready ? MenuUtil.UI_CLAIM : MenuUtil.UI_BRANCH,
            ready ? "§a§l✔ CONFIRMAR" : "§8§lElige 4 ramas para confirmar",
            lore
        ));
    }

    static ItemStack branchItem(Branch branch, Set<Branch> selected) {
        boolean isSelected = selected.contains(branch);
        Material mat = branchMaterial(branch);
        String prefix = isSelected ? "§a§l✔ " : "§7";
        List<String> lore = new ArrayList<>();
        lore.add(branch.isCombat() ? "§cTipo: §7Combate" : "§eTipo: §7Oficio");
        lore.add("");
        lore.addAll(branchDescription(branch));
        lore.add("");
        lore.add(isSelected ? "§a§lSELECCIONADA §8— click para quitar" : "§7Click para §eseleccionar");

        ItemStack item = MenuUtil.item(mat, prefix + branch.getDisplayName(), lore);
        if (isSelected) {
            item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.LUCK_OF_THE_SEA, 1);
            ItemMeta meta = item.getItemMeta();
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static Material branchMaterial(Branch branch) {
        return switch (branch) {
            case GUERRERO -> Material.IRON_SWORD;
            case MAGO -> Material.BLAZE_ROD;
            case TANQUE -> Material.SHIELD;
            case CAZADOR -> Material.BOW;
            case LENYADOR -> Material.IRON_AXE;
            case MINERO -> Material.IRON_PICKAXE;
            case HERRERO -> Material.ANVIL;
            case PESCADOR -> Material.FISHING_ROD;
            case DON_HIERBAS -> Material.WHEAT;
        };
    }

    private static List<String> branchDescription(Branch branch) {
        return switch (branch) {
            case GUERRERO -> List.of(
                "§7DPS cuerpo a cuerpo",
                "§7Espada / Hacha / Martillo",
                "§8Skills: Estocada, Tala, Aplastamiento");
            case MAGO -> List.of(
                "§7DPS mágico a distancia",
                "§7Bastón (Fuego/Hielo/Rayo)",
                "§8Skills: Bola de Fuego, Ventisca, Descarga");
            case TANQUE -> List.of(
                "§7Defensa y control",
                "§7Escudo/Martillo + control de masas",
                "§8Skills: Fortaleza, Temblor, Aturdir");
            case CAZADOR -> List.of(
                "§7DPS a distancia físico",
                "§7Arco / Ballesta",
                "§8Skills: Flecha Rápida, Trampa, Lluvia");
            case LENYADOR -> List.of(
                "§7Recolecta madera",
                "§7Materiales de construcción",
                "§8XP al talar árboles");
            case MINERO -> List.of(
                "§7Recolecta minerales",
                "§7Metales y gemas",
                "§8XP al minar bloques");
            case HERRERO -> List.of(
                "§7Craftea y repara gear",
                "§7El oficio más demandado",
                "§8XP al craftear armas/armaduras");
            case PESCADOR -> List.of(
                "§7Comida y materiales de pociones",
                "§7Pesca en ríos y mares",
                "§8XP al pescar");
            case DON_HIERBAS -> List.of(
                "§7Hierbas y pociones",
                "§7Escáner natural",
                "§8XP al recolectar plantas");
        };
    }

    static Branch getBranchAtSlot(int slot) {
        for (int i = 0; i < COMBAT_SLOTS.length; i++) {
            if (COMBAT_SLOTS[i] == slot) return COMBAT_BRANCHES[i];
        }
        for (int i = 0; i < TRADE_SLOTS.length; i++) {
            if (TRADE_SLOTS[i] == slot) return TRADE_BRANCHES[i];
        }
        return null;
    }
}
