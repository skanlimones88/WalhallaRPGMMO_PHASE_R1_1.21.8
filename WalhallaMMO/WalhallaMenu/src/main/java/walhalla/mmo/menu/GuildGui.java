package walhalla.mmo.menu;

import dev.triumphteam.gui.guis.Gui;
import dev.triumphteam.gui.guis.GuiItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import walhalla.mmo.guilds.model.GuildRole;

import java.util.ArrayList;
import java.util.List;

/**
 * 45-slot guild status panel.
 */
public class GuildGui {

    private static final Component TITLE =
        LegacyComponentSerializer.legacySection().deserialize("§0✦ §b§lCentro de Gremio");

    public static Gui build(Player player) {
        Gui gui = Gui.gui()
            .title(TITLE)
            .rows(5)
            .disableAllInteractions()
            .create();

        paintTheme(gui);

        gui.setItem(40, new GuiItem(
            MenuUtil.item(Material.ARROW, MenuUtil.UI_BACK, "§7← Volver al Nexus"),
            event -> {
                Player p = (Player) event.getWhoClicked();
                MainMenuGui.build(p).open(p);
            }
        ));

        var guildsPlugin = player.getServer().getPluginManager().getPlugin("WalhallaGuilds");
        if (!(guildsPlugin instanceof walhalla.mmo.guilds.WalhallaGuildsPlugin gp)) {
            gui.setItem(22, new GuiItem(MenuUtil.item(Material.BARRIER, "§cWalhallaGuilds no disponible")));
            return gui;
        }

        var guild = gp.getGuildManager().getGuildOf(player.getUniqueId());
        if (guild == null) {
            gui.setItem(22, new GuiItem(MenuUtil.item(Material.SHIELD,
                "§7Sin Gremio",
                "§7Aún no perteneces a uno.",
                "",
                "§fCrea: §e/guild create <nombre>",
                "§8Costo: 10,000 WCOIN")));
            return gui;
        }

        String leaderName = player.getServer().getOfflinePlayer(guild.getLeaderUuid()).getName();
        List<String> guildLore = new ArrayList<>();
        guildLore.add("§7Líder: §f" + (leaderName != null ? leaderName : "?"));
        guildLore.add("§7Miembros: §f" + guild.getMembers().size());
        guildLore.add("§6Banco: §f" + String.format("%,d", guild.getBankWcoin()) + " WCOIN");
        guildLore.add(MenuUtil.divider());
        guildLore.add("§8Administra con /guild.");
        gui.setItem(10, new GuiItem(MenuUtil.item(Material.WHITE_BANNER, MenuUtil.UI_GUILD, "§b§l" + guild.getName(), guildLore)));

        gui.setItem(12, new GuiItem(MenuUtil.item(Material.CYAN_STAINED_GLASS_PANE, "§f§lRoster")));

        int[] memberSlots = {13, 14, 15, 16, 19, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33};
        int idx = 0;
        for (var entry : guild.getMembers().entrySet()) {
            if (idx >= memberSlots.length) {
                break;
            }

            var uuid = entry.getKey();
            GuildRole role = entry.getValue();
            String name = player.getServer().getOfflinePlayer(uuid).getName();
            boolean online = player.getServer().getPlayer(uuid) != null;
            String roleName = switch (role) {
                case LEADER -> "§6§lLíder";
                case OFFICER -> "§eOficial";
                case MEMBER -> "§7Miembro";
            };

            List<String> memberLore = new ArrayList<>();
            memberLore.add("§7Rango: " + roleName);
            memberLore.add(online ? "§a● En línea" : "§8○ Desconectado");
            Material icon = role == GuildRole.LEADER
                ? Material.GOLD_INGOT
                : role == GuildRole.OFFICER
                    ? Material.IRON_INGOT
                    : online ? Material.LIME_DYE : Material.GRAY_DYE;

            String displayName = (role == GuildRole.LEADER ? "§6" : online ? "§f" : "§8")
                + (name != null ? name : uuid.toString().substring(0, 8));

            gui.setItem(memberSlots[idx++], new GuiItem(MenuUtil.item(icon, displayName, memberLore)));
        }

        GuildRole myRole = guild.getRole(player.getUniqueId());
        if (myRole != null && myRole != GuildRole.LEADER) {
            gui.setItem(34, new GuiItem(MenuUtil.item(Material.RED_DYE,
                "§c§lAbandonar Gremio",
                "§8Confirma con §e/guild leave")));
        }

        return gui;
    }

    private static void paintTheme(Gui gui) {
        GuiItem black = new GuiItem(MenuUtil.glass(DyeColor.BLACK, "§0 "));
        for (int i = 0; i < 45; i++) {
            gui.setItem(i, black);
        }

        for (int col = 0; col < 9; col++) {
            GuiItem frame = new GuiItem(MenuUtil.glass(col % 2 == 0 ? DyeColor.GRAY : DyeColor.CYAN, "§0 "));
            gui.setItem(col, frame);
            gui.setItem(36 + col, frame);
        }
        for (int row = 1; row <= 3; row++) {
            GuiItem frame = new GuiItem(MenuUtil.glass(row % 2 == 0 ? DyeColor.CYAN : DyeColor.GRAY, "§0 "));
            gui.setItem(row * 9, frame);
            gui.setItem(row * 9 + 8, frame);
        }
        gui.setItem(11, new GuiItem(MenuUtil.glass(DyeColor.CYAN, "§0 ")));
        gui.setItem(20, new GuiItem(MenuUtil.glass(DyeColor.CYAN, "§0 ")));
    }
}
