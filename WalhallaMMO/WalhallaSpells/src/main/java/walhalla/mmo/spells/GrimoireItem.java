package walhalla.mmo.spells;

import walhalla.mmo.spells.model.SpellDefinition;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Optional;

/**
 * Factory and validator for Grimoire items.
 * A Grimoire is an ENCHANTED_BOOK bound to a specific non-scrollable spell.
 * Persistent — NOT consumed on use.
 * Given via /spell give <id> to admins (auto-selects grimoire when spell.scrollable=false).
 */
public class GrimoireItem {

    private final NamespacedKey KEY_SPELL_ID;

    public GrimoireItem(Plugin plugin) {
        this.KEY_SPELL_ID = new NamespacedKey(plugin, "grimoire_spell_id");
    }

    // ── Factory ───────────────────────────────────────────────────────────────

    public ItemStack create(SpellDefinition spell) {
        ItemStack item = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer legacy =
            net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection();

        meta.displayName(legacy.deserialize(
            spell.school.color + "§lGrimorio: §r" + spell.school.color + spell.displayName)
            .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));

        meta.addEnchant(Enchantment.UNBREAKING, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);

        List<net.kyori.adventure.text.Component> lore = List.of(
            legacy.deserialize("§7" + spell.description)
                .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false),
            legacy.deserialize("§8──────────────────")
                .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false),
            legacy.deserialize("§7Escuela: " + spell.school.color + spell.school.name())
                .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false),
            legacy.deserialize(spell.manaCost > 0
                    ? "§bCoste de maná: §f" + spell.manaCost + " MP"
                    : "§7Sin coste de maná")
                .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false),
            legacy.deserialize("§7Cooldown: §f" + (spell.cooldownTicks / 20) + "s")
                .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false),
            legacy.deserialize("§7Afinidad STAFF requerida: §fTier " + spell.minAffinityTier + "+")
                .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false),
            legacy.deserialize("§8──────────────────")
                .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false),
            legacy.deserialize("§aGrimorio §7— persistente, no se consume al usar")
                .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)
        );
        meta.lore(lore);

        meta.getPersistentDataContainer().set(KEY_SPELL_ID, PersistentDataType.STRING, spell.id);
        item.setItemMeta(meta);
        return item;
    }

    // ── Validator ─────────────────────────────────────────────────────────────

    public boolean isGrimoire(ItemStack item) {
        if (item == null || item.getType() != Material.ENCHANTED_BOOK) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(KEY_SPELL_ID, PersistentDataType.STRING);
    }

    public Optional<String> getSpellId(ItemStack item) {
        if (!isGrimoire(item)) return Optional.empty();
        String id = item.getItemMeta().getPersistentDataContainer().get(KEY_SPELL_ID, PersistentDataType.STRING);
        return Optional.ofNullable(id);
    }
}