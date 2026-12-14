package dev.frostguard.engine.sharedlogin;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import dev.frostguard.api.domain.AccountDescriptor;

/**
 * Operator-selected presence for a shared-login pair.
 * <ul>
 *   <li>{@link Mode#DUAL} — both sides are Frostguard (coordinated handshake).</li>
 *   <li>{@link Mode#SOLO_OFFLINE} — peer queue is missing; bot side may farm alone
 *       after a conclusive owned-character verify/switch.</li>
 *   <li>{@link Mode#HUMAN_HOLDING} — operator plays one character; the peer profile
 *       is the bot side and uses the Telegram-assisted handshake.</li>
 * </ul>
 */
public final class SharedLoginPresence {

    public enum Mode {
        DUAL,
        SOLO_OFFLINE,
        HUMAN_HOLDING
    }

    public record State(Mode mode, Long humanProfileId, Instant updatedAt) {
        public State {
            Objects.requireNonNull(mode, "mode");
            Objects.requireNonNull(updatedAt, "updatedAt");
            if (mode == Mode.HUMAN_HOLDING && (humanProfileId == null || humanProfileId <= 0L)) {
                throw new IllegalArgumentException("HUMAN_HOLDING requires humanProfileId");
            }
            if (mode != Mode.HUMAN_HOLDING && humanProfileId != null) {
                throw new IllegalArgumentException("humanProfileId only valid for HUMAN_HOLDING");
            }
        }
    }

    private static final ConcurrentMap<String, State> BY_PAIR = new ConcurrentHashMap<>();

    private SharedLoginPresence() {
    }

    /** Test-only reset. */
    public static void clear() {
        BY_PAIR.clear();
    }

    public static State state(SharedLoginPair pair) {
        if (pair == null) {
            return dualState();
        }
        return BY_PAIR.getOrDefault(pair.sessionKey(), dualState());
    }

    public static Mode mode(SharedLoginPair pair) {
        return state(pair).mode();
    }

    public static void setDual(SharedLoginPair pair) {
        if (pair != null) {
            BY_PAIR.put(pair.sessionKey(), dualState());
        }
    }

    public static void setSoloOffline(SharedLoginPair pair) {
        if (pair != null) {
            BY_PAIR.put(pair.sessionKey(), new State(Mode.SOLO_OFFLINE, null, Instant.now()));
        }
    }

    public static void setHumanHolding(SharedLoginPair pair, long humanProfileId) {
        Objects.requireNonNull(pair, "pair");
        if (!pair.contains(humanProfileId)) {
            throw new IllegalArgumentException("humanProfileId is not in pair");
        }
        BY_PAIR.put(pair.sessionKey(), new State(Mode.HUMAN_HOLDING, humanProfileId, Instant.now()));
    }

    public static boolean isHumanHeld(SharedLoginPair pair, long profileId) {
        State state = state(pair);
        return state.mode() == Mode.HUMAN_HOLDING
                && Objects.equals(state.humanProfileId(), profileId);
    }

    /** Bot side under HUMAN_HOLDING, or either side under SOLO_OFFLINE / DUAL. */
    public static boolean isAutomationCandidate(SharedLoginPair pair, long profileId) {
        State state = state(pair);
        if (state.mode() == Mode.HUMAN_HOLDING) {
            return !Objects.equals(state.humanProfileId(), profileId);
        }
        return true;
    }

    public static Optional<AccountDescriptor> humanProfile(SharedLoginPair pair) {
        State state = state(pair);
        if (state.mode() != Mode.HUMAN_HOLDING || state.humanProfileId() == null) {
            return Optional.empty();
        }
        return Optional.of(pair.self(state.humanProfileId()));
    }

    public static Optional<AccountDescriptor> botProfile(SharedLoginPair pair) {
        State state = state(pair);
        if (state.mode() != Mode.HUMAN_HOLDING || state.humanProfileId() == null) {
            return Optional.empty();
        }
        return Optional.of(pair.peerOf(state.humanProfileId()));
    }

    private static State dualState() {
        return new State(Mode.DUAL, null, Instant.EPOCH);
    }
}
