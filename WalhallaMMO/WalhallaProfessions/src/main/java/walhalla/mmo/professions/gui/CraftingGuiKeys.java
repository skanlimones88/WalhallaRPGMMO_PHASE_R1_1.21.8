package walhalla.mmo.professions.gui;

import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;

final class CraftingGuiKeys {

    static final PersistentDataType<Integer, Integer> INT = PersistentDataType.INTEGER;
    static final NamespacedKey AMOUNT_KEY = new NamespacedKey("walhalla-professions", "craft_amount");

    private CraftingGuiKeys() {
    }
}
