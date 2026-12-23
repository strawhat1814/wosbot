package dev.frostguard.api.configs;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Optional;

/**
 * One UTC game day on which Polar Terror hunts Unlimited, then returns to the
 * stored Operation Mode after the next daily reset.
 */
public final class PolarTerrorUnlimitedHuntDate {

    public static final DateTimeFormatter PERSISTED_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE;

    private PolarTerrorUnlimitedHuntDate() {
    }

    public static Optional<LocalDate> parse(String stored) {
        if (stored == null || stored.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(stored.trim(), PERSISTED_FORMAT));
        } catch (DateTimeParseException ignored) {
            return Optional.empty();
        }
    }

    public static String format(LocalDate date) {
        return date == null ? "" : date.format(PERSISTED_FORMAT);
    }

    public static boolean isActive(String stored, LocalDate utcDate) {
        if (utcDate == null) {
            return false;
        }
        return parse(stored).filter(utcDate::equals).isPresent();
    }

    public static PolarTerrorMode resolveEffectiveMode(String storedMode, String storedDate, LocalDate utcDate) {
        if (isActive(storedDate, utcDate)) {
            return PolarTerrorMode.UNLIMITED;
        }
        return PolarTerrorMode.fromStoredValue(storedMode);
    }
}
