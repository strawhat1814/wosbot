package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    void joinsTheTopRallyWhenEveryVisibleGreenPlusLacksJoinRoom() {
        ImageSearchResultData top = ImageSearchResultData.hit(640, 390, 99);
        ImageSearchResultData lower = ImageSearchResultData.hit(640, 590, 99);
        ImageSearchResultData chosen = BearJoinCandidateSelector.choose(List.of(
                candidate(top, 1_936_446, 1_964_856),
                candidate(lower, 1_900_000, 1_980_000)));
        assertEquals(top, chosen);
    }

    @Test
    void skipsTroopOcrWhenOnlyOneGreenPlusIsVisible() {
        assertFalse(BearJoinCandidateSelector.shouldReadTroopFills(1));
        assertTrue(BearJoinCandidateSelector.shouldReadTroopFills(2));
    }

    @Test
    void readsLowerFillsOnlyWhenTheTopRallyCannotHoldTheJoinMarch() {
        BearJoinCandidateSelector.Candidate roomyTop = candidate(
                ImageSearchResultData.hit(640, 390, 99), 200_000, 1_000_000);
        BearJoinCandidateSelector.Candidate tightTop = candidate(
                ImageSearchResultData.hit(640, 390, 99), 1_936_446, 1_964_856);
        assertFalse(BearJoinCandidateSelector.shouldReadLowerFills(roomyTop, 2));
        assertTrue(BearJoinCandidateSelector.shouldReadLowerFills(tightTop, 2));
        assertFalse(BearJoinCandidateSelector.shouldReadLowerFills(tightTop, 1));
        assertFalse(BearJoinCandidateSelector.shouldReadLowerFills(
                new BearJoinCandidateSelector.Candidate(
                        ImageSearchResultData.hit(640, 390, 99), Optional.empty()),
                2));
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
