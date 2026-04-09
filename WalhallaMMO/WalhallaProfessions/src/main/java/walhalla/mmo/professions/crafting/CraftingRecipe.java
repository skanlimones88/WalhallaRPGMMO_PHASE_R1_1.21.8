package walhalla.mmo.professions.crafting;

import org.bukkit.Material;
import walhalla.mmo.core.api.player.Branch;

import java.util.Collections;
import java.util.Map;

public final class CraftingRecipe {

    private final String id;
    private final String stationId;
    private final Branch branch;
    private final int tier;
    private final Material outputMaterial;
    private final int outputAmount;
    private final Map<Material, Integer> inputs;
    private final long wcraftCost;
    private final int branchXpReward;
    private final long wcraftReward;

    public CraftingRecipe(String id,
                          String stationId,
                          Branch branch,
                          int tier,
                          Material outputMaterial,
                          int outputAmount,
                          Map<Material, Integer> inputs,
                          long wcraftCost,
                          int branchXpReward,
                          long wcraftReward) {
        this.id = id;
        this.stationId = stationId;
        this.branch = branch;
        this.tier = tier;
        this.outputMaterial = outputMaterial;
        this.outputAmount = outputAmount;
        this.inputs = Collections.unmodifiableMap(inputs);
        this.wcraftCost = wcraftCost;
        this.branchXpReward = branchXpReward;
        this.wcraftReward = wcraftReward;
    }

    public String getId() { return id; }
    public String getStationId() { return stationId; }
    public Branch getBranch() { return branch; }
    public int getTier() { return tier; }
    public Material getOutputMaterial() { return outputMaterial; }
    public int getOutputAmount() { return outputAmount; }
    public Map<Material, Integer> getInputs() { return inputs; }
    public long getWcraftCost() { return wcraftCost; }
    public int getBranchXpReward() { return branchXpReward; }
    public long getWcraftReward() { return wcraftReward; }
}
