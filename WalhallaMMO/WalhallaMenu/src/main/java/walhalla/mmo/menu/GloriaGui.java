package walhalla.mmo.menu;

import dev.triumphteam.gui.guis.Gui;
import dev.triumphteam.gui.guis.GuiItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import walhalla.mmo.events.gloria.GloriaRank;

import java.util.ArrayList;
import java.util.List;

/**
 * 27-slot gloria/rank panel.
 */
public class GloriaGui {

    private static final Component TITLE =
        LegacyComponentSerializer.legacySection().deserialize("§0✦ §6§lGloria y Rangos");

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

        var eventsPlugin = player.getServer().getPluginManager().getPlugin("WalhallaEvents");
        if (!(eventsPlugin instanceof walhalla.mmo.events.WalhallaEventsPlugin ep)) {
            gui.setItem(13, new GuiItem(MenuUtil.item(Material.BARRIER, "§cWalhallaEvents no disponible")));
            return gui;
        }

        long gloria = ep.getGloriaManager().getGloria(player.getUniqueId());
        GloriaRank rank = GloriaRank.fromGloria(gloria);
        String rankColor = rank.color != null ? rank.color : "§7";

        List<String> rankLore = new ArrayList<>();
        rankLore.add("§7Gloria total: §6" + String.format("%,d", gloria));
        rankLore.add("§7Rango actual: " + rankColor + rank.name());
        rankLore.add(MenuUtil.divider());
        rankLore.add("§8Se gana en PvP, world bosses y dungeons.");
        gui.setItem(11, new GuiItem(MenuUtil.item(Material.GOLDEN_SWORD, MenuUtil.UI_GLORIA,
            rankColor + "§l" + rank.name(),
            rankLore
        )));

        GloriaRank[] all = GloriaRank.values();
        int current = rank.ordinal();
        if (current < all.length - 1) {
            GloriaRank next = all[current + 1];
            long needed = Math.max(0L, next.threshold - gloria);
            List<String> progressLore = new ArrayList<>();
            progressLore.add("§7Siguiente: " + (next.color != null ? next.color : "§7") + next.name());
            progressLore.add("§7Faltan: §e" + String.format("%,d", needed) + " §7gloria");
            progressLore.add(MenuUtil.progressBar(gloria, next.threshold, 16, "§6", "§8"));
            progressLore.add("§8" + String.format("%,d", gloria) + " / " + String.format("%,d", next.threshold));
            gui.setItem(13, new GuiItem(MenuUtil.item(Material.EXPERIENCE_BOTTLE, "§7Progreso al Siguiente", progressLore)));
        } else {
            gui.setItem(13, new GuiItem(MenuUtil.item(Material.NETHER_STAR,
                "§5§l✦ Rango Máximo",
                "§7No hay rango superior.",
                "§7Gloria actual: §6" + String.format("%,d", gloria))));
        }

        List<String> ladderLore = new ArrayList<>();
        ladderLore.add("§7Escalera completa:");
        for (GloriaRank value : all) {
            String color = value.color != null ? value.color : "§7";
            String threshold = value.threshold > 0 ? "§8(" + String.format("%,d", value.threshold) + ")" : "§8(inicio)";
            String marker = value == rank ? " §f◄" : "";
            ladderLore.add(color + value.name() + " " + threshold + marker);
        }
        gui.setItem(15, new GuiItem(MenuUtil.item(Material.GOLDEN_HELMET, "§6Ranking de Gloria", ladderLore)));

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
