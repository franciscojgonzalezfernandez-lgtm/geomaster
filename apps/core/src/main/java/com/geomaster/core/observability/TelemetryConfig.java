package com.geomaster.core.observability;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.sdk.autoconfigure.AutoConfiguredOpenTelemetrySdk;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenTelemetry wiring (ADR-0012, ADR-0020). When {@code OTEL_SDK_DISABLED=false} the SDK is built
 * from the {@code OTEL_*} environment variables and exports over OTLP (Langfuse EU in production);
 * otherwise, as in local runs, tests and the AOT training start, telemetry is a no-op. The SDK is
 * closed with the context, which flushes pending spans. Tests provide a {@code @Primary} SDK bean.
 */
@Configuration(proxyBeanMethods = false)
public class TelemetryConfig {

    @Bean
    OpenTelemetry openTelemetry(@Value("${OTEL_SDK_DISABLED:true}") boolean disabled) {
        if (disabled) {
            return OpenTelemetry.noop();
        }
        return AutoConfiguredOpenTelemetrySdk.initialize().getOpenTelemetrySdk();
    }

    @Bean
    ScanTelemetry scanTelemetry(OpenTelemetry otel,
                                @Value("${geomaster.telemetry.capture-content:false}") boolean captureContent) {
        return new ScanTelemetry(otel, captureContent);
    }
}
