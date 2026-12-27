plugins {
	java
	id("org.springframework.boot") version "4.1.1"
	id("io.spring.dependency-management") version "1.1.7"
}

group = "com.geomaster"
version = "0.1.0-SNAPSHOT"
description = "GEOMASTER core domain service: scans, extraction, GEO Score, agents, RAG"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(25)
	}
}

repositories {
	mavenCentral()
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-actuator")
	implementation("org.springframework.boot:spring-boot-starter-flyway")
	implementation("org.springframework.boot:spring-boot-starter-jdbc")
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	// JWT/JWKS parsing for the web→core service token (ADR-0017); Ed25519 is verified with the JDK.
	implementation("com.nimbusds:nimbus-jose-jwt:10.10")
	implementation("com.openai:openai-java:4.101.0") {
		// The SDK ships non-Jakarta swagger-annotations 2.2.31; the same classes come from springdoc's
		// swagger-annotations-jakarta 2.2.55, and the older copy breaks /v3/api-docs (NoSuchMethodError).
		exclude(group = "io.swagger.core.v3", module = "swagger-annotations")
	}
	// Claude extractor (extraction-analysis T4) and the later Claude engine (scan-engine T9).
	implementation("com.anthropic:anthropic-java:3.8.0") {
		exclude(group = "io.swagger.core.v3", module = "swagger-annotations")
	}
	// Gemini engine (scan-engine T8): official Google Gen AI SDK, Gemini Developer API (ADR-0007).
	implementation("com.google.genai:google-genai:2.3.0")
	implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.1.1")
	implementation("org.flywaydb:flyway-database-postgresql")
	// Custom spans per scan and per LLM call (T11). SDK configured from OTEL_* env vars (ADR-0020),
	// exporting over OTLP with the JDK HTTP client instead of OkHttp (fewer classes to load at boot).
	implementation("io.opentelemetry:opentelemetry-api")
	implementation("io.opentelemetry:opentelemetry-sdk-extension-autoconfigure")
	implementation("io.opentelemetry:opentelemetry-exporter-otlp") {
		exclude(group = "io.opentelemetry", module = "opentelemetry-exporter-sender-okhttp")
	}
	implementation("io.opentelemetry:opentelemetry-exporter-sender-jdk")
	runtimeOnly("org.postgresql:postgresql")
	testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
	testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
	testImplementation("org.springframework.boot:spring-boot-starter-jdbc-test")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.springframework.boot:spring-boot-testcontainers")
	testImplementation("org.testcontainers:testcontainers-junit-jupiter")
	testImplementation("org.testcontainers:testcontainers-postgresql")
	testImplementation("io.opentelemetry:opentelemetry-sdk-testing")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
	useJUnitPlatform()
	testLogging { showStandardStreams = true }
}

// Plan limits have one source of truth: packages/plans/plans.json (REQ-11, ADR-0010).
// Copy it onto the classpath as plans/plans.json so the jar (and the Docker image) carry it.
tasks.processResources {
	from(rootProject.layout.projectDirectory.file("packages/plans/plans.json")) {
		into("plans")
	}
}

// Regenerate packages/api-contract/openapi.yaml from the code (ADR-0016). Same test that CI runs
// as the drift check, in write mode. Needs Docker (Testcontainers).
tasks.register<Test>("updateApiContract") {
	description = "Regenerates packages/api-contract/openapi.yaml from springdoc."
	group = "documentation"
	testClassesDirs = sourceSets["test"].output.classesDirs
	classpath = sourceSets["test"].runtimeClasspath
	useJUnitPlatform()
	filter { includeTestsMatching("com.geomaster.core.api.OpenApiContractTest") }
	systemProperty("updateApiContract", "true")
	outputs.upToDateWhen { false }
}

// Paid extractor eval (extraction-analysis T9, REQ-21): runs ExtractorEval against the eval dataset
// with ANTHROPIC_API_KEY and fails below precision 0.95 or recall 0.90. Report in build/eval/.
tasks.register<Test>("extractorEval") {
	description = "Scores the production extractor on the eval dataset (billed, needs ANTHROPIC_API_KEY)."
	group = "verification"
	testClassesDirs = sourceSets["test"].output.classesDirs
	classpath = sourceSets["test"].runtimeClasspath
	useJUnitPlatform()
	filter { includeTestsMatching("com.geomaster.core.extraction.ExtractorEval") }
	systemProperty("extractorEval", "true")
	testLogging { showStandardStreams = true }
	outputs.upToDateWhen { false }
}


// Retrieval eval (artifacts T2, REQ-8): embeds the RAG eval corpus and labelled queries with each
// candidate embedding model and reports recall@8. Billed (well under CHF 0.01), needs OPENAI_API_KEY.
tasks.register<Test>("retrievalEval") {
	description = "Picks the RAG embedding model by recall@8 on the eval queries (billed, needs OPENAI_API_KEY)."
	group = "verification"
	testClassesDirs = sourceSets["test"].output.classesDirs
	classpath = sourceSets["test"].runtimeClasspath
	useJUnitPlatform()
	filter { includeTestsMatching("com.geomaster.core.rag.RetrievalEval") }
	systemProperty("retrievalEval", "true")
	testLogging { showStandardStreams = true }
	outputs.upToDateWhen { false }
}

// Provider smoke run (scan-engine T12): one real question per engine with web search, printing the
// answer, citations, searches and cost. Billed (a few cents) and keyed: needs OPENAI_API_KEY,
// GEMINI_API_KEY and ANTHROPIC_API_KEY. Pick engines with -Pengines=openai,claude. Never runs in CI.
tasks.register<Test>("providerSmoke") {
	description = "Asks one real question to each engine and prints answer, citations and cost (billed, needs keys)."
	group = "verification"
	testClassesDirs = sourceSets["test"].output.classesDirs
	classpath = sourceSets["test"].runtimeClasspath
	useJUnitPlatform()
	val engines = (findProperty("engines") as String? ?: "openai,gemini,claude").split(",").map { it.trim().lowercase() }
	filter {
		mapOf(
			"openai" to "com.geomaster.core.providers.OpenAiSmokeTest",
			"gemini" to "com.geomaster.core.providers.gemini.GeminiSmokeTest",
			"claude" to "com.geomaster.core.providers.claude.ClaudeSmokeTest",
		).filterKeys { it in engines }.values.forEach { includeTestsMatching(it) }
		isFailOnNoMatchingTests = true
	}
	val keys = mapOf("openai" to "OPENAI_API_KEY", "gemini" to "GEMINI_API_KEY", "claude" to "ANTHROPIC_API_KEY")
	doFirst {
		val missing = engines.mapNotNull { keys[it] }.filter { System.getenv(it).isNullOrBlank() }
		if (missing.isNotEmpty()) throw GradleException("providerSmoke needs ${missing.joinToString()} in the environment.")
	}
	environment("GEOMASTER_PROVIDER_SMOKE", "true")
	testLogging { showStandardStreams = true }
	outputs.upToDateWhen { false }
}
