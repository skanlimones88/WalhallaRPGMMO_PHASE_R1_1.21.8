package walhalla.mmo.professions.commands;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.professions.managers.RepairManager;

public class RepairCommand implements CommandExecutor {

    private final RepairManager repairManager;

    public RepairCommand(RepairManager repairManager) {
        this.repairManager = repairManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage("§cPlayer only."); return true; }

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) { player.sendMessage("§cProfile not loaded."); return true; }

        // Show cost preview if "check" arg
        if (args.length > 0 && args[0].equalsIgnoreCase("check")) {
            var item = player.getInventory().getItemInMainHand();
            if (item.getType().isAir()) { player.sendMessage("§cHold an item to check repair cost."); return true; }
            long cost = repairManager.getRepairCost(item.getType(), profile, profile.hasBranch(Branch.HERRERO));
            player.sendMessage("§6[Repair] §eCost: §f" + cost + " WCRAFT §7(you have: " + profile.getWcraft() + ")");
            return true;
        }

        RepairManager.RepairResult result = repairManager.repair(player);
        switch (result) {
            case SUCCESS             -> player.sendMessage("§a[Repair] §fItem repaired successfully.");
            case ALREADY_FULL        -> player.sendMessage("§e[Repair] §fItem is already at full durability.");
            case NOT_REPAIRABLE      -> player.sendMessage("§c[Repair] §fThat item cannot be repaired.");
            case NEEDS_HERRERO       -> player.sendMessage("§c[Repair] §fThis item is broken (0%). Only a §6HERRERO §fcan repair it.");
            case INSUFFICIENT_WCRAFT -> {
                long cost = repairManager.getRepairCost(
                    player.getInventory().getItemInMainHand().getType(),
                    profile, profile.hasBranch(Branch.HERRERO));
                player.sendMessage("§c[Repair] §fNot enough WCRAFT. Need §e" + cost
                    + " §f— you have §e" + profile.getWcraft());
            }
        }
        return true;
    }
}
