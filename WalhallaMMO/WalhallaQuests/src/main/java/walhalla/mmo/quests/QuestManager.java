package walhalla.mmo.quests;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.events.WalhallaQuestObjectiveProgressEvent;
import walhalla.mmo.core.integration.IntegrationBus;
import walhalla.mmo.quests.db.QuestDatabase;
import walhalla.mmo.quests.model.ObjectiveType;
import walhalla.mmo.quests.model.QuestDefinition;
import walhalla.mmo.quests.model.QuestObjective;

import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

public class QuestManager {

    private final QuestDatabase  db;
    private final QuestRegistry  registry;
    private final Plugin         plugin;
    private final Object         dbLock = new Object();

    public QuestManager(QuestDatabase db, QuestRegistry registry, Plugin plugin) {
        this.db       = db;
        this.registry = registry;
        this.plugin   = plugin;
    }

    // ── Start ─────────────────────────────────────────────────────────────────

    public enum StartResult { OK, ALREADY_ACTIVE, ALREADY_CLAIMED, NOT_FOUND, TIER_TOO_LOW, PREREQUISITE_NOT_MET }

    public StartResult startQuest(Player player, String questId) {
        QuestDefinition def = registry.get(questId).orElse(null);
        if (def == null) return StartResult.NOT_FOUND;

        // Check tier requirement
        if (def.minAffinityTier > 0) {
            var profile = WalhallaAPI.get().getPlayerData().get(player);
            if (profile != null) {
                // Check highest affinity tier across all weapons
                int bestTier = 0;
                for (String wk : List.of("SWORD","AXE","HAMMER","BOW","STAFF")) {
                    int t = WalhallaAPI.get().getWeaponPath().getAffinityTier(profile, wk);
                    if (t > bestTier) bestTier = t;
                }
                if (bestTier < def.minAffinityTier) return StartResult.TIER_TOO_LOW;
            }
        }

        // Check prerequisites — all must be CLAIMED
        if (!def.prerequisites.isEmpty()) {
            for (String prereqId : def.prerequisites) {
                var prereqRow = db.getQuest(player.getUniqueId(), prereqId);
                if (prereqRow.isEmpty() || !"CLAIMED".equals(prereqRow.get().status())) {
                    return StartResult.PREREQUISITE_NOT_MET;
                }
            }
        }

        synchronized (dbLock) {
            var existing = db.getQuest(player.getUniqueId(), questId);
            if (existing.isPresent()) {
                String status = existing.get().status();
                if ("ACTIVE".equals(status))  return StartResult.ALREADY_ACTIVE;
                if ("CLAIMED".equals(status) && !def.repeatable) return StartResult.ALREADY_CLAIMED;
                if ("CLAIMED".equals(status) && def.repeatable) {
                    db.deleteQuest(player.getUniqueId(), questId); // reset for repeat
                }
            }
            db.startQuest(player.getUniqueId(), questId, def.objectives.size());
        }
        return StartResult.OK;
    }

    public void startQuestAsync(Player player, String questId, Consumer<StartResult> callback) {
        QuestDefinition def = registry.get(questId).orElse(null);
        if (def == null) {
            plugin.getServer().getScheduler().runTask(plugin, () -> callback.accept(StartResult.NOT_FOUND));
            return;
        }
        // Canonical id (registry is the source of truth) — DB keys must match this,
        // otherwise case variants from command input create orphan rows.
        final String canonicalId = def.id;
        final UUID uuid = player.getUniqueId();

        if (def.minAffinityTier > 0) {
            var profile = WalhallaAPI.get().getPlayerData().get(player);
            if (profile != null) {
                int bestTier = 0;
                for (String wk : List.of("SWORD", "AXE", "HAMMER", "BOW", "STAFF")) {
                    int t = WalhallaAPI.get().getWeaponPath().getAffinityTier(profile, wk);
                    if (t > bestTier) bestTier = t;
                }
                if (bestTier < def.minAffinityTier) {
                    plugin.getServer().getScheduler().runTask(plugin, () -> callback.accept(StartResult.TIER_TOO_LOW));
                    return;
                }
            }
        }

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            StartResult result = StartResult.OK;
            synchronized (dbLock) {
                if (!def.prerequisites.isEmpty()) {
                    for (String prereqId : def.prerequisites) {
                        var prereqRow = db.getQuest(uuid, prereqId);
                        if (prereqRow.isEmpty() || !"CLAIMED".equals(prereqRow.get().status())) {
                            result = StartResult.PREREQUISITE_NOT_MET;
                            break;
                        }
                    }
                }

                if (result == StartResult.OK) {
                    var existing = db.getQuest(uuid, canonicalId);
                    if (existing.isPresent()) {
                        String status = existing.get().status();
                        if ("ACTIVE".equals(status)) {
                            result = StartResult.ALREADY_ACTIVE;
                        } else if ("CLAIMED".equals(status) && !def.repeatable) {
                            result = StartResult.ALREADY_CLAIMED;
                        } else {
                            // CLAIMED+repeatable or EXPIRED → reset before starting anew.
                            db.deleteQuest(uuid, canonicalId);
                        }
                    }
                }
                if (result == StartResult.OK) {
                    if (!db.atomicStart(uuid, canonicalId, def.objectives.size())) {
                        result = StartResult.ALREADY_ACTIVE;
                    }
                }
            }

            final StartResult finalResult = result;
            plugin.getServer().getScheduler().runTask(plugin, () -> callback.accept(finalResult));
        });
    }

    // ── Progress ──────────────────────────────────────────────────────────────

    /** Called by QuestListener for relevant events. */
    public void progress(UUID uuid, ObjectiveType type, String target, int amount) {
        synchronized (dbLock) {
            for (var row : db.getActiveQuests(uuid)) {
                QuestDefinition def = registry.get(row.questId()).orElse(null);
                if (def == null) continue;

                int[] prog = row.progress().clone();
                boolean changed = false;
                List<QuestPulse> pulses = new java.util.ArrayList<>();

                for (int i = 0; i < def.objectives.size(); i++) {
                    QuestObjective obj = def.objectives.get(i);
                    if (obj.type() != type) continue;
                    if (!obj.target().equals("any") && !obj.target().equalsIgnoreCase(target)) continue;
                    if (prog[i] >= obj.required()) continue;

                    if (obj.type() == ObjectiveType.REACH_AFFINITY) {
                        // REACH_AFFINITY events send absolute tier reached, not incremental delta.
                        // Keep progress monotonic in case events arrive out-of-order.
                        prog[i] = Math.min(Math.max(prog[i], amount), obj.required());
                    } else {
                        prog[i] = Math.min(prog[i] + amount, obj.required());
                    }
                    changed = true;
                    pulses.add(new QuestPulse(i, obj.type(), obj.target(), prog[i], obj.required()));
                }

                if (!changed) continue;
                db.updateProgress(uuid, row.questId(), prog);

                // Check if all objectives met
                boolean allDone = true;
                for (int i = 0; i < def.objectives.size(); i++) {
                    if (prog[i] < def.objectives.get(i).required()) { allDone = false; break; }
                }
                if (allDone) {
                    db.setStatus(uuid, row.questId(), "COMPLETE");
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        var p = org.bukkit.Bukkit.getPlayer(uuid);
                        if (p != null) p.sendMessage("§6[Quest] §e" + def.displayName + " §acompleta! Usa §f/quest claim " + def.id);
                    });
                }

                final boolean questCompleted = allDone;
                for (QuestPulse pulse : pulses) {
                    fireQuestProgressPulse(uuid, row.questId(), pulse, questCompleted);
                }
            }
        }
    }

    private void fireQuestProgressPulse(UUID uuid, String questId, QuestPulse pulse, boolean questCompleted) {
        Runnable fire = () -> plugin.getServer().getPluginManager().callEvent(
            new WalhallaQuestObjectiveProgressEvent(
                uuid,
                questId,
                pulse.objectiveIndex(),
                pulse.objectiveType().name(),
                pulse.targetId(),
                pulse.progress(),
                pulse.required(),
                questCompleted
            )
        );
        if (plugin.getServer().isPrimaryThread()) {
            fire.run();
        } else {
            plugin.getServer().getScheduler().runTask(plugin, fire);
        }
    }

    private record QuestPulse(int objectiveIndex, ObjectiveType objectiveType, String targetId, int progress, int required) {}

    public void progressAsync(UUID uuid, ObjectiveType type, String target, int amount) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () ->
            progress(uuid, type, target, amount));
    }

    // ── Claim ─────────────────────────────────────────────────────────────────

    public enum ClaimResult { OK, NOT_COMPLETE, NOT_ACTIVE, NOT_FOUND }

    public ClaimResult claimReward(Player player, String questId) {
        QuestDefinition def = registry.get(questId).orElse(null);
        if (def == null) return ClaimResult.NOT_FOUND;

        QuestDatabase.QuestRow row;
        synchronized (dbLock) {
            row = db.getQuest(player.getUniqueId(), questId).orElse(null);
        }
        if (row == null || "ACTIVE".equals(row.status())) return ClaimResult.NOT_ACTIVE;
        if (!"COMPLETE".equals(row.status())) return ClaimResult.NOT_COMPLETE;

        // Give rewards
        WalhallaAPI.get().getEconomy().depositWcoin(player, def.rewardWcoin);
        if (def.rewardAffinityKey != null && def.rewardAffinityXp > 0)
            WalhallaAPI.get().getWeaponPath().grantAffinity(player, def.rewardAffinityKey, def.rewardAffinityXp);

        // Gloria
        if (def.rewardGloria > 0) {
            IntegrationBus.fireGloriaAward(player.getUniqueId(), def.rewardGloria, "Quest: " + def.id);
        }

        synchronized (dbLock) {
            db.setStatus(player.getUniqueId(), questId, "CLAIMED");
        }
        return ClaimResult.OK;
    }

    public void claimRewardAsync(Player player, String questId, Consumer<ClaimResult> callback) {
        QuestDefinition def = registry.get(questId).orElse(null);
        if (def == null) {
            plugin.getServer().getScheduler().runTask(plugin, () -> callback.accept(ClaimResult.NOT_FOUND));
            return;
        }
        final String canonicalId = def.id;
        final UUID uuid = player.getUniqueId();

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            // CAS COMPLETE → CLAIMED. Only the thread whose UPDATE actually changes
            // a row may grant rewards. Closes the /quest claim spam-click dupe window.
            final boolean claimed;
            synchronized (dbLock) {
                claimed = db.atomicClaim(uuid, canonicalId);
            }
            if (!claimed) {
                // Either the row was never COMPLETE, or another click already claimed.
                // Disambiguate for a cleaner UX message.
                final QuestDatabase.QuestRow row;
                synchronized (dbLock) {
                    row = db.getQuest(uuid, canonicalId).orElse(null);
                }
                final ClaimResult reason;
                if (row == null)                       reason = ClaimResult.NOT_FOUND;
                else if ("ACTIVE".equals(row.status())) reason = ClaimResult.NOT_ACTIVE;
                else                                    reason = ClaimResult.NOT_COMPLETE;
                plugin.getServer().getScheduler().runTask(plugin, () -> callback.accept(reason));
                return;
            }

            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    WalhallaAPI.get().getEconomy().depositWcoin(player, def.rewardWcoin);
                    if (def.rewardAffinityKey != null && def.rewardAffinityXp > 0) {
                        WalhallaAPI.get().getWeaponPath().grantAffinity(player, def.rewardAffinityKey, def.rewardAffinityXp);
                    }
                    if (def.rewardGloria > 0) {
                        IntegrationBus.fireGloriaAward(uuid, def.rewardGloria, "Quest: " + canonicalId);
                    }
                } else {
                    // Row is already CLAIMED — if the player went offline between CAS and
                    // payout, log the forfeit so an admin can reconcile manually.
                    plugin.getLogger().warning("[WalhallaQuests] Player " + uuid
                        + " went offline before reward payout for claimed quest '"
                        + canonicalId + "' (wcoin=" + def.rewardWcoin
                        + ", gloria=" + def.rewardGloria + ").");
                }
                callback.accept(ClaimResult.OK);
            });
        });
    }

    public void getActiveQuestsAsync(UUID uuid, Consumer<List<QuestDatabase.QuestRow>> callback) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            List<QuestDatabase.QuestRow> rows;
            synchronized (dbLock) {
                rows = db.getActiveQuests(uuid);
            }
            plugin.getServer().getScheduler().runTask(plugin, () -> callback.accept(rows));
        });
    }

    public void getAllQuestsAsync(UUID uuid, Consumer<List<QuestDatabase.QuestRow>> callback) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            List<QuestDatabase.QuestRow> rows;
            synchronized (dbLock) {
                rows = db.getAllQuests(uuid);
            }
            plugin.getServer().getScheduler().runTask(plugin, () -> callback.accept(rows));
        });
    }

    public void getQuestRowAsync(UUID uuid, String questId, Consumer<Optional<QuestDatabase.QuestRow>> callback) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            Optional<QuestDatabase.QuestRow> row;
            synchronized (dbLock) {
                row = db.getQuest(uuid, questId);
            }
            plugin.getServer().getScheduler().runTask(plugin, () -> callback.accept(row));
        });
    }

    // ── Query ─────────────────────────────────────────────────────────────────

    public List<QuestDatabase.QuestRow> getActiveQuests(UUID uuid) {
        synchronized (dbLock) {
            return db.getActiveQuests(uuid);
        }
    }

    public List<QuestDatabase.QuestRow> getAllQuests(UUID uuid) {
        synchronized (dbLock) {
            return db.getAllQuests(uuid);
        }
    }

    public Optional<QuestDatabase.QuestRow> getQuestRow(UUID uuid, String questId) {
        synchronized (dbLock) {
            return db.getQuest(uuid, questId);
        }
    }

    // ── Timeout expiry ────────────────────────────────────────────────────────

    /**
     * Called periodically (async) to expire timed-out active quests.
     * For each quest definition with a timeout, sets ACTIVE rows older than the
     * timeout window to EXPIRED.
     */
    public void expireTimedOut() {
        long nowEpoch = System.currentTimeMillis() / 1000L;
        for (QuestDefinition def : registry.getAll()) {
            if (def.timeoutSeconds <= 0) continue;
            long cutoff = nowEpoch - def.timeoutSeconds;
            synchronized (dbLock) {
                int expired = db.expireTimedOut(def.id, cutoff);
                if (expired > 0) {
                    plugin.getLogger().info("[WalhallaQuests] Expired " + expired
                        + " timed-out instance(s) of quest '" + def.id + "'.");
                }
            }
        }
    }
}
