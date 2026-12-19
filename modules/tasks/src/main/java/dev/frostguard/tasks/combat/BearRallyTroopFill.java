package dev.frostguard.tasks.combat;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.engine.nav.CommonGameAreas;

/**
 * Troop used/max on a War rally card. Nearly full means at least 90% of troop
 * capacity is already filled, even if the {@code +} is still green.
 */
final class BearRallyTroopFill {

    static final int NEARLY_FULL_PERCENT = 90;

    private static final Pattern FILL = Pattern.compile(".*?(\\d[\\d,]*)\\s*/\\s*(\\d[\\d,]*).*");

    private BearRallyTroopFill() {
    }

    record Fill(int current, int max) {
        boolean nearlyFull() {
            return max > 0 && current * 100 >= max * NEARLY_FULL_PERCENT;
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
        if (current == null || max == null || max <= 0 || current < 0 || current > max) {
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
