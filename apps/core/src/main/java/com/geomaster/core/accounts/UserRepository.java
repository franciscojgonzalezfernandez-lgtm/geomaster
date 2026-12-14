package com.geomaster.core.accounts;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/** {@code app_user} access for the authenticated user only (the id always comes from the token). */
@Repository
public class UserRepository {

    private final JdbcClient db;

    public UserRepository(JdbcClient db) {
        this.db = db;
    }

    /** Lock the user's row so concurrent first sign-ins provision exactly one account (REQ-2). */
    public Optional<AppUser> lockById(UUID userId) {
        return db.sql("SELECT id, email, name, interface_locale FROM app_user WHERE id = :id FOR UPDATE")
                .param("id", userId)
                .query(AppUser.class)
                .optional();
    }

    public Optional<AppUser> updateInterfaceLocale(UUID userId, String locale) {
        return db.sql("""
                UPDATE app_user SET interface_locale = :locale, updated_at = now()
                WHERE id = :id
                RETURNING id, email, name, interface_locale
                """)
                .param("id", userId)
                .param("locale", locale)
                .query(AppUser.class)
                .optional();
    }

    /**
     * Delete the user, with sessions and sign-in identities (cascade) and unused sign-in links, unless
     * they still belong to another account (REQ-18).
     */
    public void deleteIfWithoutAccount(UUID userId) {
        db.sql("""
                WITH gone AS (
                    DELETE FROM app_user u
                    WHERE u.id = :id AND NOT EXISTS (SELECT 1 FROM account_member m WHERE m.user_id = u.id)
                    RETURNING u.email
                )
                DELETE FROM auth_verification v USING gone
                WHERE strpos(lower(v.value), '"' || lower(gone.email::text) || '"') > 0
                """)
                .param("id", userId)
                .update();
    }
}
