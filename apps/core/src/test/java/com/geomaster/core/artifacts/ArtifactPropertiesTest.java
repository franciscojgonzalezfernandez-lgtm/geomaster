package com.geomaster.core.artifacts;

import com.geomaster.core.rag.RagProperties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Defaults and validation of {@code geomaster.rag.*} and {@code geomaster.artifacts.*} (artifacts T1). */
class ArtifactPropertiesTest {

    @Test
    void ragDefaultsMatchTheDesignAndStayOff() {
        RagProperties p = new RagProperties(null, null, null, null, null, null, null, null, null);
        assertFalse(p.enabled());
        assertEquals(40, p.maxOwnPages());
        assertEquals(25, p.maxCitedPages());
        assertEquals(7, p.refreshDays());
        assertEquals(8, p.maxChunks());
        assertEquals(RagProperties.COLUMN_DIMENSIONS, p.embeddingDimensions());
    }

    @Test
    void ragRejectsAnEmbeddingWidthOtherThanTheColumn() {
        assertThrows(IllegalArgumentException.class,
                () -> new RagProperties(true, null, null, null, null, null, null, "other", 3072));
        assertThrows(IllegalArgumentException.class,
                () -> new RagProperties(true, null, null, null, null, 600, 300, null, null));
    }

    @Test
    void artifactDefaultsAllowTheBetaSchemaTypes() {
        ArtifactProperties p = new ArtifactProperties(null, null, null, null, null);
        assertFalse(p.enabled());
        assertEquals("claude-sonnet-5-5", p.model());
        assertTrue(p.schemaTypes().containsAll(java.util.List.of("FAQPage", "LocalBusiness")));
        assertThrows(IllegalArgumentException.class, () -> new ArtifactProperties(true, null, 100, null, null));
    }
}
