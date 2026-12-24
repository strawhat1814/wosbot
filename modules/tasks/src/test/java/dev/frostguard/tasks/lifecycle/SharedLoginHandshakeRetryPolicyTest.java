package dev.frostguard.tasks.lifecycle;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedLoginHandshakeRetryPolicyTest {

    @Test
    void capsOuterHandshakeAttemptsSoInitializeCannotLoopForever() {
        assertTrue(SharedLoginHandshakeRetryPolicy.mayRetryAfterAttempt(1));
        assertTrue(SharedLoginHandshakeRetryPolicy.mayRetryAfterAttempt(2));
        assertFalse(SharedLoginHandshakeRetryPolicy.mayRetryAfterAttempt(3));
        assertEquals(3, SharedLoginHandshakeRetryPolicy.MAX_OUTER_ATTEMPTS);
    }

    @Test
    void rateLimitsInconclusiveBackEscalation() {
        Instant now = Instant.parse("2026-12-14T15:00:00Z");
        assertTrue(SharedLoginHandshakeRetryPolicy.mayEscalateInconclusiveBack(now, null));
        assertTrue(SharedLoginHandshakeRetryPolicy.mayEscalateInconclusiveBack(now, Instant.EPOCH));

        Instant next = SharedLoginHandshakeRetryPolicy.nextInconclusiveBackAt(now);
        assertEquals(now.plus(SharedLoginHandshakeRetryPolicy.INCONCLUSIVE_BACK_COOLDOWN), next);
        assertFalse(SharedLoginHandshakeRetryPolicy.mayEscalateInconclusiveBack(now.plusSeconds(10), next));
        assertTrue(SharedLoginHandshakeRetryPolicy.mayEscalateInconclusiveBack(next, next));
    }

    @Test
    void usesLongerBackoffAfterExhaustedHandshakeAttempts() {
        assertEquals(Duration.ofMinutes(2), SharedLoginHandshakeRetryPolicy.FAILED_RETRY_DELAY);
        assertEquals(Duration.ofSeconds(30), SharedLoginHandshakeRetryPolicy.INCONCLUSIVE_BACK_COOLDOWN);
        assertEquals(Duration.ofSeconds(15), SharedLoginHandshakeRetryPolicy.POST_BOOTSTRAP_SETTLE);
    }

    @Test
    void retriesInconclusiveHandshakeVerifyWithoutResettingThePair() {
        assertTrue(SharedLoginHandshakeRetryPolicy.mayRetryInconclusiveVerify(1));
        assertTrue(SharedLoginHandshakeRetryPolicy.mayRetryInconclusiveVerify(5));
        assertFalse(SharedLoginHandshakeRetryPolicy.mayRetryInconclusiveVerify(6));
        assertEquals(6, SharedLoginHandshakeRetryPolicy.MAX_INCONCLUSIVE_VERIFY_READS);
    }
}
