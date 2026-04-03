package walhalla.mmo.menu;

import dev.triumphteam.gui.guis.Gui;
import dev.triumphteam.gui.guis.GuiItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import walhalla.mmo.spells.SpellRegistry;
import walhalla.mmo.spells.WalhallaSpellsPlugin;
import walhalla.mmo.spells.model.SpellDefinition;
import walhalla.mmo.spells.model.SpellSchool;

import java.util.ArrayList;
import java.util.List;

/**
 * 54-slot spell browser.
 */
public class SpellBookGui {

    private static final Component TITLE =
        LegacyComponentSerializer.legacySection().deserialize("§0✦ §d§lGrimorio Arcano");

    public static Gui build(Player player) {
        Gui gui = Gui.gui()
            .title(TITLE)
            .rows(6)
            .disableAllInteractions()
            .create();

        paintTheme(gui);

        var plugin = player.getServer().getPluginManager().getPlugin("WalhallaSpells");
        if (!(plugin instanceof WalhallaSpellsPlugin sp)) {
            gui.setItem(22, new GuiItem(MenuUtil.item(Material.BARRIER, "§cWalhallaSpells no disponible")));
            gui.setItem(49, new GuiItem(
                MenuUtil.item(Material.ARROW, MenuUtil.UI_BACK, "§7← Volver al Nexus"),
                event -> {
                    Player p = (Player) event.getWhoClicked();
                    MainMenuGui.build(p).open(p);
                }
            ));
            return gui;
        }

        int mana = sp.getManaManager().getMana(player.getUniqueId());
        int maxMana = sp.getManaManager().getMaxMana(player.getUniqueId());
        gui.setItem(4, new GuiItem(MenuUtil.item(Material.AMETHYST_SHARD, MenuUtil.UI_SPELLS,
            "§d§lCanal Arcano",
            "§bManá: §f" + mana + "§8/§b" + maxMana,
            MenuUtil.progressBar(mana, maxMana, 16, "§b", "§8"),
            "",
            "§8La afinidad de arma influye en hechizos.")));

        SpellRegistry registry = sp.getSpellRegistry();
        int baseSlot = 0;
        for (SpellSchool school : SpellSchool.values()) {
            if (baseSlot >= 45) {
                break;
            }

            List<SpellDefinition> spells = registry.getBySchool(school);
            gui.setItem(baseSlot, new GuiItem(MenuUtil.item(
                schoolHeaderMaterial(school),
                school.color + "§l" + school.name(),
                "§7Hechizos disponibles: §f" + spells.size()
            )));

            int slot = baseSlot + 1;
            for (SpellDefinition spell : spells) {
                if (slot >= baseSlot + 9) {
                    break;
                }
                gui.setItem(slot++, new GuiItem(spellIcon(spell)));
            }
            while (slot < baseSlot + 9) {
                gui.setItem(slot++, new GuiItem(MenuUtil.glass(DyeColor.BLACK, "§0 ")));
            }
            baseSlot += 9;
        }

        for (int i = 45; i < 54; i++) {
            gui.setItem(i, new GuiItem(MenuUtil.glass(i % 2 == 0 ? DyeColor.GRAY : DyeColor.CYAN, "§0 ")));
        }
        gui.setItem(49, new GuiItem(
            MenuUtil.item(Material.ARROW, MenuUtil.UI_BACK, "§7← Volver al Nexus"),
            event -> {
                Player p = (Player) event.getWhoClicked();
                MainMenuGui.build(p).open(p);
            }
        ));

        return gui;
    }

    private static void paintTheme(Gui gui) {
        GuiItem black = new GuiItem(MenuUtil.glass(DyeColor.BLACK, "§0 "));
        for (int i = 0; i < 54; i++) {
            gui.setItem(i, black);
        }

        for (int col = 0; col < 9; col++) {
            GuiItem frame = new GuiItem(MenuUtil.glass(col % 2 == 0 ? DyeColor.GRAY : DyeColor.CYAN, "§0 "));
            gui.setItem(col, frame);
            gui.setItem(45 + col, frame);
        }
    }

    private static Material schoolHeaderMaterial(SpellSchool school) {
        return switch (school) {
            case FUEGO -> Material.BLAZE_POWDER;
            case HIELO -> Material.SNOWBALL;
            case RAYO -> Material.LIGHTNING_ROD;
            case ARCANO -> Material.AMETHYST_CLUSTER;
        };
    }

    private static ItemStack spellIcon(SpellDefinition spell) {
        List<String> lore = new ArrayList<>();
        lore.add("§7" + spell.description);
        lore.add(MenuUtil.divider());
        lore.add("§7Escuela: " + spell.school.color + spell.school.name());
        lore.add(spell.manaCost > 0 ? "§bCosto: §f" + spell.manaCost + " MP" : "§7Sin coste de maná");
        lore.add("§7Cooldown: §f" + (spell.cooldownTicks / 20) + "s");
        lore.add("§7Tier mínimo: §f" + spell.minAffinityTier);
        if (spell.scrollable) {
            lore.add("§eDisponible en pergamino");
        }
        return MenuUtil.item(Material.ENCHANTED_BOOK, spell.school.color + spell.displayName, lore);
    }
}
