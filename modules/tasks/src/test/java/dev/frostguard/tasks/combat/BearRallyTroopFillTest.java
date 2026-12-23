package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BearRallyTroopFillTest {

    @Test
    void parsesCommaGroupedTroopFraction() {
        var fill = BearRallyTroopFill.parse("181,190/1,348,790").orElseThrow();
        assertEquals(181190, fill.current());
        assertEquals(1348790, fill.max());
        assertTrue(fill.hasRoomForJoin());
    }

    @Test
    void keepsAHighFillRallyWhenOneHundredTwentyThousandStillFits() {
        var fill = BearRallyTroopFill.parse("1,659,761/1,842,260").orElseThrow();
        assertEquals(182499, fill.remaining());
        assertTrue(fill.hasRoomForJoin());
    }

    @Test
    void joinsWhenRemainingRoomEqualsTheJoinMarch() {
        var fill = new BearRallyTroopFill.Fill(880_000, 1_000_000);
        assertEquals(120_000, fill.remaining());
        assertTrue(fill.hasRoomForJoin());
    }

    @Test
    void rejectsARallyWhoseRemainingRoomIsBelowTheJoinMarch() {
        var fill = BearRallyTroopFill.parse("1,936,446/1,964,856").orElseThrow();
        assertEquals(28410, fill.remaining());
        assertFalse(fill.hasRoomForJoin());
    }

    @Test
    void rejectsARallyOneTroopShortOfTheJoinMarch() {
        var fill = new BearRallyTroopFill.Fill(880_001, 1_000_000);
        assertEquals(119_999, fill.remaining());
        assertFalse(fill.hasRoomForJoin());
    }

    @Test
    void rejectsUnreadableTroopText() {
        assertTrue(BearRallyTroopFill.parse("Rallying").isEmpty());
        assertTrue(BearRallyTroopFill.parse("12/15").isEmpty());
    }

    @Test
    void rejectsAnImpossibleBearRallyCapacity() {
        assertTrue(BearRallyTroopFill.parse("200/740").isEmpty());
        assertTrue(BearRallyTroopFill.parse("200/119,999").isEmpty());
        assertTrue(BearRallyTroopFill.parse("0/120,000").isPresent());
    }
}
