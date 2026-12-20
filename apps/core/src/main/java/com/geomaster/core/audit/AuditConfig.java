package com.geomaster.core.audit;

import com.geomaster.core.accounts.ProjectService;
import com.geomaster.core.rag.GuardedFetcher;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AuditProperties.class)
public class AuditConfig {

    @Bean
    AuditRepository auditRepository(JdbcClient db) {
        return new AuditRepository(db);
    }

    @Bean
    AuditService auditService(ProjectService projects, AuditRepository audits) {
        return new AuditService(projects, audits);
    }

    /** Starts only where enabled ({@code AUDIT_ENABLED}, default on); tests build their own with a fake fetch. */
    @Bean
    AuditWorker auditWorker(AuditRepository audits, AuditProperties props) {
        return new AuditWorker(audits, WebAuditor.http(GuardedFetcher.http(props.fetchTimeout())), props);
    }
}
