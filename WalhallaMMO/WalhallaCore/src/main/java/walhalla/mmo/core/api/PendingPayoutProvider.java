package walhalla.mmo.core.api;

import java.util.UUID;

/**
 * Optional bridge implemented by WalhallaMarket.
 * Lets WalhallaCore claim pending payouts without direct DB access.
 */
@FunctionalInterface
public interface PendingPayoutProvider {
    long claimPendingPayouts(UUID playerUuid);
}
