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
        assertFalse(fill.nearlyFull());
    }

    @Test
    void marksNinetyPercentTroopFillAsNearlyFull() {
        var fill = BearRallyTroopFill.parse("1,230,000/1,348,790").orElseThrow();
        assertTrue(fill.nearlyFull());
    }

    @Test
    void rejectsUnreadableTroopText() {
        assertTrue(BearRallyTroopFill.parse("Rallying").isEmpty());
        assertTrue(BearRallyTroopFill.parse("12/15").isPresent());
    }
}
