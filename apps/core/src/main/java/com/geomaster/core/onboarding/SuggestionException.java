package com.geomaster.core.onboarding;

import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.StructuredResult;

/**
 * One suggestion call failed (onboarding-agent REQ-11). {@code outcome} is the value recorded in
 * {@code onboarding_llm_call.outcome}; {@code call} and {@code cost} are set when the provider
 * answered, so the spend is still recorded (REQ-8).
 */
public final class SuggestionException extends RuntimeException {

    private final String outcome;
    private final transient StructuredResult call;
    private final transient CostCalculator.Cost cost;

    public SuggestionException(String outcome, String message, StructuredResult call, CostCalculator.Cost cost, Throwable cause) {
        super(message, cause);
        this.outcome = outcome;
        this.call = call;
        this.cost = cost;
    }

    public String outcome() {
        return outcome;
    }

    public StructuredResult call() {
        return call;
    }

    public CostCalculator.Cost cost() {
        return cost;
    }
}
