package walhalla.mmo.menu.shop;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

final class BlacksmithSellSelection {
    private final LinkedHashSet<Integer> selectedSlots = new LinkedHashSet<>();

    boolean isSelected(int slot) {
        return selectedSlots.contains(slot);
    }

    void toggle(int slot) {
        if (!selectedSlots.remove(slot)) {
            selectedSlots.add(slot);
        }
    }

    void clear() {
        selectedSlots.clear();
    }

    int count() {
        return selectedSlots.size();
    }

    Set<Integer> slots() {
        return Collections.unmodifiableSet(selectedSlots);
    }
}
