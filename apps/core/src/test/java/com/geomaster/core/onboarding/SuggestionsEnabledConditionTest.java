package com.geomaster.core.onboarding;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SuggestionsEnabledConditionTest {

    @Test
    void onByDefaultWhenTheKeyIsSet() {
        assertTrue(SuggestionsEnabledCondition.enabled(null, "sk-ant-test"));
        assertTrue(SuggestionsEnabledCondition.enabled("", "sk-ant-test"));
    }

    @Test
    void offByDefaultWithoutAKey() {
        assertFalse(SuggestionsEnabledCondition.enabled(null, null));
        assertFalse(SuggestionsEnabledCondition.enabled(" ", ""));
    }

    @Test
    void anExplicitFlagWins() {
        assertFalse(SuggestionsEnabledCondition.enabled("false", "sk-ant-test"));
        assertTrue(SuggestionsEnabledCondition.enabled("true", null));
    }
}
