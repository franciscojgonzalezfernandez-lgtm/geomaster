# ADR-0020: Fast core boot with a JDK AOT cache and the OpenTelemetry SDK instead of the Java agent

- Status: Accepted
- Date: 2026-11-30
- Deciders: Javi
- Related requirements: NFR-02, NFR-10 (amends the "Java agent in core" part of ADR-0012)

## Context

Core runs on one Fly.io `shared-cpu-1x` machine. Shared CPUs get a small baseline share plus a burst
balance; when the balance is spent the machine is throttled. On 2026-11-30, after a day of trial
restarts every 5 minutes, core took about 6 minutes to boot (257 s for Spring, plus about 56–100 s
loading the OpenTelemetry Java agent). It never became healthy before the trial stopped it, and the
web app could not load projects. Every deploy or restart is exposed to the same slow boot.

The JDK 25 AOT cache (JEP 483/514) preloads and links classes from a training run, but classes
transformed by a `-javaagent` cannot be cached, and a training run with the agent aborts. Core only
uses the agent to install the SDK: all auto-instrumentation is off and every span is created by our
code through the OpenTelemetry API.

## Decision

- Core no longer uses the OpenTelemetry Java agent. `TelemetryConfig` builds the SDK with
  `opentelemetry-sdk-extension-autoconfigure` from the same `OTEL_*` environment variables, and
  exports over OTLP with the JDK HTTP sender. Telemetry is on only when `OTEL_SDK_DISABLED=false`
  (production); otherwise it is a no-op, as before without the agent.
- The Docker image extracts the boot jar and records a JDK AOT cache from a training start
  (`spring.context.exit=onRefresh`, Flyway and scheduler off, no database). Core runs with
  `-XX:AOTCache`. Training and runtime JVM flags must match, or the JVM ignores the cache.

ADR-0012 stays in force for everything else (OpenTelemetry, Langfuse EU, Sentry).

## Consequences

- Faster and cheaper boots on throttled CPU; measured locally with `--cpus=0.25`.
- The image build runs a training start (about 2 minutes longer) and the image grows by the cache.
- Auto-instrumentation (JDBC, HTTP) is no longer one env var away; adding it means a library
  instrumentation dependency.
