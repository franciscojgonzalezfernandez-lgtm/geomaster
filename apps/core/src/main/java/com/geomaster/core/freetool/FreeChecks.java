package com.geomaster.core.freetool;

import com.geomaster.core.budget.BudgetGuard;
import com.geomaster.core.providers.Engine;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Decides whether an anonymous check may start (free-tool REQ-9..REQ-11, ADR-0015): a check of the last
 * 24 hours is reused at no cost; otherwise the budget guard and the limits per client, domain and day
 * apply. It also removes what is past its retention (REQ-16), so that no timer has to wake the database.
 */
public final class FreeChecks {

    static final Duration WINDOW = Duration.ofHours(24);
    static final Duration KEEP_CLIENT_KEY = Duration.ofHours(48);
    static final Duration KEEP_CHECK = Duration.ofDays(90);

    /**
     * @param domain    already normalised by {@code DomainNames}
     * @param clientKey keyed hash of the visitor's IP, computed by web; core never sees the address
     */
    public record Request(String domain, Engine engine, String locale, String country, String clientKey) {}

    public sealed interface Outcome {
        record Created(UUID id) implements Outcome {}

        record Reused(UUID id) implements Outcome {}

        /** {@code reason}: {@code client_limit}, {@code domain_limit}, {@code daily_limit} or the guard's reason. */
        record Refused(String reason) implements Outcome {}
    }

    private final FreeCheckRepository checks;
    private final FreeToolProperties props;
    private final BudgetGuard budget;
    private final TransactionTemplate tx;
    private final Clock clock;

    public FreeChecks(FreeCheckRepository checks, FreeToolProperties props, BudgetGuard budget, TransactionTemplate tx,
                      Clock clock) {
        this.checks = checks;
        this.props = props;
        this.budget = budget;
        this.tx = tx;
        this.clock = clock;
    }

    public Outcome start(Request r) {
        BudgetGuard.Decision decision = budget.allowFreeTool(); // reads spend: outside the lock
        return tx.execute(status -> {
            checks.lock();
            Instant now = clock.instant();
            checks.clean(now, KEEP_CLIENT_KEY, KEEP_CHECK);
            Instant since = now.minus(WINDOW);
            Optional<UUID> reusable = checks.findReusable(r, since, now.minus(props.timeout()));
            if (reusable.isPresent()) {
                return new Outcome.Reused(reusable.get());
            }
            if (!decision.allowed()) {
                return new Outcome.Refused(decision.reason());
            }
            FreeCheckRepository.Usage used = checks.usage(r.clientKey(), r.domain(), since);
            if (used.client() >= props.clientLimit()) {
                return new Outcome.Refused("client_limit");
            }
            if (used.domain() >= props.domainLimit()) {
                return new Outcome.Refused("domain_limit");
            }
            if (used.all() >= props.dailyLimit()) {
                return new Outcome.Refused("daily_limit");
            }
            return new Outcome.Created(checks.insert(r, now));
        });
    }
}
