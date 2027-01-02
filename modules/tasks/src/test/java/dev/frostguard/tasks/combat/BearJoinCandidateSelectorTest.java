package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.ImageSearchResultData;

class BearJoinCandidateSelectorTest {

    private static final ImageSearchResultData TOP = ImageSearchResultData.hit(640, 390, 99);
    private static final ImageSearchResultData LOWER = ImageSearchResultData.hit(640, 800, 99);
    private static final Optional<BearRallyTroopFill.Fill> ROOMY = fill(200_000, 1_000_000);
    private static final Optional<BearRallyTroopFill.Fill> TIGHT = fill(1_936_446, 1_964_856);

    @Test
    void keepsTopFirstAndSkipsLowerOcrWhenTheTopRallyHasRoom() {
        List<ImageSearchResultData> reads = new ArrayList<>();
        BearJoinCandidateSelector.Selection selection = BearJoinCandidateSelector.select(
                List.of(LOWER, TOP), false, plus -> {
                    reads.add(plus);
                    return ROOMY;
                });
        assertSame(TOP, selection.plus());
        assertNull(selection.skipped());
        assertEquals(List.of(TOP), reads);
        assertFalse(BearJoinCandidateSelector.shouldScroll(selection, false));
    }

    @Test
    void keepsANinetyPercentTopRallyWhenOneHundredTwentyThousandStillFits() {
        assertSame(TOP, select(false, fill(1_659_761, 1_842_260), ROOMY).plus());
    }

    @Test
    void skipsTopRallyWithoutRoomWhenALowerGreenPlusIsVisible() {
        BearJoinCandidateSelector.Selection selection = select(false, TIGHT, ROOMY);
        assertSame(LOWER, selection.plus());
        assertSame(TOP, selection.skipped().plus());
        assertFalse(BearJoinCandidateSelector.shouldScroll(selection, false));
    }

    @Test
    void joinsALoneTopOfListRallyWithoutTroopOcr() {
        BearJoinCandidateSelector.Selection selection = BearJoinCandidateSelector.select(
                List.of(TOP), false, plus -> fail("lone + must not wait for OCR"));
        assertSame(TOP, selection.plus());
    }

    @Test
    void scrollsOnceWhenEveryVisibleGreenPlusLacksJoinRoom() {
        BearJoinCandidateSelector.Selection selection = select(false, TIGHT, TIGHT);
        assertNull(selection.plus());
        assertTrue(selection.allTight());
        assertSame(TOP, selection.skipped().plus());
        assertTrue(BearJoinCandidateSelector.shouldScroll(selection, false));
        assertFalse(BearJoinCandidateSelector.shouldScroll(selection, true));
    }

    @Test
    void scrollsOnlyOnceWhenNoGreenPlusIsVisible() {
        BearJoinCandidateSelector.Selection selection = BearJoinCandidateSelector.select(
                List.of(), false, plus -> fail("nothing to read"));
        assertNull(selection.plus());
        assertFalse(selection.allTight());
        assertTrue(BearJoinCandidateSelector.shouldScroll(selection, false));
        assertFalse(BearJoinCandidateSelector.shouldScroll(selection, true));
    }

    @Test
    void rejectsALoneTightRallyLeftVisibleAfterScrolling() {
        BearJoinCandidateSelector.Selection selection = BearJoinCandidateSelector.select(
                List.of(TOP), true, plus -> TIGHT);
        assertNull(selection.plus());
        assertTrue(selection.allTight());
    }

    @Test
    void joinsTheRoomyRallyRevealedByScrolling() {
        assertSame(LOWER, select(true, TIGHT, ROOMY).plus());
    }

    @Test
    void keepsTopFirstWhenTroopFillCannotBeRead() {
        assertSame(TOP, select(false, Optional.empty(), ROOMY).plus());
    }

    @Test
    void keepsTopFirstWhenTroopOcrReadsAnImpossibleCapacity() {
        assertSame(TOP, select(false, BearRallyTroopFill.parse("200/740"), ROOMY).plus());
    }

    private static BearJoinCandidateSelector.Selection select(
            boolean scrolled,
            Optional<BearRallyTroopFill.Fill> top,
            Optional<BearRallyTroopFill.Fill> lower) {
        Map<Integer, Optional<BearRallyTroopFill.Fill>> fills = Map.of(390, top, 800, lower);
        return BearJoinCandidateSelector.select(
                List.of(LOWER, TOP), scrolled, plus -> fills.get(plus.getPoint().row()));
    }

    private static Optional<BearRallyTroopFill.Fill> fill(int current, int max) {
        return Optional.of(new BearRallyTroopFill.Fill(current, max));
    }
}
