package dev.frostguard.engine.sharedlogin;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Telegram-assisted handshake barrier for human + bot shared login.
 * Prep wait for {@link #signalNow} may be long; the armed Connect/Reconnect
 * race itself must stay short and screen-driven.
 */
public final class SharedLoginAssistedBarrier {

    public static final Duration DEFAULT_NOW_WAIT = Duration.ofMinutes(30);
    public static final Duration ARMED_SYNC_BUDGET = Duration.ofSeconds(60);
    /**
     * After "I will switch", bot ensures Reconnect is up, then counts down this
     * long before sending the in-game NOW (human already on Connect confirm).
     */
    public static final Duration PRE_NOW_ARM = Duration.ofSeconds(5);
    /**
     * After Telegram NOW is *sent*, wait this long before bot Reconnect so the
     * phone can receive NOW and the human can tap Connect. 0.8s was too short —
     * emu Reconnected before NOW arrived and the human tapped Reconnect instead.
     */
    public static final Duration POST_NOW_HUMAN_BEAT = Duration.ofMillis(2_500);
    /** Post-tap settle window while loading / ads clear before character verify. */
    public static final Duration POST_RECONNECT_SETTLE = Duration.ofSeconds(45);

    public enum Phase {
        IDLE,
        AWAITING_NOW,
        ARMED,
        AWAITING_HUMAN_CONNECT,
        CANCELLED,
        FAILED
    }

    /** Who performs Switch→Connect after NOW. */
    public enum ArmedRole {
        BOT_SWITCHER,
        HUMAN_SWITCHER
    }

    public static final class Session {
        private final String pairKey;
        private final long botProfileId;
        private final long humanProfileId;
        private final AtomicReference<Phase> phase = new AtomicReference<>(Phase.IDLE);
        private final AtomicReference<CountDownLatch> nowLatch = new AtomicReference<>();
        private final AtomicReference<CountDownLatch> connectedLatch = new AtomicReference<>();
        private final AtomicReference<String> failureReason = new AtomicReference<>();
        private final AtomicReference<String> cue = new AtomicReference<>();
        private final AtomicReference<ArmedRole> armedRole =
                new AtomicReference<>(ArmedRole.BOT_SWITCHER);
        private volatile Instant armedAt;
        private volatile boolean humanConnected;

        Session(String pairKey, long botProfileId, long humanProfileId) {
            this.pairKey = pairKey;
            this.botProfileId = botProfileId;
            this.humanProfileId = humanProfileId;
        }

        public String pairKey() {
            return pairKey;
        }

        public long botProfileId() {
            return botProfileId;
        }

        public long humanProfileId() {
            return humanProfileId;
        }

        public Phase phase() {
            return phase.get();
        }

        public String failureReason() {
            return failureReason.get();
        }

        public String cue() {
            return cue.get();
        }

        public void setCue(String text) {
            cue.set(text);
        }

        public ArmedRole armedRole() {
            return armedRole.get();
        }

        synchronized void beginAwaitNow() {
            phase.set(Phase.AWAITING_NOW);
            failureReason.set(null);
            armedAt = null;
            humanConnected = false;
            armedRole.set(ArmedRole.BOT_SWITCHER);
            nowLatch.set(new CountDownLatch(1));
            connectedLatch.set(null);
        }

        public boolean awaitNow(Duration timeout) throws InterruptedException {
            CountDownLatch latch = nowLatch.get();
            if (latch == null) {
                return false;
            }
            boolean signaled = latch.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
            // signalNow moves AWAITING_NOW → ARMED before counting down.
            return signaled && phase.get() == Phase.ARMED;
        }

        synchronized boolean signalNow(ArmedRole role) {
            if (phase.get() != Phase.AWAITING_NOW) {
                return false;
            }
            armedRole.set(role == null ? ArmedRole.BOT_SWITCHER : role);
            phase.set(Phase.ARMED);
            armedAt = Instant.now();
            CountDownLatch latch = nowLatch.get();
            if (latch != null) {
                latch.countDown();
            }
            return true;
        }

        /** After in-game NOW, wait for Telegram "I Connected" (or markConnected from emu watch). */
        public synchronized void beginAwaitHumanConnected() {
            humanConnected = false;
            phase.set(Phase.AWAITING_HUMAN_CONNECT);
            connectedLatch.set(new CountDownLatch(1));
        }

        public boolean awaitHumanConnected(Duration timeout) throws InterruptedException {
            if (humanConnected) {
                return true;
            }
            CountDownLatch latch = connectedLatch.get();
            if (latch == null) {
                return false;
            }
            latch.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
            return humanConnected;
        }

        public synchronized boolean signalHumanConnected() {
            Phase current = phase.get();
            if (current != Phase.AWAITING_HUMAN_CONNECT && current != Phase.ARMED) {
                return false;
            }
            phase.set(Phase.AWAITING_HUMAN_CONNECT);
            humanConnected = true;
            CountDownLatch latch = connectedLatch.get();
            if (latch != null) {
                latch.countDown();
            }
            return true;
        }

        public boolean isHumanConnected() {
            return humanConnected;
        }

        public boolean isArmed() {
            Phase p = phase.get();
            return p == Phase.ARMED || p == Phase.AWAITING_HUMAN_CONNECT;
        }

        public boolean armedExpired(Duration budget) {
            Instant at = armedAt;
            return at != null && Instant.now().isAfter(at.plus(budget));
        }

        public synchronized void cancel(String reason) {
            phase.set(Phase.CANCELLED);
            failureReason.set(reason);
            releaseLatches();
        }

        public synchronized void fail(String reason) {
            phase.set(Phase.FAILED);
            failureReason.set(reason);
            releaseLatches();
        }

        private void releaseLatches() {
            CountDownLatch now = nowLatch.get();
            if (now != null) {
                now.countDown();
            }
            CountDownLatch connected = connectedLatch.get();
            if (connected != null) {
                connected.countDown();
            }
        }
    }

    private static final ConcurrentMap<String, Session> BY_PAIR = new ConcurrentHashMap<>();

    private SharedLoginAssistedBarrier() {
    }

    /** Test-only reset. */
    public static void clear() {
        BY_PAIR.clear();
    }

    public static Session begin(SharedLoginPair pair, long botProfileId, long humanProfileId) {
        Objects.requireNonNull(pair, "pair");
        if (!pair.contains(botProfileId) || !pair.contains(humanProfileId)) {
            throw new IllegalArgumentException("profiles must belong to pair");
        }
        if (botProfileId == humanProfileId) {
            throw new IllegalArgumentException("bot and human profiles must differ");
        }
        Session session = new Session(pair.sessionKey(), botProfileId, humanProfileId);
        session.beginAwaitNow();
        BY_PAIR.put(pair.sessionKey(), session);
        return session;
    }

    public static Session get(String pairKey) {
        if (pairKey == null || pairKey.isBlank()) {
            return null;
        }
        return BY_PAIR.get(pairKey);
    }

    public static Session get(SharedLoginPair pair) {
        return pair == null ? null : get(pair.sessionKey());
    }

    public static boolean signalNow(String pairKey) {
        return signalNow(pairKey, ArmedRole.BOT_SWITCHER);
    }

    public static boolean signalNow(String pairKey, ArmedRole role) {
        Session session = get(pairKey);
        return session != null && session.signalNow(role);
    }

    public static boolean signalHumanConnected(String pairKey) {
        Session session = get(pairKey);
        return session != null && session.signalHumanConnected();
    }

    public static void drop(String pairKey) {
        if (pairKey != null) {
            BY_PAIR.remove(pairKey);
        }
    }

    public static void drop(SharedLoginPair pair) {
        if (pair != null) {
            drop(pair.sessionKey());
        }
    }
}
