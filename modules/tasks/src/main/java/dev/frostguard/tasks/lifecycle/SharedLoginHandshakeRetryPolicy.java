package dev.frostguard.tasks.lifecycle;

import java.time.Duration;
import java.time.Instant;

/**
 * Bounds shared-login Initialize retries so a stuck inconclusive screen cannot
 * spin handshake attempts forever (hours of Back spam until ADB dies).
 */
final class SharedLoginHandshakeRetryPolicy {

    /**
     * Outer Initialize attempts after each session timeout / abort. Matches the
     * in-session verify retry ceiling so both layers stop after three failures.
     */
    static final int MAX_OUTER_ATTEMPTS = 3;

    /** Minimum gap between inconclusive Back escalations within one attempt. */
    static final Duration INCONCLUSIVE_BACK_COOLDOWN = Duration.ofSeconds(30);

    /**
     * After outer attempts are exhausted, wait before the next Initialize rather
     * than bouncing every few seconds into another multi-timeout loop.
     */
    static final Duration FAILED_RETRY_DELAY = Duration.ofMinutes(2);

    /**
     * Extra settle after bootstrap Reconnect tap — cold Tips→loading often needs
     * longer than a normal character-switch reload before home chrome appears.
     */
    static final Duration POST_BOOTSTRAP_SETTLE = Duration.ofSeconds(15);

    /**
     * Handshake VERIFY must not treat a flaky profile sheet as a failed character
     * check. Bound sheet retries so a permanently unreadable profile cannot reopen
     * until the session timeout.
     */
    static final int MAX_INCONCLUSIVE_VERIFY_READS = 6;

    static boolean mayRetryInconclusiveVerify(int completedInconclusiveReads) {
        return completedInconclusiveReads < MAX_INCONCLUSIVE_VERIFY_READS;
    }

    private SharedLoginHandshakeRetryPolicy() {
    }

    static boolean mayRetryAfterAttempt(int completedAttempt) {
        return completedAttempt < MAX_OUTER_ATTEMPTS;
    }

    static boolean mayEscalateInconclusiveBack(Instant now, Instant nextAllowedAt) {
        if (now == null) {
            return false;
        }
        if (nextAllowedAt == null) {
            return true;
        }
        return !now.isBefore(nextAllowedAt);
    }

    static Instant nextInconclusiveBackAt(Instant now) {
        Instant base = now == null ? Instant.EPOCH : now;
        return base.plus(INCONCLUSIVE_BACK_COOLDOWN);
    }
}
