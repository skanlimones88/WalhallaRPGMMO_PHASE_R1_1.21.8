package walhalla.mmo.combat.damage;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import walhalla.mmo.combat.api.Element;
import walhalla.mmo.combat.api.StatusEffect;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Reads/writes elemental data stored in item PDC.
 * Elements are stored as a comma-separated string: "FUEGO,RAYO"
 */
public class WeaponDamageProfile {

    private static final String PDC_ELEMENTS_KEY = "walhalla_elements";
    private final NamespacedKey elementsKey;

    public WeaponDamageProfile(NamespacedKey elementsKey) {
        this.elementsKey = elementsKey;
    }

    /** Read elements from item PDC. Returns empty set if none. */
    public Set<Element> getElements(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return Collections.emptySet();
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String raw = pdc.get(elementsKey, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) return Collections.emptySet();

        Set<Element> result = EnumSet.noneOf(Element.class);
        for (String part : raw.split(",")) {
            try { result.add(Element.valueOf(part.trim())); }
            catch (IllegalArgumentException ignored) {}
        }
        return result;
    }

    /** Write elements to item PDC. Pass empty set to clear. */
    public void setElements(ItemStack item, Set<Element> elements) {
        if (item == null) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;

        if (elements.isEmpty()) {
            meta.getPersistentDataContainer().remove(elementsKey);
        } else {
            String value = String.join(",", elements.stream().map(Element::name).toList());
            meta.getPersistentDataContainer().set(elementsKey, PersistentDataType.STRING, value);
        }
        item.setItemMeta(meta);
    }

    /**
     * Compute combined element status for a set of elements.
     * Uses the first valid combination found (max 1 per weapon, by design).
     */
    public StatusEffect getCombinedStatus(Set<Element> elements) {
        if (elements.size() < 2) return null;
        Element[] arr = elements.toArray(new Element[0]);
        for (int i = 0; i < arr.length; i++) {
            for (int j = i + 1; j < arr.length; j++) {
                StatusEffect combined = Element.combine(arr[i], arr[j]);
                if (combined != null) return combined;
            }
        }
        return null;
    }
}
