package dev.frostguard.engine.sharedlogin;

import java.util.Objects;
import java.util.function.LongPredicate;

import dev.frostguard.api.domain.AccountDescriptor;

/**
 * Detects whether the shared-login peer has a live Frostguard task queue.
 */
public final class SharedLoginPeerQueues {

    private SharedLoginPeerQueues() {
    }

    public static boolean isPeerQueueActive(SharedLoginPair pair, long selfProfileId,
            LongPredicate queuePresent) {
        Objects.requireNonNull(pair, "pair");
        Objects.requireNonNull(queuePresent, "queuePresent");
        AccountDescriptor peer = pair.peerOf(selfProfileId);
        Long peerId = peer.getId();
        return peerId != null && queuePresent.test(peerId);
    }
}
