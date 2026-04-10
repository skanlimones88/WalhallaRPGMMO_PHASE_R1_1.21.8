package walhalla.mmo.core.managers;

import net.kyori.adventure.text.Component;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.core.api.events.BranchSelectionEvent;
import walhalla.mmo.core.api.events.BranchXPGainEvent;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.util.Set;

public class BranchManager {

    private final PlayerDataManager dataManager;
    private final XPManager xpManager;
    private final Plugin plugin;

    public BranchManager(PlayerDataManager dataManager, XPManager xpManager, Plugin plugin) {
        this.dataManager = dataManager;
        this.xpManager   = xpManager;
        this.plugin      = plugin;
    }

    /**
     * Select the initial branches for a player (exactly 4 branches, one-time only).
     * Returns false if already selected or count is invalid.
     */
    public boolean selectBranches(Player player, Set<Branch> branches) {
        if (branches.size() != 4) return false;

        PlayerProfile profile = dataManager.get(player);
        if (profile == null || profile.hasBranchesSelected()) return false;

        BranchSelectionEvent event = new BranchSelectionEvent(player, branches);
        player.getServer().getPluginManager().callEvent(event);
        if (event.isCancelled()) return false;

        if (!profile.selectBranches(branches)) return false;
        player.sendMessage("§6[Walhalla] §aBranches selected! Your path begins now.");
        return true;
    }

    /**
     * Grant XP to a player for a specific branch.
     *
     * <p>Flow:
     * <ol>
     *   <li>Fire BranchXPGainEvent (cancellable, amount modifiable by other plugins).</li>
     *   <li>Delegate to XPManager — enforces anti-grind, XP cap, level-up detection.</li>
     *   <li>If XPManager returns a LevelUpEvent, trigger visual/audio feedback.</li>
     * </ol>
     */
    public void grantXP(Player player, Branch branch, long amount) {
        grantXPChecked(player, branch, amount);
    }

    public boolean grantXPChecked(Player player, Branch branch, long amount) {
        PlayerProfile profile = dataManager.get(player);
        if (profile == null || !profile.hasBranch(branch)) return false;

        BranchXPGainEvent event = new BranchXPGainEvent(player, branch, amount);
        player.getServer().getPluginManager().callEvent(event);
        if (event.isCancelled() || event.getAmount() <= 0L) return false;

        // XPManager enforces anti-grind burst window, hard cap, and level-up detection.
        XPManager.LevelUpEvent levelUp = xpManager.addBranchXP(profile, branch, event.getAmount());
        if (levelUp != null) {
            handleLevelUp(player, profile, levelUp);
        }
        return true;
    }

    /**
     * Admin: force-add a branch (e.g. unlock 5th branch via command).
     */
    public void adminAddBranch(Player player, Branch branch) {
        PlayerProfile profile = dataManager.get(player);
        if (profile == null) return;
        profile.addBranch(branch);
    }

    // ── Level-up visual feedback ───────────────────────────────────────────────

    private void handleLevelUp(Player player, PlayerProfile profile, XPManager.LevelUpEvent levelUp) {
        int    newLevel   = levelUp.getNewLevel();
        String branchName = levelUp.getBranch().getDisplayName();

        // Title — distinguish single vs multi-level jump
        String mainTitle = levelUp.isMultiLevelUp()
            ? "§6§lNIVEL " + levelUp.getPreviousLevel() + " §7→ §6§l" + newLevel
            : "§6§lNIVEL " + newLevel;
        String subtitle = "§f" + branchName + " §8— §7sigue avanzando";

        player.sendTitle(mainTitle, subtitle, 5, 60, 20);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);

        // Milestone rewards at levels 10 / 25 / 50
        if (newLevel == 10 || newLevel == 25 || newLevel == 50) {
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 0.8f);
            player.sendMessage(
                "§6§l[Walhalla] §e¡Hito! §f" + branchName + " §6ha alcanzado el nivel §e" + newLevel + "§6.");
        }

        // Action bar: XP remaining to next level
        int xpToNext = xpManager.getXPToNextBranchLevel(profile, levelUp.getBranch());
        String actionBar = newLevel >= XPManager.MAX_BRANCH_LEVEL
            ? "§6" + branchName + " §8— §f§lNIVEL MÁXIMO"
            : "§6" + branchName + " §7Nv.§e" + newLevel + " §8| §f" + xpToNext + " §7XP al siguiente nivel";

        player.sendActionBar(Component.text(actionBar));
    }
}
