package dev.frostguard.engine.schedule.preempt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;

class FeastEventPreemptionRuleTest {

    @Test
    void enabledOnlyWhenEventsToggleIsOn() {
        AccountDescriptor profile = new AccountDescriptor(1L);
        assertFalse(FeastEventPreemptionRule.isEnabled(profile));

        profile.setConfig(ConfigurationKeyEnum.FEAST_EVENT_BOOL, false);
        assertFalse(FeastEventPreemptionRule.isEnabled(profile));

        profile.setConfig(ConfigurationKeyEnum.FEAST_EVENT_BOOL, true);
        assertTrue(FeastEventPreemptionRule.isEnabled(profile));
    }

    @Test
    void preemptsIntoFeastTask() {
        assertEquals(TpDailyTaskEnum.EVENT_FEAST,
                new FeastEventPreemptionRule().getTaskToExecute());
    }

    @Test
    void postWaveCooldownBlocksImmediateRetrigger() {
        long profileId = 42L;
        assertFalse(FeastEventPreemptionRule.isInPostWaveCooldown(profileId));
        FeastEventPreemptionRule.markWaveFinished(profileId);
        assertTrue(FeastEventPreemptionRule.isInPostWaveCooldown(profileId));
        FeastEventPreemptionRule.clearWaveCooldown(profileId);
        assertFalse(FeastEventPreemptionRule.isInPostWaveCooldown(profileId));
    }
}
