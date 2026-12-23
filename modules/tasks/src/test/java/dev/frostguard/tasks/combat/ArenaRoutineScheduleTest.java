package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

import org.junit.jupiter.api.Test;

class ArenaRoutineScheduleTest {

    private static final LocalDateTime ACTIVATION = LocalDateTime.of(2026, 12, 24, 1, 50);
    private static final LocalDateTime CUTOFF = LocalDateTime.of(2026, 12, 24, 1, 56);

    @Test
    void keepsActivationWhenJitterIsZero() {
        assertEquals(ACTIVATION, ArenaRoutine.boundedArenaStart(ACTIVATION, CUTOFF, Duration.ZERO));
    }

    @Test
    void capsArenaJitterAtTwoMinutes() {
        LocalDateTime start = ArenaRoutine.boundedArenaStart(ACTIVATION, CUTOFF, Duration.ofMinutes(9));
        assertEquals(ACTIVATION.plusMinutes(2), start);
    }

    @Test
    void keepsJitteredStartInsideTheWindowCutoff() {
        LocalDateTime lateActivation = LocalDateTime.of(2026, 12, 24, 1, 55);
        LocalDateTime start = ArenaRoutine.boundedArenaStart(lateActivation, CUTOFF, Duration.ofMinutes(2));
        assertEquals(CUTOFF, start);
        assertFalse(start.isAfter(CUTOFF));
    }

    @Test
    void pullsARestoredScheduleBackInsideTheTwoMinuteBand() {
        ZonedDateTime nowUtc = ZonedDateTime.of(2026, 12, 23, 16, 24, 0, 0, ZoneOffset.UTC);
        LocalDateTime saved = LocalDateTime.of(2026, 12, 24, 2, 47);
        LocalDateTime aligned = ArenaRoutine.alignSavedArenaSchedule(
                saved, "23:50", nowUtc, ZoneOffset.UTC, Duration.ofMinutes(1));

        assertEquals(LocalDateTime.of(2026, 12, 23, 23, 51), aligned);
        assertTrue(Duration.between(LocalDateTime.of(2026, 12, 23, 23, 50), aligned).compareTo(Duration.ofMinutes(2)) <= 0);
    }

    @Test
    void keepsARestoredScheduleAlreadyInsideTheTwoMinuteBand() {
        ZonedDateTime nowUtc = ZonedDateTime.of(2026, 12, 23, 16, 24, 0, 0, ZoneOffset.UTC);
        LocalDateTime saved = LocalDateTime.of(2026, 12, 23, 23, 51);
        LocalDateTime aligned = ArenaRoutine.alignSavedArenaSchedule(
                saved, "23:50", nowUtc, ZoneOffset.UTC, Duration.ofMinutes(2));

        assertEquals(saved, aligned);
    }

    @Test
    void randomArenaJitterNeverExceedsTwoMinutes() {
        for (int i = 0; i < 40; i++) {
            Duration jitter = ArenaRoutine.randomArenaJitter();
            assertFalse(jitter.isNegative());
            assertTrue(jitter.compareTo(ArenaRoutine.MAX_SCHEDULE_JITTER) <= 0);
        }
    }
}
