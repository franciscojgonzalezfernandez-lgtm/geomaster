package com.geomaster.core.artifacts;

import java.util.Optional;

/** The beta artifact types (FR-ART-01); the ids match the {@code artifact.type} CHECK. */
public enum ArtifactType {
    BRIEF("brief"), FAQ("faq"), SCHEMA("schema");

    private final String id;

    ArtifactType(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static Optional<ArtifactType> of(String id) {
        for (ArtifactType t : values()) {
            if (t.id.equals(id)) {
                return Optional.of(t);
            }
        }
        return Optional.empty();
    }
}
