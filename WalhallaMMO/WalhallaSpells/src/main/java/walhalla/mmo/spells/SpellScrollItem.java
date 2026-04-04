package walhalla.mmo.spells;

import walhalla.mmo.spells.model.SpellDefinition;
import walhalla.mmo.spells.model.SpellSchool;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Optional;

/**
 * Factory and validator for Spell Scroll items.
 * A scroll is a PAPER item with PDC key "spell_scroll_id" = spellId.
 * One-time use: consumed on right-click cast.
 */
public class SpellScrollItem {

    private final NamespacedKey KEY_SPELL_ID;

    public SpellScrollItem(Plugin plugin) {
        this.KEY_SPELL_ID = new NamespacedKey(plugin, "spell_scroll_id");
    }

    // ── Factory ───────────────────────────────────────────────────────────────

    public ItemStack create(SpellDefinition spell) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(spell.school.color + "Pergamino: " + spell.displayName);
        meta.setLore(List.of(
            "§7" + spell.description,
            "§8──────────────────",
            "§7Escuela: " + spell.school.color + spell.school.name(),
            spell.manaCost > 0 ? "§bCoste de maná: §f" + spell.manaCost : "§7Sin coste de maná",
            "§7Cooldown: §f" + (spell.cooldownTicks / 20) + "s",
            "§8──────────────────",
            "§eUso único — click derecho para lanzar"
        ));
        meta.getPersistentDataContainer().set(KEY_SPELL_ID, PersistentDataType.STRING, spell.id);
        item.setItemMeta(meta);
        return item;
    }

    // ── Validator ─────────────────────────────────────────────────────────────

    public boolean isScroll(ItemStack item) {
        if (item == null || item.getType() != Material.PAPER) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(KEY_SPELL_ID, PersistentDataType.STRING);
    }

    /** Returns the spell ID stored in the scroll, or empty if not a scroll. */
    public Optional<String> getSpellId(ItemStack item) {
        if (!isScroll(item)) return Optional.empty();
        ItemMeta meta = item.getItemMeta();
        String id = meta.getPersistentDataContainer().get(KEY_SPELL_ID, PersistentDataType.STRING);
        return Optional.ofNullable(id);
    }

    /** School color from the stored spell definition. Used for display only. */
    public static String schoolColor(SpellSchool school) {
        return school.color;
    }
}
