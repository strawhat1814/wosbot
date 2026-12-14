package dev.frostguard.engine.sharedlogin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AccountDescriptor;

class SharedLoginPresenceTest {

    @AfterEach
    void clear() {
        SharedLoginPresence.clear();
        SharedLoginPairGate.clear();
    }

    @Test
    void humanHeldProfileIsBlockedEvenWhenGateReady() {
        AccountDescriptor a = profile(1L, "A", "1", "CharOne", 2L);
        AccountDescriptor b = profile(2L, "B", "2", "CharTwo", 1L);
        Map<Long, AccountDescriptor> byId = Map.of(1L, a, 2L, b);
        SharedLoginPair pair = SharedLoginPair.resolve(a, byId::get).orElseThrow();

        SharedLoginPresence.setHumanHolding(pair, 1L);
        SharedLoginPairGate.markReady(pair);

        assertFalse(SharedLoginPairGate.allowsAutomation(a, byId::get));
        assertTrue(SharedLoginPairGate.allowsAutomation(b, byId::get));
        assertEquals(SharedLoginPresence.Mode.HUMAN_HOLDING, SharedLoginPresence.mode(pair));
        assertTrue(SharedLoginPresence.botProfile(pair).isPresent());
        assertEquals(2L, SharedLoginPresence.botProfile(pair).orElseThrow().getId());
    }

    @Test
    void dualClearsHumanHold() {
        AccountDescriptor a = profile(1L, "A", "1", "CharOne", 2L);
        AccountDescriptor b = profile(2L, "B", "2", "CharTwo", 1L);
        SharedLoginPair pair = SharedLoginPair.resolve(a, Map.of(1L, a, 2L, b)::get).orElseThrow();
        SharedLoginPresence.setHumanHolding(pair, 2L);
        SharedLoginPresence.setDual(pair);
        assertEquals(SharedLoginPresence.Mode.DUAL, SharedLoginPresence.mode(pair));
        assertFalse(SharedLoginPresence.isHumanHeld(pair, 2L));
    }

    private static AccountDescriptor profile(
            long id, String name, String emu, String characterName, Long peerId) {
        return new AccountDescriptor(
                id, name, emu, true, 50L, 0L, null, characterName, null, null, peerId);
    }
}
