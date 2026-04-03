package walhalla.mmo.menu;

import dev.triumphteam.gui.guis.Gui;
import dev.triumphteam.gui.guis.GuiItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * 27-slot daily objectives panel.
 */
public class DailyGui {

    private static final Component TITLE =
        LegacyComponentSerializer.legacySection().deserialize("§0✦ §e§lObjetivo Diario");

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

        var rec = ep.getDailyManager().getOrCreate(player.getUniqueId());
        if (rec == null) {
            gui.setItem(13, new GuiItem(MenuUtil.item(Material.BOOK,
                "§8Sin objetivo para hoy",
                "§8Vuelve mañana para un nuevo contrato.")));
            return gui;
        }

        boolean ready = !rec.claimed() && rec.progress() >= rec.target();
        boolean claimed = rec.claimed();
        int pct = rec.target() > 0 ? (int) ((long) rec.progress() * 100 / rec.target()) : 0;

        List<String> objectiveLore = new ArrayList<>();
        objectiveLore.add("§7Tipo: §e" + rec.objectiveType());
        objectiveLore.add(MenuUtil.divider());
        objectiveLore.add("§7Progreso: §f" + rec.progress() + "§8/§f" + rec.target() + " §8(" + pct + "%)");
        objectiveLore.add(MenuUtil.progressBar(rec.progress(), rec.target(), 16, "§a", "§8"));
        if (claimed) {
            objectiveLore.add("§a✔ Ya reclamado");
        } else if (ready) {
            objectiveLore.add("§a✔ Listo para reclamar");
        } else {
            objectiveLore.add("§8Sigue jugando para completarlo.");
        }
        gui.setItem(11, new GuiItem(MenuUtil.item(Material.BOOK, MenuUtil.UI_DAILY, "§e§lContrato del Día", objectiveLore)));

        if (claimed) {
            gui.setItem(13, new GuiItem(MenuUtil.item(Material.LIME_DYE,
                "§a✔ Recompensa reclamada",
                "§8El siguiente objetivo llega mañana.")));
        } else if (ready) {
            gui.setItem(13, new GuiItem(
                MenuUtil.item(Material.EMERALD, MenuUtil.UI_CLAIM,
                    "§a§lReclamar Ahora",
                    "§7Recoge tu recompensa diaria.",
                    "",
                    "§fClick para ejecutar §e/daily claim"),
                event -> {
                    Player p = (Player) event.getWhoClicked();
                    var currentEvents = p.getServer().getPluginManager().getPlugin("WalhallaEvents");
                    if (!(currentEvents instanceof walhalla.mmo.events.WalhallaEventsPlugin livePlugin)) {
                        return;
                    }
                    var freshRec = livePlugin.getDailyManager().getOrCreate(p.getUniqueId());
                    if (freshRec != null && !freshRec.claimed() && freshRec.progress() >= freshRec.target()) {
                        p.closeInventory();
                        p.performCommand("daily claim");
                    }
                }
            ));
        } else {
            int remaining = Math.max(0, rec.target() - rec.progress());
            gui.setItem(13, new GuiItem(MenuUtil.item(Material.GRAY_DYE,
                "§7Recompensa bloqueada",
                "§8Te faltan §f" + remaining + " §8puntos de progreso.")));
        }

        gui.setItem(15, new GuiItem(MenuUtil.item(Material.GOLD_INGOT,
            "§6Recompensas Base",
            MenuUtil.divider(),
            "§f500 WCOIN",
            "§f100 WCRAFT",
            "§8Puede variar según eventos activos.")));

        return gui;
    }

    private static void paintTheme(Gui gui) {
        GuiItem black = new GuiItem(MenuUtil.glass(DyeColor.BLACK, "§0 "));
        for (int i = 0; i < 27; i++) {
            gui.setItem(i, black);
        }

        for (int col = 0; col < 9; col++) {
            GuiItem frame = new GuiItem(MenuUtil.glass(col % 2 == 0 ? DyeColor.GRAY : DyeColor.YELLOW, "§0 "));
            gui.setItem(col, frame);
            gui.setItem(18 + col, frame);
        }
        gui.setItem(9, new GuiItem(MenuUtil.glass(DyeColor.YELLOW, "§0 ")));
        gui.setItem(17, new GuiItem(MenuUtil.glass(DyeColor.YELLOW, "§0 ")));
    }
}
