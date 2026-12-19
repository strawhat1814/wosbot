package dev.frostguard.api.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;

class HealInjuredTapLockTest {

    @AfterEach
    void clearLocks() {
        HealInjuredTapLock.clearAll();
    }

    @Test
    void keepsTheSameTapUntilTheLockIsCleared() {
        PointData first = new PointData(610, 844);
        HealInjuredTapLock.remember(2L, first);
        assertEquals(first, HealInjuredTapLock.current(2L));
        assertEquals(first, HealInjuredTapLock.current(2L));
        HealInjuredTapLock.clear(2L);
        assertNull(HealInjuredTapLock.current(2L));
    }

    @Test
    void botStopClearsEveryProfileLock() {
        HealInjuredTapLock.remember(2L, new PointData(610, 844));
        HealInjuredTapLock.remember(3L, new PointData(588, 851));
        HealInjuredTapLock.clearAll();
        assertNull(HealInjuredTapLock.current(2L));
        assertNull(HealInjuredTapLock.current(3L));
    }
}
