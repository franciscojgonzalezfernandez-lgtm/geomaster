package com.geomaster.core.prompts;

import java.time.OffsetDateTime;
import java.util.UUID;

/** An active prompt with its current version's text; {@code key} prompts are measured twice a week (REQ-24). */
public record Prompt(
        UUID id,
        UUID projectId,
        String locale,
        String topic,
        int currentVersion,
        String text,
        boolean key,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {}
