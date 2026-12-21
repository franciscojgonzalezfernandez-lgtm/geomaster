package com.geomaster.core.jobs;

import com.geomaster.core.TestcontainersConfiguration;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroups;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The platform check must not wake the database, and the pool must not keep it awake
 * (idle-database REQ-1, REQ-2).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class IdleHealthTest {

    @Autowired
    HealthEndpointGroups groups;

    @Autowired
    DataSource dataSource;

    @Test
    void livenessDoesNotQueryTheDatabaseButFullHealthDoes() {
        assertThat(groups.get("liveness")).as("liveness group").isNotNull();
        assertThat(groups.get("liveness").isMember("db")).isFalse();
        assertThat(groups.getPrimary().isMember("db")).isTrue();
    }

    @Test
    void poolKeepsNoIdleConnectionsAndSendsNoKeepalive() throws Exception {
        HikariDataSource hikari = dataSource.unwrap(HikariDataSource.class);
        assertThat(hikari.getMinimumIdle()).isZero();
        assertThat(hikari.getIdleTimeout()).isLessThanOrEqualTo(120_000);
        assertThat(hikari.getKeepaliveTime()).isZero();
    }
}
