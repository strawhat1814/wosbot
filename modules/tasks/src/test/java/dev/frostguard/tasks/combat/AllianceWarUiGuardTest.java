package dev.frostguard.tasks.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AllianceWarUiGuardTest {

    @Test
    void warTitleAllowsSoloRallyEvenIfHomeWarIconIsAlsoVisible() {
        AllianceWarUiGuard.State state = AllianceWarUiGuard.decide(true, true);
        assertEquals(AllianceWarUiGuard.State.OPEN, state);
        assertTrue(AllianceWarUiGuard.mayTapWarTabs(state));
    }

    @Test
    void missingWarTitleOnWorldReopensInsteadOfTappingSoloRally() {
        AllianceWarUiGuard.State state = AllianceWarUiGuard.decide(false, true);
        assertEquals(AllianceWarUiGuard.State.REOPEN, state);
        assertFalse(AllianceWarUiGuard.mayTapWarTabs(state));
    }

    @Test
    void missingWarTitleAndHomeWarIconBlocksSoloRallyOnWorld() {
        AllianceWarUiGuard.State state = AllianceWarUiGuard.decide(false, false);
        assertEquals(AllianceWarUiGuard.State.BLOCKED, state);
        assertFalse(AllianceWarUiGuard.mayTapWarTabs(state));
    }
}
