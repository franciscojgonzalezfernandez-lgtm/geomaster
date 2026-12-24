package com.geomaster.core.notifications;

import com.geomaster.core.jobs.JobsProperties;
import com.geomaster.core.jobs.WorkSignal;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(NotificationProperties.class)
public class NotificationConfig {

    @Bean
    NotificationRepository notificationRepository(JdbcClient db) {
        return new NotificationRepository(db);
    }

    /** Starts only where enabled ({@code NOTIFICATIONS_ENABLED}, default off); tests build their own with a fake sender. */
    @Bean
    NotificationWorker notificationWorker(NotificationRepository outbox, NotificationProperties props, WorkSignal signal,
                                          JobsProperties jobs) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        return new NotificationWorker(outbox, new HttpNotificationSender(http, props.webUrl(), props.timeout()), props,
                signal, jobs, Clock.systemUTC());
    }
}
