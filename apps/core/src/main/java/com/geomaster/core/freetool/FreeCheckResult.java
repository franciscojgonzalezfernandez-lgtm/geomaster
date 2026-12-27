package com.geomaster.core.freetool;

import java.util.List;

/**
 * What a finished check found (free-tool REQ-6), stored as {@code free_check.result}: the brands the
 * answer names, in order of appearance. The visitor's brand is missing from the list when the answer
 * does not name it.
 */
public record FreeCheckResult(List<Brand> brands) {

    /** {@code position} is 1-based; {@code own} marks the visitor's brand. */
    public record Brand(String name, int position, boolean own) {}

    public FreeCheckResult {
        brands = List.copyOf(brands);
    }
}
