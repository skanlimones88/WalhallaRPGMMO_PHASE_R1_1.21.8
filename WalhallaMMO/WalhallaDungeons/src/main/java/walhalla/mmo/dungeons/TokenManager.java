package walhalla.mmo.dungeons;

import walhalla.mmo.dungeons.db.DungeonDatabase;
import walhalla.mmo.dungeons.model.DungeonSession;
import walhalla.mmo.dungeons.model.DungeonType;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.integration.IntegrationBus;
import walhalla.mmo.zones.api.ZoneType;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.UUID;
import java.util.function.Consumer;
import java.util.ArrayList;
import java.util.List;

/**
 * Distributes tokens and WCOIN on dungeon clear.
 * First weekly clear of a dungeon gives double tokens.
 */
public class TokenManager {

    private final DungeonDatabase db;
    private final Plugin plugin;

    public TokenManager(DungeonDatabase db, Plugin plugin) {
        this.db = db;
        this.plugin = plugin;
    }

    public long getTokens(UUID uuid) { return db.getTokens(uuid); }
    public boolean spendTokens(UUID uuid, long amount) { return db.spendTokens(uuid, amount); }

    public void getTokensAsync(UUID uuid, Consumer<Long> callback) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            long tokens = db.getTokens(uuid);
            plugin.getServer().getScheduler().runTask(plugin, () -> callback.accept(tokens));
        });
    }

    public void rewardDirect(Player player, int wcoin, int tokens, String reason) {
        if (player == null) return;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            db.addTokens(player.getUniqueId(), Math.max(0, tokens));
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (wcoin > 0) {
                    WalhallaAPI.get().getEconomy().awardWcoin(player, wcoin, reason == null ? "dungeon_reward" : reason);
                }
                if (tokens > 0) {
                    player.sendMessage("§b+" + tokens + " dungeon tokens");
                }
                if (wcoin > 0) {
                    player.sendMessage("§e+" + wcoin + " WCOIN");
                }
            });
        });
    }

    /**
     * Called when a dungeon session is cleared.
     * Rewards each participant.
     */
    public void rewardClear(DungeonSession session) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            var def  = session.getDef();
            ZoneType originZone = session.getOriginZone();
            double lootMult = (originZone != null) ? originZone.getLootMultiplier() : 1.0;

            int baseWcoin  = (int) Math.round(def.getType().baseWcoin  * lootMult);
            int baseTokens = (int) Math.round(def.getType().baseTokens * lootMult);

            List<RewardResult> results = new ArrayList<>();
            for (UUID uuid : session.getPlayers()) {
                boolean firstClearThisWeek = db.recordWeeklyClear(uuid, def.getId());
                int tokenReward = (firstClearThisWeek && def.getType().weeklyBonus)
                    ? baseTokens * 2
                    : (firstClearThisWeek ? (int) (baseTokens * 1.5) : baseTokens);

                db.addTokens(uuid, tokenReward);
                results.add(new RewardResult(uuid, baseWcoin, tokenReward, firstClearThisWeek, originZone));
            }

            plugin.getServer().getScheduler().runTask(plugin, () -> {
                for (RewardResult result : results) {
                    Player online = Bukkit.getPlayer(result.uuid());
                    if (online == null) continue;

                    WalhallaAPI.get().getEconomy().awardWcoin(
                        online,
                        result.baseWcoin(),
                        "dungeon_clear:" + session.getDef().getId()
                    );
                    String zoneSuffix = result.originZone() != null ? " §7[" + result.originZone().name() + "]" : "";
                    String bonusMsg = result.firstClearThisWeek() ? " §6(+first-clear bonus!)" : "";
                    online.sendMessage("§aDungeon Clear! §e+" + result.baseWcoin()
                        + " WCOIN §7| §b+" + result.tokenReward() + " tokens" + bonusMsg + zoneSuffix);
                }
                // Fire guild contributions for Dangerous-tier clears (CANON §10: +50 GEXP per member).
                if (def.getType() == DungeonType.DANGEROUS) {
                    for (RewardResult result : results) {
                        IntegrationBus.fireGuildContribution(result.uuid(), "DUNGEON_DANGEROUS_CLEAR");
                    }
                }
            });
        });
    }

    private record RewardResult(UUID uuid, int baseWcoin, int tokenReward, boolean firstClearThisWeek, ZoneType originZone) {}
}
