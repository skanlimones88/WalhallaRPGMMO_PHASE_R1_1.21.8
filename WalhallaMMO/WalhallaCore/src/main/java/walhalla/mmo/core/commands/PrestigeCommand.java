package walhalla.mmo.core.commands;

import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import walhalla.mmo.core.api.ManaProvider;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.managers.PlayerDataManager;
import walhalla.mmo.core.managers.XPManager;

import java.util.Collections;
import java.util.List;

/**
 * Endgame loop command.
 * /prestige         -> shows status and requirements
 * /prestige confirm -> performs voluntary reset and increases prestige
 */
public class PrestigeCommand implements CommandExecutor, TabCompleter {

    private static final long PRESTIGE_STIPEND_WCOIN = 2_500L;

    private final PlayerDataManager dataManager;
    private final XPManager xpManager;

    public PrestigeCommand(PlayerDataManager dataManager, XPManager xpManager) {
        this.dataManager = dataManager;
        this.xpManager = xpManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cPlayers only.");
            return true;
        }

        PlayerProfile profile = dataManager.get(player);
        if (profile == null) {
            player.sendMessage("§cProfile not loaded yet.");
            return true;
        }

        int highestCombat = highestCombatLevel(profile);
        if (args.length == 0) {
            player.sendMessage("§6=== Prestige ===");
            player.sendMessage("§7Prestige level: §e" + profile.getPrestigeLevel());
            player.sendMessage("§7Highest combat branch level: §e" + highestCombat + "§7/§e" + XPManager.MAX_BRANCH_LEVEL);
            player.sendMessage("§7Prestige resets combat XP, skill XP and weapon affinity.");
            player.sendMessage("§7Reward: §e+" + PRESTIGE_STIPEND_WCOIN + " WCOIN §7and permanent prestige rank.");
            player.sendMessage("§eUse /prestige confirm §eto proceed.");
            return true;
        }

        if (!args[0].equalsIgnoreCase("confirm")) {
            player.sendMessage("§eUsage: /prestige [confirm]");
            return true;
        }

        if (highestCombat < XPManager.MAX_BRANCH_LEVEL) {
            player.sendMessage("§cYou need at least one combat branch at level "
                + XPManager.MAX_BRANCH_LEVEL + " to prestige.");
            return true;
        }

        // Voluntary endgame reset.
        for (Branch branch : Branch.values()) {
            if (!branch.isCombat()) continue;
            if (!profile.hasBranch(branch)) continue;
            profile.setBranchXP(branch, 0L);
        }
        profile.resetAllWeaponAffinity();
        profile.resetAllSkillXP();
        profile.incrementPrestige();
        profile.depositWcoin(PRESTIGE_STIPEND_WCOIN);

        // Notify dependent systems (mana recalculates with affinity tier 0)
        ManaProvider mana = WalhallaAPI.get().getManaProvider();
        if (mana != null) mana.onPrestige(player.getUniqueId());

        player.sendTitle("§d§lPRESTIGE " + profile.getPrestigeLevel(), "§7New cycle begins", 10, 50, 15);
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 0.8f);
        player.sendMessage("§d[Prestige] §fCombat progression reset complete.");
        player.sendMessage("§d[Prestige] §fYou received §e+" + PRESTIGE_STIPEND_WCOIN + " WCOIN§f.");
        return true;
    }

    private int highestCombatLevel(PlayerProfile profile) {
        int max = 0;
        for (Branch branch : Branch.values()) {
            if (!branch.isCombat()) continue;
            if (!profile.hasBranch(branch)) continue;
            max = Math.max(max, xpManager.getBranchLevel(profile, branch));
        }
        return max;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("confirm");
        return Collections.emptyList();
    }
}
