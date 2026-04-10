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
        LegacyComponentSerializer.legacySection().deserialize("\u00A70\u2726 \u00A7b\u00A7lCentro de Gremio");

    public static Gui build(Player player) {
        Gui gui = Gui.gui()
            .title(TITLE)
            .rows(5)
            .disableAllInteractions()
            .create();

        paintTheme(gui);

        gui.setItem(40, new GuiItem(
            MenuUtil.item(Material.ARROW, MenuUtil.UI_BACK, "\u00A77\u2190 Volver al Nexus"),
            event -> {
                Player p = (Player) event.getWhoClicked();
                MainMenuGui.build(p).open(p);
            }
        ));

        var guildsPlugin = player.getServer().getPluginManager().getPlugin("WalhallaGuilds");
        if (!(guildsPlugin instanceof walhalla.mmo.guilds.WalhallaGuildsPlugin gp)) {
            gui.setItem(22, new GuiItem(MenuUtil.item(Material.BARRIER, "\u00A7cWalhallaGuilds no disponible")));
            return gui;
        }

        var guild = gp.getGuildManager().getGuildOf(player.getUniqueId());
        if (guild == null) {
            gui.setItem(22, new GuiItem(MenuUtil.item(Material.SHIELD,
                "\u00A77Sin Gremio",
                "\u00A77Aun no perteneces a uno.",
                "",
                "\u00A7fCrea: \u00A7e/guild create <nombre>",
                "\u00A78Costo: 10,000 WCOIN")));
            return gui;
        }

        String leaderName = player.getServer().getOfflinePlayer(guild.getLeaderUuid()).getName();
        List<String> guildLore = new ArrayList<>();
        guildLore.add("\u00A77Lider: \u00A7f" + (leaderName != null ? leaderName : "?"));
        guildLore.add("\u00A77Miembros: \u00A7f" + guild.getMembers().size());
        guildLore.add("\u00A76Banco: \u00A7f" + String.format("%,d", guild.getBankWcoin()) + " WCOIN");
        guildLore.add(MenuUtil.divider());
        guildLore.add("\u00A78Administra con /guild.");
        gui.setItem(10, new GuiItem(MenuUtil.item(Material.WHITE_BANNER, MenuUtil.UI_GUILD, "\u00A7b\u00A7l" + guild.getName(), guildLore)));

        gui.setItem(12, new GuiItem(MenuUtil.item(Material.CYAN_STAINED_GLASS_PANE, "\u00A7f\u00A7lRoster")));

        int[] memberSlots = {13, 14, 15, 16, 19, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33};
        int idx = 0;
        for (var entry : guild.getMembers().entrySet()) {
            if (idx >= memberSlots.length) break;

            var uuid = entry.getKey();
            GuildRole role = entry.getValue();
            GuildRole canonical = role == null ? GuildRole.RECLUTA : role.canonical();
            String name = player.getServer().getOfflinePlayer(uuid).getName();
            boolean online = player.getServer().getPlayer(uuid) != null;
            String roleName = switch (canonical) {
                case FUNDADOR -> "\u00A76\u00A7lFundador";
                case LIDER -> "\u00A76\u00A7lLider";
                case ESTRATEGA -> "\u00A7dEstratega";
                case CAPITAN -> "\u00A7eCapitan";
                case MIEMBRO -> "\u00A77Miembro";
                case RECLUTA -> "\u00A78Recluta";
                default -> "\u00A77Miembro";
            };

            List<String> memberLore = new ArrayList<>();
            memberLore.add("\u00A77Rango: " + roleName);
            memberLore.add(online ? "\u00A7a\u25CF En linea" : "\u00A78\u25CB Desconectado");
            Material icon = canonical.authorityLevel() >= GuildRole.LIDER.authorityLevel()
                ? Material.GOLD_INGOT
                : canonical.authorityLevel() >= GuildRole.CAPITAN.authorityLevel()
                    ? Material.IRON_INGOT
                    : online ? Material.LIME_DYE : Material.GRAY_DYE;

            String displayName = (canonical.authorityLevel() >= GuildRole.LIDER.authorityLevel() ? "\u00A76" : online ? "\u00A7f" : "\u00A78")
                + (name != null ? name : uuid.toString().substring(0, 8));

            gui.setItem(memberSlots[idx++], new GuiItem(MenuUtil.item(icon, displayName, memberLore)));
        }

        GuildRole myRole = guild.getRole(player.getUniqueId());
        if (myRole != null && !myRole.isLeadershipRole()) {
            gui.setItem(34, new GuiItem(MenuUtil.item(Material.RED_DYE,
                "\u00A7c\u00A7lAbandonar Gremio",
                "\u00A78Confirma con \u00A7e/guild leave")));
        }

        return gui;
    }

    private static void paintTheme(Gui gui) {
        GuiItem black = new GuiItem(MenuUtil.glass(DyeColor.BLACK, "\u00A70 "));
        for (int i = 0; i < 45; i++) {
            gui.setItem(i, black);
        }

        for (int col = 0; col < 9; col++) {
            GuiItem frame = new GuiItem(MenuUtil.glass(col % 2 == 0 ? DyeColor.GRAY : DyeColor.CYAN, "\u00A70 "));
            gui.setItem(col, frame);
            gui.setItem(36 + col, frame);
        }
        for (int row = 1; row <= 3; row++) {
            GuiItem frame = new GuiItem(MenuUtil.glass(row % 2 == 0 ? DyeColor.CYAN : DyeColor.GRAY, "\u00A70 "));
            gui.setItem(row * 9, frame);
            gui.setItem(row * 9 + 8, frame);
        }
        gui.setItem(11, new GuiItem(MenuUtil.glass(DyeColor.CYAN, "\u00A70 ")));
        gui.setItem(20, new GuiItem(MenuUtil.glass(DyeColor.CYAN, "\u00A70 ")));
    }
}
