package dev.frostguard.api.configs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class PolarTerrorUnlimitedHuntDateTest {

    private static final LocalDate OVERRIDE_DAY = LocalDate.of(2026, 12, 23);
    private static final String SPECIAL_REWARDS = PolarTerrorMode.SPECIAL_REWARDS.getDisplayName();

    @Test
    void usesUnlimitedOnlyOnTheChosenUtcDay() {
        assertEquals(PolarTerrorMode.UNLIMITED,
                PolarTerrorUnlimitedHuntDate.resolveEffectiveMode(
                        SPECIAL_REWARDS, "2026-12-23", OVERRIDE_DAY));
        assertTrue(PolarTerrorUnlimitedHuntDate.isActive("2026-12-23", OVERRIDE_DAY));
    }

    @Test
    void returnsToStoredRewardsModeTheNextUtcDay() {
        assertEquals(PolarTerrorMode.SPECIAL_REWARDS,
                PolarTerrorUnlimitedHuntDate.resolveEffectiveMode(
                        SPECIAL_REWARDS, "2026-12-23", OVERRIDE_DAY.plusDays(1)));
        assertFalse(PolarTerrorUnlimitedHuntDate.isActive("2026-12-23", OVERRIDE_DAY.plusDays(1)));
    }

    @Test
    void keepsStoredModeBeforeTheChosenDay() {
        assertEquals(PolarTerrorMode.SPECIAL_REWARDS,
                PolarTerrorUnlimitedHuntDate.resolveEffectiveMode(
                        SPECIAL_REWARDS, "2026-12-23", OVERRIDE_DAY.minusDays(1)));
    }

    @Test
    void ignoresBlankAndMalformedDates() {
        assertEquals(PolarTerrorMode.SPECIAL_REWARDS,
                PolarTerrorUnlimitedHuntDate.resolveEffectiveMode(SPECIAL_REWARDS, "", OVERRIDE_DAY));
        assertEquals(PolarTerrorMode.SPECIAL_REWARDS,
                PolarTerrorUnlimitedHuntDate.resolveEffectiveMode(SPECIAL_REWARDS, "23-12-2026", OVERRIDE_DAY));
        assertEquals(PolarTerrorMode.UNLIMITED,
                PolarTerrorUnlimitedHuntDate.resolveEffectiveMode(
                        PolarTerrorMode.UNLIMITED.getDisplayName(), "not-a-date", OVERRIDE_DAY));
    }

    @Test
    void leavesPermanentUnlimitedModeUnchanged() {
        assertEquals(PolarTerrorMode.UNLIMITED,
                PolarTerrorUnlimitedHuntDate.resolveEffectiveMode(
                        PolarTerrorMode.UNLIMITED.getDisplayName(), "2026-12-23", OVERRIDE_DAY.plusDays(1)));
    }

    @Test
    void defaultsTheOverrideDateToEmpty() {
        assertEquals("", ConfigurationKeyEnum.POLAR_TERROR_UNLIMITED_HUNT_DATE_STRING.getDefaultValue());
    }
}
