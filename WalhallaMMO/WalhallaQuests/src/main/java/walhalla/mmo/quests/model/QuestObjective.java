package walhalla.mmo.quests.model;

/**
 * A single task within a quest.
 * target: entity/item/weapon key depending on type. "any" = any target qualifies.
 */
public record QuestObjective(
    ObjectiveType type,
    String        target,
    int           required,
    String        description
) {
    public String formatProgress(int current) {
        return "§7" + description + ": §f" + Math.min(current, required) + "§8/§f" + required;
    }
}
