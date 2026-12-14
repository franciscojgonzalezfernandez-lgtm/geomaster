package com.geomaster.core.accounts;

/** The account still has a subscription that would renew, so deleting it would keep charging its owner. */
public final class ActiveSubscriptionException extends RuntimeException {
    public ActiveSubscriptionException() {
        super("cancel the subscription before deleting the account", null, false, false);
    }
}
