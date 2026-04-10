package walhalla.mmo.menu;

import dev.triumphteam.gui.guis.Gui;
import dev.triumphteam.gui.guis.GuiItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.util.ArrayList;
import java.util.List;

/**
 * Main 54-slot hub menu with a stronger visual hierarchy.
 *
 * Layout is driven by slot arrays per section. To add a feature item, add it
 * to the relevant section builder list and expand its SLOTS_* array — no
 * existing constants need renaming.
 *
 * Sections:
 *   SLOT_BANNER   - single header item (slot 4)
 *   SLOTS_TOP     - top feature row  {10, 12, 14, 16}
 *   SLOTS_MID     - mid feature row  {28, 30, 32, 34}
 *   SLOTS_QUICK   - quick-action row {46, 49, 52}
 */
public class MainMenuGui {

    private static final Component TITLE =
        LegacyComponentSerializer.legacySection().deserialize("§0✦ §b§lWALHALLA §8┃ §fNexus");

    // --- Section slot definitions -----------------------------------------------

    /** Single header banner. */
    static final int SLOT_BANNER = 4;

    /** Top feature row: Profile, Skills, Spells, Guild. */
    static final int[] SLOTS_TOP = {10, 12, 14, 16};

    /** Mid feature row: Party, Gloria, Daily, Economy. */
    static final int[] SLOTS_MID = {28, 30, 32, 34};

    /** Quick-action row: Branch (left), Close (center), Guide (right). */
    static final int[] SLOTS_QUICK = {46, 49, 52};

    // ----------------------------------------------------------------------------

    public static Gui build(Player player) {
        Gui gui = Gui.gui()
            .title(TITLE)
            .rows(6)
            .disableAllInteractions()
            .create();

        paintTheme(gui);

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);

        gui.setItem(SLOT_BANNER, new GuiItem(buildBanner(player, profile)));

        placeItems(gui, SLOTS_TOP,   buildTopSection(player, profile));
        placeItems(gui, SLOTS_MID,   buildMidSection(player));
        placeItems(gui, SLOTS_QUICK, buildQuickSection(player));

        return gui;
    }

    // --- Section builders -------------------------------------------------------

    /** SLOTS_TOP: Profile, Skills, Spells, Guild */
    private static List<GuiItem> buildTopSection(Player player, PlayerProfile profile) {
        List<GuiItem> items = new ArrayList<>();

        items.add(new GuiItem(
            buildProfile(player, profile),
            event -> CharacterSheetGui.build(player).open((Player) event.getWhoClicked())
        ));
        items.add(new GuiItem(
            buildSkills(player, profile),
            event -> CharacterSheetGui.build(player).open((Player) event.getWhoClicked())
        ));
        items.add(new GuiItem(
            buildSpells(player),
            event -> {
                Player p = (Player) event.getWhoClicked();
                SpellBookGui.build(p).open(p);
            }
        ));
        items.add(new GuiItem(
            buildGuild(player),
            event -> {
                Player p = (Player) event.getWhoClicked();
                GuildGui.build(p).open(p);
            }
        ));

        return items;
    }

    /** SLOTS_MID: Party, Gloria, Daily, Economy */
    private static List<GuiItem> buildMidSection(Player player) {
        List<GuiItem> items = new ArrayList<>();

        items.add(new GuiItem(
            buildParty(player),
            event -> {
                Player p = (Player) event.getWhoClicked();
                PartyGui.build(p).open(p);
            }
        ));
        items.add(new GuiItem(
            buildGloria(player),
            event -> {
                Player p = (Player) event.getWhoClicked();
                GloriaGui.build(p).open(p);
            }
        ));
        items.add(new GuiItem(
            buildDaily(player),
            event -> {
                Player p = (Player) event.getWhoClicked();
                DailyGui.build(p).open(p);
            }
        ));
        items.add(new GuiItem(
            buildEconomy(player),
            event -> {
                Player p = (Player) event.getWhoClicked();
                EconomyGui.build(p).open(p);
            }
        ));

        return items;
    }

    /** SLOTS_QUICK: Branch (left), Close (center), Guide (right) */
    private static List<GuiItem> buildQuickSection(Player player) {
        List<GuiItem> items = new ArrayList<>();

        items.add(new GuiItem(
            MenuUtil.item(Material.SMITHING_TABLE, MenuUtil.UI_BRANCH,
                "§e§lRamas y Ruta",
                MenuUtil.divider(),
                "§7Ajusta tu identidad de combate/oficio.",
                "§8Abre la selección y el estado actual.",
                "",
                "§fClick para abrir §e/branch"),
            event -> {
                Player p = (Player) event.getWhoClicked();
                p.closeInventory();
                p.performCommand("branch");
            }
        ));
        items.add(new GuiItem(
            MenuUtil.item(Material.BARRIER, MenuUtil.UI_CLOSE,
                "§c§lCerrar Nexus",
                "§8Vuelve cuando quieras."),
            event -> event.getWhoClicked().closeInventory()
        ));
        items.add(new GuiItem(
            MenuUtil.item(Material.WRITTEN_BOOK, MenuUtil.UI_GUIDE,
                "§b§lGuía Rápida",
                MenuUtil.divider(),
                "§7Resumen de controles, progresión y loop MMO.",
                "§8Ideal para volver a entrar en ritmo.",
                "",
                "§fClick para abrir §e/guide"),
            event -> {
                Player p = (Player) event.getWhoClicked();
                p.closeInventory();
                p.performCommand("guide");
            }
        ));

        return items;
    }

    // --- Helpers ----------------------------------------------------------------

    /** Places items[i] at slots[i], stopping when either list is exhausted. */
    private static void placeItems(Gui gui, int[] slots, List<GuiItem> items) {
        int limit = Math.min(slots.length, items.size());
        for (int i = 0; i < limit; i++) {
            gui.setItem(slots[i], items.get(i));
        }
    }

    // --- Theme ------------------------------------------------------------------

    private static void paintTheme(Gui gui) {
        GuiItem black = new GuiItem(MenuUtil.glass(DyeColor.BLACK, "§0 "));
        for (int i = 0; i < 54; i++) {
            gui.setItem(i, black);
        }

        // Neon frame.
        for (int col = 0; col < 9; col++) {
            GuiItem top = new GuiItem(MenuUtil.glass(col % 2 == 0 ? DyeColor.CYAN : DyeColor.LIGHT_BLUE, "§0 "));
            gui.setItem(col, top);
            gui.setItem(45 + col, top);
        }
        for (int row = 1; row <= 4; row++) {
            GuiItem side = new GuiItem(MenuUtil.glass(row % 2 == 0 ? DyeColor.LIGHT_BLUE : DyeColor.CYAN, "§0 "));
            gui.setItem(row * 9, side);
            gui.setItem(row * 9 + 8, side);
        }

        // Horizontal strips to break visual monotony.
        for (int i = 18; i < 27; i++) {
            gui.setItem(i, new GuiItem(MenuUtil.glass(i % 2 == 0 ? DyeColor.BLUE : DyeColor.BLACK, "§0 ")));
        }
        for (int i = 36; i < 45; i++) {
            gui.setItem(i, new GuiItem(MenuUtil.glass(i % 2 == 0 ? DyeColor.BLUE : DyeColor.BLACK, "§0 ")));
        }
    }

    // --- Item builders ----------------------------------------------------------

    private static ItemStack buildBanner(Player player, PlayerProfile profile) {
        List<String> lore = new ArrayList<>();
        lore.add("§7Centro de control de tu aventura.");
        lore.add(MenuUtil.divider());
        if (profile == null) {
            lore.add("§cPerfil aún cargando...");
        } else {
            lore.add("§7Jugador: §f" + player.getName());
            lore.add("§7Ramas activas: §f" + profile.getBranches().size() + "§8/4");
            lore.add("§6WCOIN: §f" + String.format("%,d", profile.getWcoin()));
            lore.add("§3WCRAFT: §f" + String.format("%,d", profile.getWcraft()));
        }
        lore.add("");
        lore.add("§8Tip: usa /menu + /rpg para moverte rápido.");
        return MenuUtil.item(Material.NETHER_STAR, MenuUtil.UI_BANNER, "§b§lWalhalla Nexus", lore);
    }

    private static ItemStack buildProfile(Player player, PlayerProfile profile) {
        List<String> lore = new ArrayList<>();
        if (profile == null) {
            lore.add("§cPerfil no cargado.");
        } else {
            lore.add("§7Nombre: §f" + player.getName());
            lore.add("§7Ramas: §f" + profile.getBranches().size() + " §8/ 4");
            String weaponKey = WalhallaAPI.get().getWeaponPath().getWeaponKey(player.getInventory().getItemInMainHand());
            lore.add("§7Arma activa: " + (weaponKey != null ? "§e" + weaponKey : "§8sin arma"));
            lore.add("§7Salud: §c" + String.format("%.1f", player.getHealth()));
        }
        lore.add("");
        lore.add("§fClick para abrir ficha completa");
        return MenuUtil.item(Material.PLAYER_HEAD, MenuUtil.UI_PROFILE, "§6§lPerfil", lore);
    }

    private static ItemStack buildSkills(Player player, PlayerProfile profile) {
        List<String> lore = new ArrayList<>();
        Plugin skillsPlugin = player.getServer().getPluginManager().getPlugin("WalhallaSkills");
        if (skillsPlugin instanceof walhalla.mmo.skills.WalhallaSkillsPlugin sp) {
            String weaponKey = WalhallaAPI.get().getWeaponPath().getWeaponKey(player.getInventory().getItemInMainHand());
            if (weaponKey == null) {
                lore.add("§7Sostén un arma para ver slots.");
            } else {
                String sub = sp.getSkillEngine().getSubramaManager().getSubrama(player.getUniqueId(), weaponKey);
                lore.add("§7Arma: §e" + weaponKey);
                lore.add("§7Subrama: " + (sub != null ? "§a" + sub : "§8sin subrama"));
                lore.add(MenuUtil.divider());
                for (walhalla.mmo.skills.model.SkillSlot slot : walhalla.mmo.skills.model.SkillSlot.values()) {
                    var skill = sp.getSkillEngine().getRegistry().resolve(weaponKey, slot, sub);
                    lore.add(slotLabel(slot) + " §f" + (skill != null ? skill.displayName : "§8bloqueado"));
                }
            }
        } else {
            lore.add("§8WalhallaSkills no está activo.");
        }
        lore.add("");
        lore.add("§fClick para abrir build y afinidad");
        return MenuUtil.item(Material.IRON_SWORD, MenuUtil.UI_SKILLS, "§a§lHabilidades", lore);
    }

    private static String slotLabel(walhalla.mmo.skills.model.SkillSlot slot) {
        return switch (slot) {
            case SLOT_1 -> "§e[Q]";
            case SLOT_2 -> "§e[F]";
            case SLOT_3 -> "§e[Snk+R]";
            case SLOT_4 -> "§e[Shft+F]";
        };
    }

    private static ItemStack buildSpells(Player player) {
        List<String> lore = new ArrayList<>();
        Plugin spellsPlugin = player.getServer().getPluginManager().getPlugin("WalhallaSpells");
        if (spellsPlugin instanceof walhalla.mmo.spells.WalhallaSpellsPlugin sp) {
            int mana = sp.getManaManager().getMana(player.getUniqueId());
            int maxMana = sp.getManaManager().getMaxMana(player.getUniqueId());
            lore.add("§bManá: §f" + mana + "§8/§b" + maxMana);
            lore.add(MenuUtil.progressBar(mana, maxMana, 16, "§b", "§8"));
            lore.add(MenuUtil.divider());
            for (walhalla.mmo.spells.model.SpellSchool school : walhalla.mmo.spells.model.SpellSchool.values()) {
                long count = sp.getSpellRegistry().getBySchool(school).size();
                lore.add(school.color + school.name() + " §8— §f" + count);
            }
        } else {
            lore.add("§8WalhallaSpells no está activo.");
        }
        lore.add("");
        lore.add("§fClick para abrir grimorio");
        return MenuUtil.item(Material.BLAZE_ROD, MenuUtil.UI_SPELLS, "§d§lHechizos", lore);
    }

    private static ItemStack buildGuild(Player player) {
        List<String> lore = new ArrayList<>();
        Plugin guildsPlugin = player.getServer().getPluginManager().getPlugin("WalhallaGuilds");
        if (guildsPlugin instanceof walhalla.mmo.guilds.WalhallaGuildsPlugin gp) {
            var guild = gp.getGuildManager().getGuildOf(player.getUniqueId());
            if (guild == null) {
                lore.add("§7No perteneces a ningún gremio.");
                lore.add("§8Usa §e/guild create <nombre>");
            } else {
                lore.add("§7Gremio: §e" + guild.getName());
                lore.add("§7Miembros: §f" + guild.getMembers().size());
                lore.add("§6Banco: §f" + String.format("%,d", guild.getBankWcoin()) + " WCOIN");
            }
        } else {
            lore.add("§8WalhallaGuilds no está activo.");
        }
        lore.add("");
        lore.add("§fClick para ver roster y estado");
        return MenuUtil.item(Material.WHITE_BANNER, MenuUtil.UI_GUILD, "§b§lGremio", lore);
    }

    private static ItemStack buildParty(Player player) {
        List<String> lore = new ArrayList<>();
        Plugin partyPlugin = player.getServer().getPluginManager().getPlugin("WalhallaParty");
        if (partyPlugin instanceof walhalla.mmo.party.WalhallaPartyPlugin pp) {
            var party = pp.getPartyManager().getParty(player.getUniqueId());
            if (party == null) {
                lore.add("§7No estás en ningún grupo.");
                lore.add("§8Usa §e/party invite <jugador>");
            } else {
                lore.add("§7Líder: §f" + player.getServer().getOfflinePlayer(party.getLeader()).getName());
                lore.add("§7Miembros: §f" + party.getMembers().size());
                lore.add(MenuUtil.divider());
                party.getMembers().stream().limit(4).forEach(uuid -> {
                    String name = player.getServer().getOfflinePlayer(uuid).getName();
                    lore.add("§8• §f" + (name != null ? name : uuid.toString().substring(0, 8)));
                });
                if (party.getMembers().size() > 4) {
                    lore.add("§8• ...");
                }
            }
        } else {
            lore.add("§8WalhallaParty no está activo.");
        }
        lore.add("");
        lore.add("§fClick para acciones de grupo");
        return MenuUtil.item(Material.EMERALD, MenuUtil.UI_PARTY, "§a§lGrupo", lore);
    }

    private static ItemStack buildGloria(Player player) {
        List<String> lore = new ArrayList<>();
        Plugin eventsPlugin = player.getServer().getPluginManager().getPlugin("WalhallaEvents");
        if (eventsPlugin instanceof walhalla.mmo.events.WalhallaEventsPlugin ep) {
            long gloria = ep.getGloriaManager().getGloria(player.getUniqueId());
            var rank = walhalla.mmo.events.gloria.GloriaRank.fromGloria(gloria);
            lore.add("§7Gloria: §6" + String.format("%,d", gloria));
            lore.add("§7Rango: " + (rank.color != null ? rank.color : "§7") + rank.name());
            if (rank.ordinal() < walhalla.mmo.events.gloria.GloriaRank.values().length - 1) {
                var next = walhalla.mmo.events.gloria.GloriaRank.values()[rank.ordinal() + 1];
                long diff = next.threshold - gloria;
                lore.add("§8Faltan §e" + String.format("%,d", Math.max(0L, diff)) + " §8para " + next.name());
            }
        } else {
            lore.add("§8WalhallaEvents no está activo.");
        }
        lore.add("");
        lore.add("§fClick para ver escalera de rangos");
        return MenuUtil.item(Material.GOLDEN_SWORD, MenuUtil.UI_GLORIA, "§6§lGloria", lore);
    }

    private static ItemStack buildDaily(Player player) {
        List<String> lore = new ArrayList<>();
        Plugin eventsPlugin = player.getServer().getPluginManager().getPlugin("WalhallaEvents");
        if (eventsPlugin instanceof walhalla.mmo.events.WalhallaEventsPlugin ep) {
            var rec = ep.getDailyManager().getOrCreate(player.getUniqueId());
            if (rec == null) {
                lore.add("§8Sin objetivo para hoy.");
            } else {
                lore.add("§7Objetivo: §e" + rec.objectiveType());
                lore.add("§7Progreso: §f" + rec.progress() + "§8/§f" + rec.target());
                lore.add(MenuUtil.progressBar(rec.progress(), rec.target(), 14, "§e", "§8"));
                if (rec.claimed()) {
                    lore.add("§aRecompensa ya reclamada");
                } else if (rec.progress() >= rec.target()) {
                    lore.add("§aLista para reclamar");
                }
            }
        } else {
            lore.add("§8WalhallaEvents no está activo.");
        }
        lore.add("");
        lore.add("§fClick para abrir panel diario");
        return MenuUtil.item(Material.BOOK, MenuUtil.UI_DAILY, "§e§lObjetivos", lore);
    }

    private static ItemStack buildEconomy(Player player) {
        List<String> lore = new ArrayList<>();
        long wcoin = WalhallaAPI.get().getEconomy().getWcoin(player);
        lore.add("§6WCOIN: §f" + String.format("%,d", wcoin));
        lore.add(MenuUtil.divider());
        lore.add("§8Mercado, dungeons y progresión.");
        lore.add("§fClick para abrir economía");
        return MenuUtil.item(Material.GOLD_INGOT, MenuUtil.UI_ECON, "§6§lEconomía", lore);
    }
}
