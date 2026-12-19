package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;

class HealInjuredRoutineTest {

    @Test
    void keepsOnlyEnoughTroopsForTheInstantWindow() {
        // Live healing frame: 600 selected troops and a 00:22:18 timer.
        assertEquals(2.23, HealInjuredRoutine.secondsPerTroop(22 * 60 + 18, 600), 0.01);
        assertArrayEquals(new int[] {2, 0},
                HealInjuredRoutine.reducedCounts(new int[] {600, 0}, 22 * 60 + 18, 5));
        assertArrayEquals(new int[] {1},
                HealInjuredRoutine.reducedCounts(new int[] {1}, 40, 5));
        assertArrayEquals(new int[] {600, 0},
                HealInjuredRoutine.reducedCounts(new int[] {600, 0}, 4, 5));
    }

    @Test
    void closedWindowAndUnknownOutcomeRetryInOneMinute() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 19, 14, 5, 0);
        assertEquals(now.plusMinutes(1), HealInjuredRoutine.nextCheckAt(now));
        assertTrue(HealInjuredRoutine.RETRY_FALLBACK.contains("fallback"));
        assertFalse(HealInjuredRoutine.RETRY_FALLBACK.contains("validated"));
    }

    @Test
    void healHelpTapStaysInsideTheMeasuredRightButton() {
        ImageSearchResultData heal = ImageSearchResultData.hit(576, 834, 96.0, 124, 38);
        AreaData tap = HealInjuredRoutine.buttonTapArea(heal);
        assertEquals(HealInjuredRoutine.HEAL_HELP_BUTTON_AREA, tap);
        assertTrue(HealInjuredRoutine.insideHealHelpButton(tap.topLeft()));
        assertTrue(HealInjuredRoutine.insideHealHelpButton(tap.bottomRight()));
        assertFalse(HealInjuredRoutine.insideHealHelpButton(new PointData(360, 850)));
        assertFalse(HealInjuredRoutine.insideHealHelpButton(new PointData(502, 850)));
        for (int i = 0; i < 200; i++) {
            assertTrue(HealInjuredRoutine.insideHealHelpButton(HealInjuredRoutine.randomButtonPoint()));
        }
        assertEquals(24, HealInjuredRoutine.RAPID_BURST);
        assertEquals(40, HealInjuredRoutine.RAPID_DELAY_MS);
        assertTrue(HealInjuredRoutine.instantTimer(Duration.ofSeconds(5)));
        assertFalse(HealInjuredRoutine.instantTimer(Duration.ofSeconds(6)));
        assertFalse(HealInjuredRoutine.instantTimer(null));
    }
}
