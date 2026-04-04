package walhalla.mmo.menu;

import dev.triumphteam.gui.guis.Gui;
import dev.triumphteam.gui.guis.GuiItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.util.ArrayList;
import java.util.List;

/**
 * 27-slot economy dashboard.
 */
public class EconomyGui {

    private static final Component TITLE =
        LegacyComponentSerializer.legacySection().deserialize("§0✦ §6§lEconomía Walhalla");

    private static final long BAR_MAX_WCOIN = 100_000L;
    private static final long BAR_MAX_WCRAFT = 50_000L;

    public static Gui build(Player player) {
        Gui gui = Gui.gui()
            .title(TITLE)
            .rows(3)
            .disableAllInteractions()
            .create();

        paintTheme(gui);

        gui.setItem(22, new GuiItem(
            MenuUtil.item(Material.ARROW, MenuUtil.UI_BACK, "§7← Volver al Nexus"),
            event -> {
                Player p = (Player) event.getWhoClicked();
                MainMenuGui.build(p).open(p);
            }
        ));

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) {
            gui.setItem(13, new GuiItem(MenuUtil.item(Material.BARRIER, "§cPerfil no cargado")));
            return gui;
        }

        long wcoin = profile.getWcoin();
        long wcraft = profile.getWcraft();

        List<String> wcoinLore = new ArrayList<>();
        wcoinLore.add("§7Moneda principal de combate/comercio.");
        wcoinLore.add(MenuUtil.divider());
        wcoinLore.add("§6Saldo: §f" + String.format("%,d", wcoin) + " WCOIN");
        wcoinLore.add(MenuUtil.progressBar(wcoin, BAR_MAX_WCOIN, 16, "§6", "§8"));
        wcoinLore.add("");
        wcoinLore.add("§8Fuente: kills, eventos, quests.");
        gui.setItem(10, new GuiItem(MenuUtil.item(Material.GOLD_INGOT, MenuUtil.UI_ECON, "§6§lWCOIN", wcoinLore)));

        List<String> wcraftLore = new ArrayList<>();
        wcraftLore.add("§7Moneda de oficios y crafting.");
        wcraftLore.add(MenuUtil.divider());
        wcraftLore.add("§3Saldo: §f" + String.format("%,d", wcraft) + " WCRAFT");
        wcraftLore.add(MenuUtil.progressBar(wcraft, BAR_MAX_WCRAFT, 16, "§3", "§8"));
        wcraftLore.add("");
        wcraftLore.add("§8Fuente: gathering, producción.");
        gui.setItem(12, new GuiItem(MenuUtil.item(Material.CYAN_DYE, MenuUtil.UI_ECON, "§3§lWCRAFT", wcraftLore)));

        gui.setItem(14, new GuiItem(
            MenuUtil.item(Material.COMPASS, MenuUtil.UI_MARKET,
                "§e§lMercado de Jugadores",
                "§7Compra/vende con otros aventureros.",
                MenuUtil.divider(),
                "§fClick para abrir §e/market"),
            event -> {
                Player p = (Player) event.getWhoClicked();
                p.closeInventory();
                p.performCommand("market");
            }
        ));

        return gui;
    }

    private static void paintTheme(Gui gui) {
        GuiItem black = new GuiItem(MenuUtil.glass(DyeColor.BLACK, "§0 "));
        for (int i = 0; i < 27; i++) {
            gui.setItem(i, black);
        }
        for (int col = 0; col < 9; col++) {
            GuiItem frame = new GuiItem(MenuUtil.glass(col % 2 == 0 ? DyeColor.GRAY : DyeColor.ORANGE, "§0 "));
            gui.setItem(col, frame);
            gui.setItem(18 + col, frame);
        }
        gui.setItem(9, new GuiItem(MenuUtil.glass(DyeColor.ORANGE, "§0 ")));
        gui.setItem(17, new GuiItem(MenuUtil.glass(DyeColor.ORANGE, "§0 ")));
    }
}
