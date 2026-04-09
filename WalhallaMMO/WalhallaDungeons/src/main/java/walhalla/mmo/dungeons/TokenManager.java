package walhalla.mmo.dungeons;

import walhalla.mmo.dungeons.db.DungeonDatabase;
import walhalla.mmo.dungeons.model.DungeonSession;
import walhalla.mmo.core.api.WalhallaAPI;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.UUID;
import java.util.function.Consumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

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

    /**
     * Called when a dungeon session is cleared.
     * Rewards each participant.
     */
    public void rewardClear(DungeonSession session) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            var def  = session.getDef();
            int baseWcoin  = def.getType().baseWcoin;
            int baseTokens = def.getType().baseTokens;

            List<RewardResult> results = new ArrayList<>();
            for (UUID uuid : session.getPlayers()) {
                boolean firstClearThisWeek = db.recordWeeklyClear(uuid, def.getId());
                int tokenReward = firstClearThisWeek && def.getType().weeklyBonus
                    ? baseTokens * 2
                    : (firstClearThisWeek ? (int) (baseTokens * 1.5) : baseTokens);

                db.addTokens(uuid, tokenReward);
                results.add(new RewardResult(uuid, baseWcoin, tokenReward, firstClearThisWeek));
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
                    String bonusMsg = result.firstClearThisWeek() ? " §6(+first-clear bonus!)" : "";
                    online.sendMessage("§aDungeon Clear! §e+" + result.baseWcoin()
                        + " WCOIN §7| §b+" + result.tokenReward() + " tokens" + bonusMsg);
                }
            });
        });
    }

    private record RewardResult(UUID uuid, int baseWcoin, int tokenReward, boolean firstClearThisWeek) {}

    public void payoutPending(Set<UUID> players, Map<UUID, Integer> pendingWcoin, Map<UUID, Integer> pendingTokens, String source) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            List<RewardResult> results = new ArrayList<>();
            for (UUID uuid : players) {
                int wcoin = Math.max(0, pendingWcoin.getOrDefault(uuid, 0));
                int tokens = Math.max(0, pendingTokens.getOrDefault(uuid, 0));
                if (tokens > 0) db.addTokens(uuid, tokens);
                results.add(new RewardResult(uuid, wcoin, tokens, false));
            }

            plugin.getServer().getScheduler().runTask(plugin, () -> {
                for (RewardResult result : results) {
                    Player online = Bukkit.getPlayer(result.uuid());
                    if (online == null) continue;
                    if (result.baseWcoin() > 0) {
                        WalhallaAPI.get().getEconomy().awardWcoin(
                            online,
                            result.baseWcoin(),
                            source == null ? "dungeon_pending" : source
                        );
                    }
                    if (result.baseWcoin() > 0 && result.tokenReward() > 0) {
                        online.sendMessage("§aDungeon stash paid: §e+" + result.baseWcoin()
                            + " WCOIN §7| §b+" + result.tokenReward() + " tokens");
                    } else if (result.baseWcoin() > 0) {
                        online.sendMessage("§aDungeon stash paid: §e+" + result.baseWcoin() + " WCOIN");
                    } else if (result.tokenReward() > 0) {
                        online.sendMessage("§aDungeon stash paid: §b+" + result.tokenReward() + " tokens");
                    }
                }
            });
        });
    }
}
