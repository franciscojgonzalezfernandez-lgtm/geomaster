package com.geomaster.core.freetool;

import com.geomaster.core.accounts.DomainNames;
import com.geomaster.core.api.InvalidInputException;
import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.providers.Engine;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/** Starts anonymous checks and reads them back (free-tool REQ-2, REQ-6, REQ-8, REQ-13). */
public final class FreeCheckService {

    static final List<String> ENGINES = List.of("openai", "gemini", "claude");
    static final List<String> LOCALES = List.of("en", "de", "fr", "es");
    static final List<String> COUNTRIES = List.of("CH", "DE", "AT", "ES");
    /** A hex digest: anything else could be an address, which must never be stored (REQ-16). */
    private static final Pattern CLIENT_KEY = Pattern.compile("[0-9a-f]{64}");

    public record Started(UUID id, boolean created) {}

    private final FreeChecks checks;
    private final FreeCheckRepository repository;
    private final ObjectProvider<FreeCheckRunner> runner;
    private final FreeToolProperties props;
    private final Clock clock;

    public FreeCheckService(FreeChecks checks, FreeCheckRepository repository, ObjectProvider<FreeCheckRunner> runner,
                            FreeToolProperties props, Clock clock) {
        this.checks = checks;
        this.repository = repository;
        this.runner = runner;
        this.props = props;
        this.clock = clock;
    }

    /** @throws FreeCheckRefusedException when nothing was started */
    public Started start(String domain, String engine, String locale, String country, String clientKey) {
        FreeChecks.Request request = new FreeChecks.Request(DomainNames.normalise(domain),
                Engine.fromId(oneOf("engine", engine, ENGINES)), oneOf("locale", locale, LOCALES),
                oneOf("country", country, COUNTRIES), clientKey);
        if (clientKey == null || !CLIENT_KEY.matcher(clientKey).matches()) {
            throw new InvalidInputException("clientKey", "clientKey must be a SHA-256 hex digest");
        }
        FreeCheckRunner active = runner.getIfAvailable();
        if (active == null || !active.serves(request.engine())) {
            throw new FreeCheckRefusedException("free_tool_disabled");
        }
        return switch (checks.start(request)) {
            case FreeChecks.Outcome.Created c -> {
                active.submit(c.id(), request);
                yield new Started(c.id(), true);
            }
            case FreeChecks.Outcome.Reused r -> new Started(r.id(), false);
            case FreeChecks.Outcome.Refused r -> throw new FreeCheckRefusedException(r.reason());
        };
    }

    public FreeCheckView get(UUID id) {
        return repository.find(id, clock.instant().minus(props.timeout())).orElseThrow(() -> new NotFoundException("check"));
    }

    private static String oneOf(String field, String value, List<String> allowed) {
        if (value == null || !allowed.contains(value)) {
            throw new InvalidInputException(field, field + " must be one of " + allowed);
        }
        return value;
    }
}
