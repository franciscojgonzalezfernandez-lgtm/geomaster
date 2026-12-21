package com.geomaster.core.scan;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Runs {@link WeeklyScanScheduler} on a cron (default: minute 7 of every hour, UTC) and the
 * {@link ScanRepairer} sweep every 10 minutes. Off with
 * {@code geomaster.scan.scheduler.enabled=false}, as in tests, which call {@code runOnce()} themselves.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "geomaster.scan.scheduler.enabled", havingValue = "true", matchIfMissing = true)
class ScanSchedulerConfig {

    private final WeeklyScanScheduler scheduler;
    private final ScanRepairer repairer;

    ScanSchedulerConfig(WeeklyScanScheduler scheduler, ScanRepairer repairer) {
        this.scheduler = scheduler;
        this.repairer = repairer;
    }

    /**
     * Reopen scans whose answers or extractions failed (REQ-19); soon after boot, then at the idle
     * ceiling (15 min), so an idle core leaves the database alone (idle-database REQ-5). The shortest
     * repair spacing is 30 min.
     */
    @Scheduled(initialDelayString = "${geomaster.scan.repair.initial-delay:60s}",
               fixedDelayString = "${geomaster.scan.repair.interval:${geomaster.jobs.idle-ceiling:15m}}")
    void repair() {
        repairer.repairDue();
    }

    @Scheduled(cron = "${geomaster.scan.scheduler.cron:0 7 * * * *}", zone = "UTC")
    void tick() {
        scheduler.runOnce();
    }
}
