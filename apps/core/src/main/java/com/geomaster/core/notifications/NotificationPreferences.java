package com.geomaster.core.notifications;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/** Which emails a user wants (notifications REQ-7): theirs alone, whatever accounts they belong to. */
@Repository
public class NotificationPreferences {

    public record Choice(boolean scanEmails, boolean weeklySummary) {
    }

    private final JdbcClient db;

    public NotificationPreferences(JdbcClient db) {
        this.db = db;
    }

    /** Changes what is not null and returns the result; every kind is on until its user says otherwise. */
    public Choice update(UUID userId, Boolean scanEmails, Boolean weeklySummary) {
        return db.sql("""
                INSERT INTO notification_preference AS np (user_id, scan_emails, weekly_summary)
                VALUES (:user, coalesce(:scan::boolean, true), coalesce(:weekly::boolean, true))
                ON CONFLICT (user_id) DO UPDATE
                SET scan_emails = coalesce(:scan::boolean, np.scan_emails),
                    weekly_summary = coalesce(:weekly::boolean, np.weekly_summary),
                    updated_at = now()
                RETURNING scan_emails, weekly_summary
                """).param("user", userId).param("scan", scanEmails).param("weekly", weeklySummary)
                .query((rs, i) -> new Choice(rs.getBoolean(1), rs.getBoolean(2))).single();
    }
}
