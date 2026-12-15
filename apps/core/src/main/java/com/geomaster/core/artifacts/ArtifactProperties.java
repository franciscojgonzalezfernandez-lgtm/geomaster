package com.geomaster.core.artifacts;

import com.geomaster.core.providers.ProvidersProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;
import java.util.Set;

/**
 * {@code geomaster.artifacts.*} (artifacts design). The monthly allowance is a plan limit and comes
 * from {@code artifactsPerMonth} in {@code plans.json} (REQ-17), never from here.
 *
 * @param enabled          accept generation requests (off until the generator and API land, T6/T7)
 * @param model            generator model, called through {@code ProviderAdapter} (REQ-9)
 * @param maxOutputTokens  output cap per generation, bounds cost (REQ-18)
 * @param maxAttempts      attempts before an artifact stays {@code failed} (REQ-11)
 * @param schemaTypes      JSON-LD {@code @type}s a schema artifact may use (REQ-12)
 * @param effort           {@code low} … {@code max}, sent with the generation call
 * @param thinking         {@code disabled} or {@code adaptive}
 * @param prices           list price of {@code model}, for the cost of each call (NFR-04); required when enabled
 */
@ConfigurationProperties("geomaster.artifacts")
public record ArtifactProperties(Boolean enabled, String model, Integer maxOutputTokens, Integer maxAttempts,
                                 List<String> schemaTypes, String effort, String thinking,
                                 ProvidersProperties.Prices prices) {

    static final List<String> DEFAULT_SCHEMA_TYPES = List.of("FAQPage", "Organization", "LocalBusiness",
            "SportsActivityLocation", "Product", "Service", "Offer", "Place", "PostalAddress");

    public ArtifactProperties {
        enabled = enabled != null && enabled;
        model = model == null || model.isBlank() ? "claude-sonnet-5-5" : model;
        maxOutputTokens = maxOutputTokens == null ? 4000 : maxOutputTokens;
        maxAttempts = maxAttempts == null ? 2 : maxAttempts;
        schemaTypes = schemaTypes == null || schemaTypes.isEmpty() ? DEFAULT_SCHEMA_TYPES : List.copyOf(schemaTypes);
        effort = effort == null ? "medium" : effort;
        thinking = thinking == null ? "adaptive" : thinking;
        if (maxOutputTokens < 500 || maxAttempts < 1) {
            throw new IllegalArgumentException("geomaster.artifacts: max-output-tokens >= 500, max-attempts >= 1");
        }
        if (!Set.of("low", "medium", "high", "xhigh", "max").contains(effort)
                || !Set.of("disabled", "adaptive").contains(thinking)) {
            throw new IllegalArgumentException("geomaster.artifacts: effort or thinking out of range");
        }
        if (enabled && prices == null) {
            throw new IllegalArgumentException("enabled artifacts need geomaster.artifacts.prices");
        }
    }
}
