package walhalla.mmo.professions.crafting;

import walhalla.mmo.core.api.player.Branch;

public final class CraftingStation {

    private final String id;
    private final String displayName;
    private final Branch branch;

    public CraftingStation(String id, String displayName, Branch branch) {
        this.id = id;
        this.displayName = displayName;
        this.branch = branch;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Branch getBranch() {
        return branch;
    }
}
