package dev.frostguard.tasks.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import dev.frostguard.api.domain.ImageSearchResultData;

/**
 * Alliance join order stays top-first among green {@code +} rows, except a
 * top rally without room for the 120,000-troop join is skipped when a lower
 * green {@code +} is visible. When no visible rally has room, the caller
 * scrolls once and then refreshes the list.
 */
final class BearJoinCandidateSelector {

    private BearJoinCandidateSelector() {
    }

    record Candidate(ImageSearchResultData plus, Optional<BearRallyTroopFill.Fill> fill) {
        boolean lacksRoom() {
            return fill.isPresent() && !fill.get().hasRoomForJoin();
        }
    }

    /**
     * @param plus chosen target, or null when this frame offers none
     * @param skipped first rally passed over for lack of room, or null
     * @param allTight true when green rallies exist but none has room
     */
    record Selection(ImageSearchResultData plus, Candidate skipped, boolean allTight) {
    }

    static Selection select(
            List<ImageSearchResultData> greens,
            boolean scrolled,
            Function<ImageSearchResultData, Optional<BearRallyTroopFill.Fill>> fillReader) {
        List<ImageSearchResultData> topFirst = new ArrayList<>(greens.stream()
                .filter(plus -> plus != null && plus.isFound())
                .toList());
        topFirst.sort(Comparator.comparingInt(plus -> plus.getPoint().row()));
        if (topFirst.isEmpty()) {
            return new Selection(null, null, false);
        }
        // A lone + at the top of the list is joined at once. After a scroll the
        // lone + may be a tight rally that was just passed over, so read it.
        if (topFirst.size() == 1 && !scrolled) {
            return new Selection(topFirst.get(0), null, false);
        }
        Candidate skipped = null;
        for (ImageSearchResultData plus : topFirst) {
            Candidate candidate = new Candidate(plus, fillReader.apply(plus));
            if (!candidate.lacksRoom()) {
                return new Selection(plus, skipped, false);
            }
            if (skipped == null) {
                skipped = candidate;
            }
        }
        return new Selection(null, skipped, true);
    }

    /** One short scroll per refreshed list; a second miss goes back to Solo→Rally. */
    static boolean shouldScroll(Selection selection, boolean scrolled) {
        return selection.plus() == null && !scrolled;
    }
}
