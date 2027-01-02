package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BearJoinIdleBackoffTest {

    @Test
    void firstEmptyRefreshSettlesAtFourHundredMilliseconds() {
        assertEquals(400L, BearJoinIdleBackoff.emptyRefreshDelayMs(1, 0.5d));
    }

    @Test
    void consecutiveEmptyRefreshesRampTowardOneAndAHalfSeconds() {
        long first = BearJoinIdleBackoff.emptyRefreshDelayMs(1, 0.5d);
        long mid = BearJoinIdleBackoff.emptyRefreshDelayMs(3, 0.5d);
        long last = BearJoinIdleBackoff.emptyRefreshDelayMs(5, 0.5d);
        assertTrue(first < mid);
        assertTrue(mid < last);
        assertEquals(1_500L, last);
        assertEquals(1_500L, BearJoinIdleBackoff.emptyRefreshDelayMs(12, 0.5d));
    }

    @Test
    void emptyRefreshJitterStaysInsideTheSettleWindow() {
        for (int consecutive = 1; consecutive <= 8; consecutive++) {
            long low = BearJoinIdleBackoff.emptyRefreshDelayMs(consecutive, 0.0d);
            long high = BearJoinIdleBackoff.emptyRefreshDelayMs(consecutive, 1.0d);
            assertTrue(low >= BearJoinIdleBackoff.EMPTY_REFRESH_MIN_MS);
            assertTrue(high <= BearJoinIdleBackoff.EMPTY_REFRESH_MAX_MS);
            assertTrue(low <= high);
        }
    }

    @Test
    void marchQueueFullBackoffStaysBetweenFiveAndEightSeconds() {
        assertEquals(5_000L, BearJoinIdleBackoff.marchQueueFullDelayMs(0.0d));
        assertEquals(8_000L, BearJoinIdleBackoff.marchQueueFullDelayMs(1.0d));
        long mid = BearJoinIdleBackoff.marchQueueFullDelayMs(0.5d);
        assertTrue(mid >= 5_000L && mid <= 8_000L);
    }

    @Test
    void soloToRallyPauseStaysBetweenTwoAndThreeHundredMilliseconds() {
        assertEquals(200L, BearJoinIdleBackoff.soloToRallyDelayMs(0.0d));
        assertEquals(250L, BearJoinIdleBackoff.soloToRallyDelayMs(0.5d));
        assertEquals(300L, BearJoinIdleBackoff.soloToRallyDelayMs(1.0d));
        assertEquals(300L, BearJoinIdleBackoff.soloToRallyDelayMs(4.0d));
    }

    @Test
    void noEmptyRefreshMeansNoSettleDelay() {
        assertEquals(0L, BearJoinIdleBackoff.emptyRefreshDelayMs(0, 0.5d));
    }
}
