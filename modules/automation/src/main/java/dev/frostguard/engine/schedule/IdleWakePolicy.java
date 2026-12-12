package dev.frostguard.engine.schedule;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.engine.service.ConfigService;

/**
 * Decides when an idle profile should log back in.
 *
 * <p>Soft tasks may ride along with a hard wake, but alone they may hold
 * login for at most the configured soft-hold window (default 3 hours after
 * the soft task becomes due). Hard tasks always wake on schedule.</p>
 *
 * <p>While the profile is still in an active session, callers should keep
 * selecting soft work normally; this policy only reshapes the idle wake
 * target used after logout / emulator close.</p>
 */
public final class IdleWakePolicy {

    public static final int DEFAULT_SOFT_HOLD_HOURS = 3;
    public static final int MIN_SOFT_HOLD_HOURS = 0;
    public static final int MAX_SOFT_HOLD_HOURS = 12;

    /**
     * Tasks that may wait for a hard wake, up to the soft-hold cap.
     * Everything else is hard (including lifecycle / unclassified work).
     */
    private static final Set<TpDailyTaskEnum> SOFT_WAKE_TASKS = EnumSet.of(
            TpDailyTaskEnum.ALLIANCE_CHAMPIONSHIP,
            TpDailyTaskEnum.ALLIANCE_MOBILIZATION,
            TpDailyTaskEnum.ALLIANCE_PET_TREASURE,
            TpDailyTaskEnum.ALLIANCE_TRIUMPH,
            TpDailyTaskEnum.ALLIANCE_SHOP,
            TpDailyTaskEnum.ALLIANCE_CHESTS,
            TpDailyTaskEnum.CHIEF_ORDER_URGENT_MOBILIZATION,
            TpDailyTaskEnum.CHIEF_ORDER_RUSH_JOB,
            TpDailyTaskEnum.CHIEF_ORDER_PRODUCTIVITY_DAY,
            TpDailyTaskEnum.CHIEF_ORDER_FESTIVITIES,
            TpDailyTaskEnum.FC_CHIEF_ORDER_CRUNCH_TIME,
            TpDailyTaskEnum.FC_CHIEF_ORDER_RUSH_JOB,
            TpDailyTaskEnum.FC_CHIEF_ORDER_DAWN_ALLIANCE_COMMENDATION,
            TpDailyTaskEnum.LABYRINTH,
            TpDailyTaskEnum.HERO_RECRUITMENT,
            TpDailyTaskEnum.WAR_ACADEMY,
            TpDailyTaskEnum.CRYSTAL_LABORATORY,
            TpDailyTaskEnum.DO_EXPLORATION,
            TpDailyTaskEnum.EXPLORATION_CHEST,
            TpDailyTaskEnum.LIFE_ESSENCE,
            TpDailyTaskEnum.LIFE_ESSENCE_CARING,
            TpDailyTaskEnum.NOMADIC_MERCHANT,
            TpDailyTaskEnum.SHOP_MYSTERY,
            TpDailyTaskEnum.MERCENARY_EVENT,
            TpDailyTaskEnum.FISHING_MINIGAME,
            TpDailyTaskEnum.EVENT_TUNDRA_TRUCK,
            TpDailyTaskEnum.EVENT_JOURNEY_OF_LIGHT,
            TpDailyTaskEnum.EVENT_MYRIAD_BAZAAR,
            TpDailyTaskEnum.EVENT_HERO_MISSION,
            TpDailyTaskEnum.VIP_POINTS,
            TpDailyTaskEnum.BEAST_HUNTING,
            TpDailyTaskEnum.EVENT_POLAR_TERROR,
            TpDailyTaskEnum.GATHER_RESOURCES,
            TpDailyTaskEnum.GATHER_BOOST,
            TpDailyTaskEnum.MAIL_REWARDS,
            TpDailyTaskEnum.CITY_SURVIVORS,
            TpDailyTaskEnum.DAILY_MISSIONS,
            TpDailyTaskEnum.TREK_AUTOMATION,
            TpDailyTaskEnum.TREK_SUPPLIES);

    private IdleWakePolicy() {
    }

    public static boolean isSoft(TpDailyTaskEnum task) {
        return task != null && SOFT_WAKE_TASKS.contains(task);
    }

    public static boolean isHard(TpDailyTaskEnum task) {
        return task != null && task != TpDailyTaskEnum.INITIALIZE && !isSoft(task);
    }

    public static boolean isEnabled() {
        Map<String, String> cfg = ConfigService.obtain().loadGlobalSettings();
        String raw = cfg == null
                ? null
                : cfg.get(ConfigurationKeyEnum.IDLE_SOFT_WAKE_BATCH_BOOL.name());
        if (raw == null || raw.isBlank()) {
            return Boolean.parseBoolean(
                    ConfigurationKeyEnum.IDLE_SOFT_WAKE_BATCH_BOOL.getDefaultValue());
        }
        return Boolean.parseBoolean(raw);
    }

    public static Duration softHoldDuration() {
        return Duration.ofHours(softHoldHours());
    }

    public static int softHoldHours() {
        Map<String, String> cfg = ConfigService.obtain().loadGlobalSettings();
        String raw = cfg == null
                ? null
                : cfg.get(ConfigurationKeyEnum.IDLE_SOFT_WAKE_HOLD_HOURS_INT.name());
        int parsed;
        try {
            parsed = raw == null || raw.isBlank()
                    ? DEFAULT_SOFT_HOLD_HOURS
                    : Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            parsed = DEFAULT_SOFT_HOLD_HOURS;
        }
        if (parsed < MIN_SOFT_HOLD_HOURS) {
            return MIN_SOFT_HOLD_HOURS;
        }
        if (parsed > MAX_SOFT_HOLD_HOURS) {
            return MAX_SOFT_HOLD_HOURS;
        }
        return parsed;
    }

    /**
     * Earliest login time that respects hard wakes and the soft-hold cap.
     *
     * @param tasks scheduled work (Initialize entries are ignored)
     * @param now   decision clock
     * @param softHold max delay after a soft task becomes due
     * @return wake time, or empty when there is no non-Initialize work
     */
    public static Optional<LocalDateTime> resolveWakeAt(
            Collection<? extends ScheduledWake> tasks,
            LocalDateTime now,
            Duration softHold) {
        Objects.requireNonNull(now, "now");
        Duration hold = softHold == null ? Duration.ofHours(DEFAULT_SOFT_HOLD_HOURS) : softHold;
        if (hold.isNegative()) {
            hold = Duration.ZERO;
        }

        LocalDateTime hardWake = null;
        LocalDateTime softDue = null;
        if (tasks != null) {
            for (ScheduledWake entry : tasks) {
                if (entry == null || entry.task() == null || entry.scheduledAt() == null) {
                    continue;
                }
                if (entry.task() == TpDailyTaskEnum.INITIALIZE) {
                    continue;
                }
                if (isSoft(entry.task())) {
                    softDue = earlier(softDue, entry.scheduledAt());
                } else {
                    hardWake = earlier(hardWake, entry.scheduledAt());
                }
            }
        }

        if (hardWake == null && softDue == null) {
            return Optional.empty();
        }
        if (softDue == null) {
            return Optional.of(hardWake);
        }
        LocalDateTime softDeadline = softDue.plus(hold);
        if (hardWake == null) {
            return Optional.of(softDeadline);
        }
        return Optional.of(hardWake.isBefore(softDeadline) ? hardWake : softDeadline);
    }

    public static Optional<LocalDateTime> resolveWakeAt(
            Collection<? extends ScheduledWake> tasks,
            LocalDateTime now) {
        return resolveWakeAt(tasks, now, softHoldDuration());
    }

    /**
     * True when {@code candidate} is soft and the idle wake target is still
     * later than {@code now} (soft work should stay parked until that wake).
     */
    public static boolean shouldDeferSoftUntilWake(
            TpDailyTaskEnum candidate,
            LocalDateTime wakeAt,
            LocalDateTime now) {
        if (!isSoft(candidate) || wakeAt == null || now == null) {
            return false;
        }
        return now.isBefore(wakeAt);
    }

    private static LocalDateTime earlier(LocalDateTime current, LocalDateTime next) {
        if (current == null) {
            return next;
        }
        if (next == null) {
            return current;
        }
        return next.isBefore(current) ? next : current;
    }

    /** Minimal schedule projection used by the idle-wake calculator. */
    public record ScheduledWake(TpDailyTaskEnum task, LocalDateTime scheduledAt) {
        public static ScheduledWake of(DelayedTask delayed) {
            if (delayed == null) {
                return null;
            }
            return new ScheduledWake(delayed.getTpTask(), delayed.getScheduled());
        }
    }
}
