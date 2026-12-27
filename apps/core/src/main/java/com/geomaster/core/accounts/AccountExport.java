package com.geomaster.core.accounts;

import com.geomaster.core.api.ForbiddenException;
import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.tenant.TenantContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.time.Instant;
import java.util.UUID;

/**
 * Everything the account owns as one JSON document (REQ-20). Each section is one statement whose rows
 * Postgres turns into JSON; rows are read with a cursor, so the size of the account does not matter.
 * Columns are listed by hand: tokens, internal costs and job state stay out.
 */
@Component
public class AccountExport {

    private static final int FETCH_SIZE = 200;

    record Section(String name, boolean single, String sql) {}

    private static Section one(String name, String sql) {
        return new Section(name, true, sql);
    }

    private static Section many(String name, String sql) {
        return new Section(name, false, sql);
    }

    /** Only these may name a tenant table; the test checks the list against the live schema. */
    static final Section[] SECTIONS = {
        one("user", """
                SELECT id, email, email_verified, name, image, interface_locale, created_at, updated_at
                FROM app_user WHERE id = :userId"""),
        many("sign_in_providers", """
                SELECT provider_id, provider_account_id, created_at
                FROM auth_identity WHERE user_id = :userId ORDER BY created_at"""),
        many("sign_in_sessions", """
                SELECT ip_address, user_agent, created_at, expires_at
                FROM auth_session WHERE user_id = :userId ORDER BY created_at"""),
        one("account", """
                SELECT a.id, a.name, a.plan_id, a.created_at, m.role AS your_role
                FROM account a JOIN account_member m ON m.account_id = a.id AND m.user_id = :userId
                WHERE a.id = :accountId"""),
        one("notifications", """
                SELECT coalesce(np.scan_emails, true) AS scan_emails, coalesce(np.weekly_summary, true) AS weekly_summary
                FROM app_user u LEFT JOIN notification_preference np ON np.user_id = u.id
                WHERE u.id = :userId"""),
        one("subscription", """
                SELECT stripe_customer_id, stripe_subscription_id, plan_id, billing_interval, currency, status,
                       current_period_end, cancel_at_period_end, updated_at
                FROM account_billing WHERE account_id = :accountId"""),
        many("projects", """
                SELECT p.id, p.domain, p.country, p.region, p.status, p.created_at,
                       (SELECT coalesce(json_agg(l.locale ORDER BY l.locale), '[]'::json)
                        FROM project_language l WHERE l.project_id = p.id) AS languages
                FROM project p WHERE p.account_id = :accountId ORDER BY p.created_at"""),
        many("business_profiles", """
                SELECT project_id, brand, category, offering, location, confirmed_at, created_at, updated_at
                FROM project_profile WHERE account_id = :accountId ORDER BY created_at"""),
        many("brands", """
                SELECT b.id, b.project_id, b.kind, b.name, b.created_at, b.deleted_at,
                       (SELECT coalesce(json_agg(json_build_object('kind', a.kind, 'value', a.value) ORDER BY a.created_at, a.id), '[]'::json)
                        FROM brand_alias a WHERE a.brand_id = b.id AND a.account_id = :accountId AND a.deleted_at IS NULL) AS aliases
                FROM brand b WHERE b.account_id = :accountId ORDER BY b.created_at, b.id"""),
        many("prompts", """
                SELECT p.id, p.project_id, p.locale, p.topic, p.is_key, p.created_at, p.deleted_at,
                       (SELECT json_agg(json_build_object('version', v.version, 'text', v.text, 'created_at', v.created_at) ORDER BY v.version)
                        FROM prompt_version v WHERE v.prompt_id = p.id AND v.account_id = :accountId) AS versions
                FROM prompt p WHERE p.account_id = :accountId ORDER BY p.created_at, p.id"""),
        many("scans", """
                SELECT id, project_id, status, trigger, scope, samples, units_total, units_done, units_failed,
                       created_at, started_at, finished_at, analysed_at
                FROM scan WHERE account_id = :accountId ORDER BY created_at, id"""),
        many("answers", """
                SELECT u.id, u.scan_id, u.prompt_id, u.prompt_version, u.engine, u.locale, u.sample, u.status,
                       l.model, l.model_version, l.answer_text, l.search_queries, l.created_at AS answered_at,
                       (SELECT coalesce(json_agg(json_build_object('name', m.extracted_name, 'brand_id', m.brand_id,
                                   'position', m.position, 'sentiment', m.sentiment, 'recommended', m.recommended) ORDER BY m.position), '[]'::json)
                        FROM scan_mention m WHERE m.scan_unit_id = u.id AND m.account_id = :accountId) AS mentions,
                       (SELECT coalesce(json_agg(json_build_object('url', c.url, 'class', c.class) ORDER BY c.url), '[]'::json)
                        FROM scan_citation c WHERE c.scan_unit_id = u.id AND c.account_id = :accountId) AS citations
                FROM scan_unit u LEFT JOIN llm_call l ON l.id = u.llm_call_id
                WHERE u.account_id = :accountId ORDER BY u.created_at, u.id"""),
        many("scores", """
                SELECT s.id, s.project_id, s.scan_id, s.formula_version, s.answers, s.score, s.score_low, s.score_high,
                       s.p, s.r, s.v, s.a, s.t, s.computed_at,
                       (SELECT coalesce(json_agg(json_build_object('engine', e.engine, 'answers', e.answers,
                                   'presence', e.presence, 'low', e.low, 'high', e.high) ORDER BY e.engine), '[]'::json)
                        FROM score_snapshot_engine e WHERE e.snapshot_id = s.id AND e.account_id = :accountId) AS engines,
                       (SELECT coalesce(json_agg(json_build_object('brand_id', b.brand_id, 'mentions', b.mentions,
                                   'share', b.share, 'low', b.low, 'high', b.high) ORDER BY b.mentions DESC, b.brand_id), '[]'::json)
                        FROM score_snapshot_brand b WHERE b.snapshot_id = s.id AND b.account_id = :accountId) AS brands
                FROM score_snapshot s WHERE s.account_id = :accountId ORDER BY s.computed_at, s.id"""),
        many("recommendations", """
                SELECT id, project_id, type, target, measurement_locale, status, priority_label, impact, effort, confidence,
                       points_low, points_high, affected, evidence, text, baseline, verification, created_at, done_at, updated_at
                FROM recommendation WHERE account_id = :accountId ORDER BY created_at, id"""),
        many("artifacts", """
                SELECT id, project_id, recommendation_id, type, locale, version, status, content, edited_content, sources,
                       created_at, updated_at
                FROM artifact WHERE account_id = :accountId ORDER BY created_at, id"""),
        many("indexed_pages", """
                SELECT project_id, url, kind, locale, status, fetched_at
                FROM index_page WHERE account_id = :accountId ORDER BY created_at, id"""),
        many("web_audits", """
                SELECT id, project_id, trigger, status, reason, version, score, checks, created_at, finished_at
                FROM web_audit WHERE account_id = :accountId ORDER BY created_at, id"""),
    };

    private final JdbcClient db;
    private final AccountRepository accounts;

    public AccountExport(JdbcClient db, AccountRepository accounts) {
        this.db = db;
        this.accounts = accounts;
    }

    /** Write the current account's data; owners only, as for deletion. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public void writeTo(Writer out) throws IOException {
        UUID accountId = TenantContext.accountId();
        UUID userId = TenantContext.userId();
        accounts.findForMember(accountId, userId).orElseThrow(() -> new NotFoundException("account"));
        if (!accounts.isOwner(accountId, userId)) {
            throw new ForbiddenException("only an account owner can export the account");
        }
        out.write("{\"format\":\"geomaster-export-1\",\"exported_at\":\"" + Instant.now() + "\"");
        for (Section section : SECTIONS) {
            out.write(",\n\"" + section.name() + "\":" + (section.single() ? "" : "["));
            int rows = writeRows(section, accountId, userId, out);
            out.write(section.single() ? (rows == 0 ? "null" : "") : "]");
        }
        out.write("}\n");
    }

    private int writeRows(Section section, UUID accountId, UUID userId, Writer out) {
        int[] rows = {0};
        db.sql("SELECT row_to_json(x)::text FROM (" + section.sql() + ") x")
                .withFetchSize(FETCH_SIZE)
                .param("accountId", accountId)
                .param("userId", userId)
                .query(rs -> {
                    try {
                        out.write(rows[0]++ == 0 ? "\n" : ",\n");
                        out.write(rs.getString(1));
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
        return rows[0];
    }
}
