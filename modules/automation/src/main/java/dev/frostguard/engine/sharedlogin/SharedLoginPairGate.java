package dev.frostguard.engine.sharedlogin;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;

import dev.frostguard.api.domain.AccountDescriptor;

/**
 * Blocks automation for a shared-login pair until a successful handshake (dual,
 * solo-offline, or human-assisted) has opened the gate. Human-held profiles stay
 * blocked even when the pair gate is ready so only the bot side farms.
 */
public final class SharedLoginPairGate {

    private static final ConcurrentMap<String, Boolean> READY_BY_PAIR = new ConcurrentHashMap<>();

    private SharedLoginPairGate() {
    }

    /** Test-only reset. */
    public static void clear() {
        READY_BY_PAIR.clear();
    }

    public static void markPending(SharedLoginPair pair) {
        if (pair != null) {
            READY_BY_PAIR.put(pair.sessionKey(), Boolean.FALSE);
        }
    }

    public static void markReady(SharedLoginPair pair) {
        if (pair != null) {
            READY_BY_PAIR.put(pair.sessionKey(), Boolean.TRUE);
        }
    }

    public static boolean isReady(SharedLoginPair pair) {
        if (pair == null) {
            return true;
        }
        return Boolean.TRUE.equals(READY_BY_PAIR.get(pair.sessionKey()));
    }

    /**
     * Unpaired profiles may automate. Paired profiles may automate only after a
     * successful shared-login handshake for that pair, and never while marked
     * human-held.
     */
    public static boolean allowsAutomation(AccountDescriptor profile) {
        Optional<SharedLoginPair> pair = SharedLoginRecovery.resolvePair(profile);
        if (pair.isEmpty()) {
            return true;
        }
        return allowsAutomation(profile, pair.get());
    }

    public static boolean allowsAutomation(
            AccountDescriptor profile,
            Function<Long, AccountDescriptor> lookup) {
        return SharedLoginPair.resolve(profile, lookup)
                .map(pair -> allowsAutomation(profile, pair))
                .orElse(true);
    }

    private static boolean allowsAutomation(AccountDescriptor profile, SharedLoginPair pair) {
        if (profile.getId() != null && SharedLoginPresence.isHumanHeld(pair, profile.getId())) {
            return false;
        }
        return isReady(pair);
    }

    public static Optional<SharedLoginPair> pendingPair(AccountDescriptor profile) {
        Optional<SharedLoginPair> pair = SharedLoginRecovery.resolvePair(profile);
        if (pair.isEmpty()) {
            return Optional.empty();
        }
        if (profile.getId() != null && SharedLoginPresence.isHumanHeld(pair.get(), profile.getId())) {
            // Human-held side is intentionally idle; not a "pending handshake" gate.
            return Optional.empty();
        }
        if (isReady(pair.get())) {
            return Optional.empty();
        }
        return pair;
    }
}
