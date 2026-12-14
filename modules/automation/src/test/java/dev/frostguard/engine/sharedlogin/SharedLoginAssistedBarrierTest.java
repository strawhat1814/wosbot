package dev.frostguard.engine.sharedlogin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AccountDescriptor;

class SharedLoginAssistedBarrierTest {

    @AfterEach
    void clear() {
        SharedLoginAssistedBarrier.clear();
    }

    @Test
    void signalNowArmsWithChosenRole() throws Exception {
        SharedLoginPair pair = pair();
        SharedLoginAssistedBarrier.Session session =
                SharedLoginAssistedBarrier.begin(pair, 2L, 1L);
        assertEquals(SharedLoginAssistedBarrier.Phase.AWAITING_NOW, session.phase());

        AtomicBoolean signaled = new AtomicBoolean();
        Thread waiter = new Thread(() -> {
            try {
                signaled.set(session.awaitNow(Duration.ofSeconds(2)));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }, "assisted-now-waiter");
        waiter.start();
        Thread.sleep(50);
        assertTrue(SharedLoginAssistedBarrier.signalNow(
                pair.sessionKey(), SharedLoginAssistedBarrier.ArmedRole.HUMAN_SWITCHER));
        waiter.join(2_000);
        assertTrue(signaled.get());
        assertEquals(SharedLoginAssistedBarrier.Phase.ARMED, session.phase());
        assertEquals(SharedLoginAssistedBarrier.ArmedRole.HUMAN_SWITCHER, session.armedRole());
    }

    @Test
    void signalHumanConnectedReleasesWait() throws Exception {
        SharedLoginPair pair = pair();
        SharedLoginAssistedBarrier.Session session =
                SharedLoginAssistedBarrier.begin(pair, 2L, 1L);
        assertTrue(SharedLoginAssistedBarrier.signalNow(
                pair.sessionKey(), SharedLoginAssistedBarrier.ArmedRole.HUMAN_SWITCHER));
        session.beginAwaitHumanConnected();
        AtomicBoolean connected = new AtomicBoolean();
        Thread waiter = new Thread(() -> {
            try {
                connected.set(session.awaitHumanConnected(Duration.ofSeconds(2)));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }, "assisted-connected-waiter");
        waiter.start();
        Thread.sleep(50);
        assertTrue(SharedLoginAssistedBarrier.signalHumanConnected(pair.sessionKey()));
        waiter.join(2_000);
        assertTrue(connected.get());
        assertTrue(session.isHumanConnected());
    }

    @Test
    void cancelFailsAwaitNow() throws Exception {
        SharedLoginPair pair = pair();
        SharedLoginAssistedBarrier.Session session =
                SharedLoginAssistedBarrier.begin(pair, 2L, 1L);
        AtomicBoolean signaled = new AtomicBoolean(true);
        Thread waiter = new Thread(() -> {
            try {
                signaled.set(session.awaitNow(Duration.ofSeconds(2)));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }, "assisted-now-cancel");
        waiter.start();
        Thread.sleep(50);
        session.cancel("test cancel");
        waiter.join(2_000);
        assertFalse(signaled.get());
        assertEquals(SharedLoginAssistedBarrier.Phase.CANCELLED, session.phase());
    }

    @Test
    void peerQueueActivePredicate() {
        SharedLoginPair pair = pair();
        assertTrue(SharedLoginPeerQueues.isPeerQueueActive(pair, 1L, id -> id == 2L));
        assertFalse(SharedLoginPeerQueues.isPeerQueueActive(pair, 1L, id -> false));
    }

    private static SharedLoginPair pair() {
        AccountDescriptor a = new AccountDescriptor(
                1L, "A", "1", true, 50L, 0L, null, "CharOne", null, null, 2L);
        AccountDescriptor b = new AccountDescriptor(
                2L, "B", "2", true, 50L, 0L, null, "CharTwo", null, null, 1L);
        return SharedLoginPair.resolve(a, Map.of(1L, a, 2L, b)::get).orElseThrow();
    }
}
