package com.geomaster.core.budget;

import java.util.UUID;

/** Guard used when {@code geomaster.budget.enabled=false} (budget-guard-backoffice REQ-10): everything may run. */
public final class AllowAllBudgetGuard implements BudgetGuard {

    @Override
    public Decision allowScan(UUID accountId, String planId) {
        return Decision.allow();
    }
}
