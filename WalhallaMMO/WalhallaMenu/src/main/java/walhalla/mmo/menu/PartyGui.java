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
import java.util.UUID;

/**
 * 27-slot party panel.
 */
public class PartyGui {

    private static final Component TITLE =
        LegacyComponentSerializer.legacySection().deserialize("§0✦ §a§lCentro de Grupo");

    private static final int[] MEMBER_SLOTS = {10, 11, 12, 13, 14};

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

        var partyPlugin = player.getServer().getPluginManager().getPlugin("WalhallaParty");
        if (!(partyPlugin instanceof walhalla.mmo.party.WalhallaPartyPlugin pp)) {
            gui.setItem(13, new GuiItem(MenuUtil.item(Material.BARRIER, "§cWalhallaParty no disponible")));
            return gui;
        }

        var party = pp.getPartyManager().getParty(player.getUniqueId());
        if (party == null) {
            gui.setItem(13, new GuiItem(MenuUtil.item(Material.EMERALD,
                "§7Sin Grupo",
                "§7Todavía no estás en party.",
                "",
                "§fInvita: §e/party invite <jugador>")));
            return gui;
        }

        gui.setItem(4, new GuiItem(MenuUtil.item(Material.TOTEM_OF_UNDYING, MenuUtil.UI_PARTY,
            "§a§lEstado del Grupo",
            "§7Miembros: §f" + party.getMembers().size(),
            "§7Líder: §f" + player.getServer().getOfflinePlayer(party.getLeader()).getName(),
            MenuUtil.divider(),
            "§8Click en miembro online para TP (100 WCOIN).")));

        int idx = 0;
        for (UUID uuid : party.getMembers()) {
            if (idx >= MEMBER_SLOTS.length) {
                break;
            }

            String name = player.getServer().getOfflinePlayer(uuid).getName();
            boolean isLeader = uuid.equals(party.getLeader());
            boolean isOnline = player.getServer().getPlayer(uuid) != null;
            boolean isSelf = uuid.equals(player.getUniqueId());

            List<String> lore = new ArrayList<>();
            lore.add(isLeader ? "§6§lLíder del grupo" : "§7Miembro");
            lore.add(isOnline ? "§a● En línea" : "§8○ Desconectado");
            if (isOnline && !isSelf) {
                lore.add("");
                lore.add("§fClick para §eteletransportarte");
                lore.add("§8Costo: 100 WCOIN");
            }

            Material icon = isLeader
                ? Material.GOLD_INGOT
                : isOnline ? Material.LIME_DYE : Material.GRAY_DYE;
            String displayName = (isLeader ? "§6" : isOnline ? "§f" : "§8")
                + (name != null ? name : uuid.toString().substring(0, 8));

            if (isOnline && !isSelf) {
                final UUID targetId = uuid;
                gui.setItem(MEMBER_SLOTS[idx++], new GuiItem(
                    MenuUtil.item(icon, displayName, lore),
                    event -> {
                        Player clicker = (Player) event.getWhoClicked();
                        Player target = clicker.getServer().getPlayer(targetId);
                        if (target == null) {
                            return;
                        }
                        clicker.closeInventory();
                        clicker.performCommand("party tp " + target.getName());
                    }
                ));
            } else {
                gui.setItem(MEMBER_SLOTS[idx++], new GuiItem(MenuUtil.item(icon, displayName, lore)));
            }
        }

        boolean isLeader = party.getLeader().equals(player.getUniqueId());
        if (isLeader) {
            gui.setItem(16, new GuiItem(MenuUtil.item(Material.RED_DYE,
                "§c§lDisolver Grupo",
                "§8Confirma con §e/party disband")));
        } else {
            gui.setItem(16, new GuiItem(MenuUtil.item(Material.ORANGE_DYE,
                "§c§lAbandonar Grupo",
                "§8Confirma con §e/party leave")));
        }

        return gui;
    }

    private static void paintTheme(Gui gui) {
        GuiItem black = new GuiItem(MenuUtil.glass(DyeColor.BLACK, "§0 "));
        for (int i = 0; i < 27; i++) {
            gui.setItem(i, black);
        }
        for (int col = 0; col < 9; col++) {
            GuiItem frame = new GuiItem(MenuUtil.glass(col % 2 == 0 ? DyeColor.GRAY : DyeColor.GREEN, "§0 "));
            gui.setItem(col, frame);
            gui.setItem(18 + col, frame);
        }
        gui.setItem(9, new GuiItem(MenuUtil.glass(DyeColor.GREEN, "§0 ")));
        gui.setItem(17, new GuiItem(MenuUtil.glass(DyeColor.GREEN, "§0 ")));
    }
}
