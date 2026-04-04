package walhalla.mmo.quests.model;

public enum ObjectiveType {
    KILL_MOB,        // target = EntityType name (e.g. ZOMBIE), amount = count
    GATHER_ITEM,     // target = Material name (e.g. IRON_ORE), amount = count
    REACH_AFFINITY,  // target = weaponKey (e.g. SWORD), amount = tier required
    COMPLETE_DUNGEON,// target = dungeon id or "any", amount = times
    KILL_BOSS,       // target = boss id or "any", amount = times
    EARN_WCOIN       // target = "any", amount = total to earn
}
