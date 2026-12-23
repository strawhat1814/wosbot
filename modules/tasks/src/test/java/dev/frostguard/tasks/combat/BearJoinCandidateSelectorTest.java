package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.ImageSearchResultData;

class BearJoinCandidateSelectorTest {

    @Test
    void keepsTopFirstWhenTheTopRallyStillHasRoomForTheJoinMarch() {
        ImageSearchResultData top = ImageSearchResultData.hit(640, 390, 99);
        ImageSearchResultData lower = ImageSearchResultData.hit(640, 590, 99);
        ImageSearchResultData chosen = BearJoinCandidateSelector.choose(List.of(
                candidate(lower, 100_000, 1_000_000),
                candidate(top, 200_000, 1_000_000)));
        assertEquals(top, chosen);
    }

    @Test
    void keepsANinetyPercentTopRallyWhenOneHundredTwentyThousandStillFits() {
        ImageSearchResultData top = ImageSearchResultData.hit(640, 390, 99);
        ImageSearchResultData lower = ImageSearchResultData.hit(640, 590, 99);
        ImageSearchResultData chosen = BearJoinCandidateSelector.choose(List.of(
                candidate(top, 1_659_761, 1_842_260),
                candidate(lower, 200_000, 1_000_000)));
        assertEquals(top, chosen);
    }

    @Test
    void skipsTopRallyWithoutRoomWhenALowerGreenPlusIsVisible() {
        ImageSearchResultData top = ImageSearchResultData.hit(640, 390, 99);
        ImageSearchResultData lower = ImageSearchResultData.hit(640, 590, 99);
        ImageSearchResultData chosen = BearJoinCandidateSelector.choose(List.of(
                candidate(top, 1_936_446, 1_964_856),
                candidate(lower, 200_000, 1_000_000)));
        assertEquals(lower, chosen);
    }

    @Test
    void joinsTheTopRallyWithoutRoomWhenItIsTheOnlyGreenPlus() {
        ImageSearchResultData top = ImageSearchResultData.hit(640, 390, 99);
        ImageSearchResultData chosen = BearJoinCandidateSelector.choose(List.of(
                candidate(top, 1_936_446, 1_964_856)));
        assertEquals(top, chosen);
    }

    @Test
    void keepsTopFirstWhenTroopFillCannotBeRead() {
        ImageSearchResultData top = ImageSearchResultData.hit(640, 390, 99);
        ImageSearchResultData lower = ImageSearchResultData.hit(640, 590, 99);
        ImageSearchResultData chosen = BearJoinCandidateSelector.choose(List.of(
                new BearJoinCandidateSelector.Candidate(top, Optional.empty()),
                candidate(lower, 200_000, 1_000_000)));
        assertEquals(top, chosen);
    }

    @Test
    void keepsTopFirstWhenTroopOcrReadsAnImpossibleCapacity() {
        ImageSearchResultData top = ImageSearchResultData.hit(640, 390, 99);
        ImageSearchResultData lower = ImageSearchResultData.hit(640, 590, 99);
        ImageSearchResultData chosen = BearJoinCandidateSelector.choose(List.of(
                new BearJoinCandidateSelector.Candidate(
                        top, BearRallyTroopFill.parse("200/740")),
                candidate(lower, 200_000, 1_000_000)));
        assertEquals(top, chosen);
    }

    @Test
    void returnsNullWhenNoGreenCandidateRemains() {
        assertNull(BearJoinCandidateSelector.choose(List.of()));
    }

    private static BearJoinCandidateSelector.Candidate candidate(
            ImageSearchResultData plus, int current, int max) {
        return new BearJoinCandidateSelector.Candidate(
                plus, Optional.of(new BearRallyTroopFill.Fill(current, max)));
    }
}
