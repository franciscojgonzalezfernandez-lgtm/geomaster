package com.geomaster.core.freetool;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Limits of the anonymous check (free-tool REQ-8, REQ-10), counted over the last 24 hours.
 *
 * <pre>
 * geomaster.free-tool.client-limit=5
 * geomaster.free-tool.domain-limit=6
 * geomaster.free-tool.daily-limit=40
 * geomaster.free-tool.timeout=90s
 * </pre>
 */
@ConfigurationProperties("geomaster.free-tool")
public record FreeToolProperties(Integer clientLimit, Integer domainLimit, Integer dailyLimit, Duration timeout) {

    public FreeToolProperties {
        clientLimit = clientLimit == null ? 5 : clientLimit;
        domainLimit = domainLimit == null ? 6 : domainLimit;
        dailyLimit = dailyLimit == null ? 40 : dailyLimit;
        timeout = timeout == null ? Duration.ofSeconds(90) : timeout;
        if (clientLimit < 0 || domainLimit < 0 || dailyLimit < 0) {
            throw new IllegalArgumentException("geomaster.free-tool limits must be >= 0");
        }
    }
}
