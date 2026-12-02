package com.geomaster.core.accounts;

import com.geomaster.core.plans.Plans;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Parsing and validation of operator plan grants (accounts-projects REQ-19). */
class PlanGrantsTest {

    private static final Plans PLANS = Plans.fromClasspath();

    @Test
    void emptyConfigGrantsNothing() {
        assertTrue(new PlanGrants("", PLANS).planFor("a@example.com").isEmpty());
        assertTrue(new PlanGrants(null, PLANS).planFor("a@example.com").isEmpty());
    }

    @Test
    void matchesEmailsCaseInsensitivelyAndIgnoresBlanks() {
        PlanGrants grants = new PlanGrants(" Owner@Example.com = premium ,, tester@example.com=pro ", PLANS);
        assertEquals(Optional.of("premium"), grants.planFor("owner@example.COM"));
        assertEquals(Optional.of("pro"), grants.planFor("tester@example.com"));
        assertFalse(grants.planFor("someone@example.com").isPresent());
        assertFalse(grants.planFor(null).isPresent());
    }

    @Test
    void unknownPlanIdFailsWithoutEchoingTheEmail() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> new PlanGrants("owner@example.com=platinum", PLANS));
        assertTrue(e.getMessage().contains("platinum"));
        assertFalse(e.getMessage().contains("owner@example.com"));
    }

    @Test
    void malformedEntryFails() {
        assertThrows(IllegalStateException.class, () -> new PlanGrants("owner@example.com", PLANS));
        assertThrows(IllegalStateException.class, () -> new PlanGrants("not-an-email=pro", PLANS));
        assertThrows(IllegalStateException.class, () -> new PlanGrants("owner@example.com=", PLANS));
    }
}
