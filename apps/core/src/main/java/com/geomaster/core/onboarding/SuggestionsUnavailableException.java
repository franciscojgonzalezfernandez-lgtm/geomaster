package com.geomaster.core.onboarding;

/** No suggestion could be produced (disabled, provider down, refusal, invalid output): 503 (REQ-11). */
public final class SuggestionsUnavailableException extends RuntimeException {

    public SuggestionsUnavailableException(String message) {
        super(message);
    }
}
