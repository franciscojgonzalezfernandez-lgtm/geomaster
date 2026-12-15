package com.geomaster.core.artifacts;

import com.geomaster.core.recommendations.RecommendationType;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static com.geomaster.core.artifacts.ArtifactType.BRIEF;
import static com.geomaster.core.artifacts.ArtifactType.FAQ;
import static com.geomaster.core.artifacts.ArtifactType.SCHEMA;

/**
 * Which artifacts a recommendation can produce (artifacts design table, REQ-9) and each type's output
 * schema and writing rules from {@code classpath:artifacts/}. A launch type adds an enum constant, a
 * schema and a prompt file.
 */
public final class ArtifactTypes {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Map<RecommendationType, List<ArtifactType>> ALLOWED = new EnumMap<>(Map.of(
            RecommendationType.CREATE_FAQ, List.of(FAQ, SCHEMA),
            RecommendationType.COMPARISON_CONTENT, List.of(BRIEF),
            RecommendationType.CLOSE_COMPETITOR_GAP, List.of(BRIEF),
            RecommendationType.ENTER_CITED_SOURCES, List.of(BRIEF),
            RecommendationType.INCREASE_VISIBILITY, List.of(BRIEF),
            RecommendationType.INCREASE_PROMINENCE, List.of(BRIEF),
            RecommendationType.QUOTE_BLOCK, List.of(BRIEF, FAQ),
            RecommendationType.AMPLIFY_POSITIVE, List.of(BRIEF, FAQ),
            RecommendationType.TECHNICAL, List.of(SCHEMA),
            RecommendationType.TRACK_EMERGING_COMPETITOR, List.<ArtifactType>of()));
    private static final Map<ArtifactType, Map<String, Object>> SCHEMAS = new EnumMap<>(ArtifactType.class);
    private static final Map<ArtifactType, String> RULES = new EnumMap<>(ArtifactType.class);
    static final String SYSTEM = resource("artifacts/prompt-v1.txt");

    static {
        for (ArtifactType t : ArtifactType.values()) {
            @SuppressWarnings("unchecked") // a JSON object always maps to Map<String, Object>
            Map<String, Object> schema = JSON.readValue(resource("artifacts/" + t.id() + "-schema-v1.json"), Map.class);
            SCHEMAS.put(t, schema);
            RULES.put(t, resource("artifacts/" + t.id() + "-v1.txt"));
        }
    }

    private ArtifactTypes() {
    }

    /** Artifact types offered for a recommendation of this type; empty when it has none. */
    public static List<ArtifactType> allowed(RecommendationType type) {
        return ALLOWED.getOrDefault(type, List.of());
    }

    /** The JSON-LD {@code @type}s the design pairs with this recommendation type, as a hint to the model. */
    public static List<String> suggestedSchemaTypes(RecommendationType type) {
        return switch (type) {
            case CREATE_FAQ -> List.of("FAQPage");
            case TECHNICAL -> List.of("Organization", "LocalBusiness");
            default -> List.of();
        };
    }

    public static Map<String, Object> schema(ArtifactType type) {
        return SCHEMAS.get(type);
    }

    /** System prompt: the shared rules followed by the type's own. */
    static String system(ArtifactType type) {
        return SYSTEM + "\n" + RULES.get(type);
    }

    private static String resource(String path) {
        try (InputStream in = ArtifactTypes.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("missing classpath resource " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
