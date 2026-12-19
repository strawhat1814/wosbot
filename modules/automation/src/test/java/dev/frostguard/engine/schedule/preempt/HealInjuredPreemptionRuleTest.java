package dev.frostguard.engine.schedule.preempt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;

class HealInjuredPreemptionRuleTest {

    @Test
    void staysOffUntilTheEventsToggleIsOn() {
        AccountDescriptor profile = new AccountDescriptor(1L);
        String previous = System.getProperty(dev.frostguard.api.runtime.HealOnlyMode.PROPERTY);
        try {
            System.clearProperty(dev.frostguard.api.runtime.HealOnlyMode.PROPERTY);
            profile.setConfig(ConfigurationKeyEnum.HEAL_INJURED_BOOL, true);
            assertFalse(HealInjuredPreemptionRule.isEnabled(profile));

            System.setProperty(dev.frostguard.api.runtime.HealOnlyMode.PROPERTY, "true");
            assertFalse(HealInjuredPreemptionRule.isEnabled(new AccountDescriptor(1L)));

            profile.setConfig(ConfigurationKeyEnum.HEAL_INJURED_BOOL, false);
            assertFalse(HealInjuredPreemptionRule.isEnabled(profile));

            profile.setConfig(ConfigurationKeyEnum.HEAL_INJURED_BOOL, true);
            assertTrue(HealInjuredPreemptionRule.isEnabled(profile));
        } finally {
            if (previous == null) {
                System.clearProperty(dev.frostguard.api.runtime.HealOnlyMode.PROPERTY);
            } else {
                System.setProperty(dev.frostguard.api.runtime.HealOnlyMode.PROPERTY, previous);
            }
        }
    }

    @Test
    void preemptsIntoHealInjuredTask() {
        assertEquals(TpDailyTaskEnum.HEAL_INJURED,
                new HealInjuredPreemptionRule().getTaskToExecute());
    }
}
