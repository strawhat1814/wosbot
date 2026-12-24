package dev.frostguard.tasks.combat;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import dev.frostguard.api.domain.ImageSearchResultData;

/**
 * Alliance join order stays top-first among green {@code +} rows, except a
 * top rally without room for the 120,000-troop join is skipped when a lower
 * green {@code +} is visible. After that lower join, the next pass looks back
 * at the skipped row.
 */
final class BearJoinCandidateSelector {

    private BearJoinCandidateSelector() {
    }

    record Candidate(ImageSearchResultData plus, Optional<BearRallyTroopFill.Fill> fill) {
    }

    static ImageSearchResultData choose(List<Candidate> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        List<Candidate> topFirst = candidates.stream()
                .filter(candidate -> candidate.plus() != null && candidate.plus().isFound())
                .sorted(Comparator.comparingInt(candidate -> candidate.plus().getPoint().row()))
                .toList();
        if (topFirst.isEmpty()) {
            return null;
        }
        if (topFirst.size() == 1) {
            return topFirst.get(0).plus();
        }
        for (Candidate candidate : topFirst) {
            if (candidate.fill().isEmpty() || candidate.fill().get().hasRoomForJoin()) {
                return candidate.plus();
            }
        }
        return topFirst.get(0).plus();
    }

    /** A lone green {@code +} is joined without a troop read. */
    static boolean shouldReadTroopFills(int greenCount) {
        return greenCount > 1;
    }

    /**
     * Lower rows need a troop read only when the top green rally is readable
     * and cannot hold the join march. Unreadable top OCR stays top-first.
     */
    static boolean shouldReadLowerFills(Candidate top, int greenCount) {
        return greenCount > 1
                && top != null
                && top.fill().isPresent()
                && !top.fill().get().hasRoomForJoin();
    }
}
