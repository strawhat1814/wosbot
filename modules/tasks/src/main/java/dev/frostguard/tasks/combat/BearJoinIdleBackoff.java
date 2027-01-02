package dev.frostguard.tasks.combat;

/**
 * Join stays on War for the trap window. Consecutive empty Solo→Rally
 * refreshes need a short settle so ADB and OpenCV are not hammered, while a
 * later green {@code +} still resets the wait.
 */
final class BearJoinIdleBackoff {

    static final long EMPTY_REFRESH_MIN_MS = 400L;
    static final long EMPTY_REFRESH_MAX_MS = 1_500L;
    static final long MARCH_QUEUE_FULL_MIN_MS = 5_000L;
    static final long MARCH_QUEUE_FULL_MAX_MS = 8_000L;
    static final int EMPTY_REFRESH_RAMP_STEPS = 5;
    // Live logs: tab taps under 60 ms apart rarely surfaced a rally, while
    // 100-250 ms gaps did far more often. The game needs time to leave Rally.
    static final long SOLO_TO_RALLY_MIN_MS = 200L;
    static final long SOLO_TO_RALLY_MAX_MS = 300L;

    private BearJoinIdleBackoff() {
    }

    static long soloToRallyDelayMs(double jitter01) {
        long span = SOLO_TO_RALLY_MAX_MS - SOLO_TO_RALLY_MIN_MS;
        return SOLO_TO_RALLY_MIN_MS + Math.round(clamp01(jitter01) * span);
    }

    static long emptyRefreshDelayMs(int consecutiveEmptyRefreshes, double jitter01) {
        if (consecutiveEmptyRefreshes <= 0) {
            return 0L;
        }
        int step = Math.min(consecutiveEmptyRefreshes, EMPTY_REFRESH_RAMP_STEPS) - 1;
        long span = EMPTY_REFRESH_MAX_MS - EMPTY_REFRESH_MIN_MS;
        long base = EMPTY_REFRESH_MIN_MS + (span * step) / (EMPTY_REFRESH_RAMP_STEPS - 1);
        return clamp(base + jitterOffset(base, jitter01), EMPTY_REFRESH_MIN_MS, EMPTY_REFRESH_MAX_MS);
    }

    static long marchQueueFullDelayMs(double jitter01) {
        long span = MARCH_QUEUE_FULL_MAX_MS - MARCH_QUEUE_FULL_MIN_MS;
        long base = MARCH_QUEUE_FULL_MIN_MS + Math.round(clamp01(jitter01) * span);
        return clamp(base, MARCH_QUEUE_FULL_MIN_MS, MARCH_QUEUE_FULL_MAX_MS);
    }

    private static long jitterOffset(long base, double jitter01) {
        // ±10% keeps the settle near the ramp without locking a fixed cadence.
        return Math.round((clamp01(jitter01) * 2.0d - 1.0d) * base * 0.10d);
    }

    private static double clamp01(double value) {
        if (Double.isNaN(value)) {
            return 0.5d;
        }
        return Math.max(0.0d, Math.min(1.0d, value));
    }

    private static long clamp(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }
}
