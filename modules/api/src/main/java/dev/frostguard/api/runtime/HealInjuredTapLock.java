package dev.frostguard.api.runtime;

import java.util.concurrent.ConcurrentHashMap;

import dev.frostguard.api.domain.PointData;

/**
 * Remembers the Heal/Help tap for each heal-only profile.
 * The same point is reused until the dialog closes, the bot stops,
 * or a cancel interrupts the heal.
 */
public final class HealInjuredTapLock {

    private static final ConcurrentHashMap<Long, PointData> LOCKS = new ConcurrentHashMap<>();

    private HealInjuredTapLock() {
    }

    public static PointData current(Long profileId) {
        if (profileId == null) {
            return null;
        }
        PointData locked = LOCKS.get(profileId);
        return locked == null ? null : new PointData(locked);
    }

    public static void remember(Long profileId, PointData point) {
        if (profileId == null || point == null) {
            return;
        }
        LOCKS.put(profileId, new PointData(point));
    }

    public static void clear(Long profileId) {
        if (profileId != null) {
            LOCKS.remove(profileId);
        }
    }

    public static void clearAll() {
        LOCKS.clear();
    }
}
