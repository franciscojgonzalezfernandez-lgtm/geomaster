package com.geomaster.core.budget;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** What the guard reads from the database; a seam for unit tests. */
public interface SpendSource {

    /** Real provider spend in CHF with {@code from <= t < to} (REQ-1). */
    BigDecimal spendChf(Instant from, Instant to);

    /** Monthly paid revenue in CHF, already multiplied by {@code factor} (REQ-2). */
    BigDecimal paidRevenueChf(BigDecimal factor);

    /** The account's plan id, empty when the account does not exist. */
    Optional<String> planId(UUID accountId);
}
