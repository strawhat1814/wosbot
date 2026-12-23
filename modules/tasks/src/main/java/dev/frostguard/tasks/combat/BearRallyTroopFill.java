package dev.frostguard.tasks.combat;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.engine.nav.CommonGameAreas;

/**
 * Troop used/max on a War rally card. A green {@code +} is still worth joining
 * when the remaining capacity can hold the 120,000-troop join march. A listed
 * max below that march size is treated as unreadable OCR, not a real fill.
 */
final class BearRallyTroopFill {

    static final int JOIN_MARCH_TROOPS = 120_000;

    private static final Pattern FILL = Pattern.compile(".*?(\\d[\\d,]*)\\s*/\\s*(\\d[\\d,]*).*");

    private BearRallyTroopFill() {
    }

    record Fill(int current, int max) {
        int remaining() {
            return Math.max(0, max - current);
        }

        boolean hasRoomForJoin() {
            return max > 0 && remaining() >= JOIN_MARCH_TROOPS;
        }
    }

    static AreaData troopsArea(ImageSearchResultData plus) {
        int centreY = plus.getPoint().row();
        int top = Math.max(0, centreY - CommonGameAreas.ALLIANCE_WAR_RALLY_TROOPS_ABOVE_PLUS);
        int bottom = Math.max(top + 1, centreY - CommonGameAreas.ALLIANCE_WAR_RALLY_TROOPS_ABOVE_PLUS
                + CommonGameAreas.ALLIANCE_WAR_RALLY_TROOPS_BELOW_TOP);
        return AreaData.of(
                CommonGameAreas.ALLIANCE_WAR_RALLY_TROOPS_LEFT,
                top,
                CommonGameAreas.ALLIANCE_WAR_RALLY_TROOPS_RIGHT,
                bottom);
    }

    static boolean looksLikeFill(String text) {
        return parse(text).isPresent();
    }

    static Optional<Fill> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        Matcher matcher = FILL.matcher(text.trim());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        Integer current = parseGrouped(matcher.group(1));
        Integer max = parseGrouped(matcher.group(2));
        if (current == null || max == null || current < 0 || current > max
                || max < JOIN_MARCH_TROOPS) {
            return Optional.empty();
        }
        return Optional.of(new Fill(current, max));
    }

    private static Integer parseGrouped(String raw) {
        try {
            return Integer.parseInt(raw.replace(",", ""));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
