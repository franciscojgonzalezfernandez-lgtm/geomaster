package com.geomaster.core.artifacts;

import com.geomaster.core.rag.RagProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Artifacts and RAG wiring (artifacts design). T1 only binds the properties; the index workers,
 * retriever, generator and API are added by T3–T7.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({RagProperties.class, ArtifactProperties.class})
public class ArtifactsConfig {
}
