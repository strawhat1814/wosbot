package dev.frostguard.api.runtime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;

class HealOnlyModeTest {

    @Test
    void propertyWinsOverTheEnvironmentFlag() {
        assertTrue(HealOnlyMode.enabled("true", "false"));
        assertFalse(HealOnlyMode.enabled("false", "true"));
        assertTrue(HealOnlyMode.enabled(" ", "true"));
        assertFalse(HealOnlyMode.enabled(null, null));
    }

    @Test
    void farmingLaunchesHideHealAndHealLaunchesKeepOnlyHeal() {
        String previous = System.getProperty(HealOnlyMode.PROPERTY);
        try {
            System.clearProperty(HealOnlyMode.PROPERTY);
            assertTrue(HealOnlyMode.allows(TpDailyTaskEnum.INTEL));
            assertFalse(HealOnlyMode.allows(TpDailyTaskEnum.HEAL_INJURED));
            assertTrue(HealOnlyMode.showsSidebarModule("GatherLayout"));

            System.setProperty(HealOnlyMode.PROPERTY, "true");
            assertTrue(HealOnlyMode.allows(TpDailyTaskEnum.INITIALIZE));
            assertTrue(HealOnlyMode.allows(TpDailyTaskEnum.HEAL_INJURED));
            assertFalse(HealOnlyMode.allows(TpDailyTaskEnum.SKIP_TUTORIAL));
            assertFalse(HealOnlyMode.allows(TpDailyTaskEnum.INTEL));
            assertFalse(HealOnlyMode.allows(TpDailyTaskEnum.CUSTOM_TASK));
            assertTrue(HealOnlyMode.showsSidebarModule("EventsLayout"));
            assertTrue(HealOnlyMode.showsSidebarModule("CharacterLayout"));
            assertFalse(HealOnlyMode.showsSidebarModule("GatherLayout"));
            assertFalse(HealOnlyMode.showsSidebarModule("SkipTutorialLayout"));
        } finally {
            if (previous == null) {
                System.clearProperty(HealOnlyMode.PROPERTY);
            } else {
                System.setProperty(HealOnlyMode.PROPERTY, previous);
            }
        }
    }
}
