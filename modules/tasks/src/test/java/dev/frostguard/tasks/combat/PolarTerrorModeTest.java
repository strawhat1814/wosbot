package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.frostguard.api.configs.PolarTerrorMode;
import dev.frostguard.api.configs.PolarTerrorUnlimitedHuntDate;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class PolarTerrorModeTest {

    @Test
    void readsLegacyLimitedModeAsSpecialRewardsMode() {
        assertEquals(PolarTerrorMode.SPECIAL_REWARDS,
                PolarTerrorMode.fromStoredValue("Limited (10)"));
    }

    @Test
    void keepsUnlimitedModeUnlimited() {
        assertEquals(PolarTerrorMode.UNLIMITED,
                PolarTerrorMode.fromStoredValue("Unlimited"));
    }

    @Test
    void keepsUnknownStoredValuesBackwardCompatible() {
        assertEquals(PolarTerrorMode.UNLIMITED,
                PolarTerrorMode.fromStoredValue("unknown"));
    }

    @Test
    void oneDayOverrideDoesNotRewriteTheStoredRewardsMode() {
        String stored = PolarTerrorMode.SPECIAL_REWARDS.getDisplayName();
        LocalDate overrideDay = LocalDate.of(2026, 12, 24);

        assertEquals(PolarTerrorMode.UNLIMITED,
                PolarTerrorUnlimitedHuntDate.resolveEffectiveMode(stored, "2026-12-24", overrideDay));
        assertEquals(PolarTerrorMode.SPECIAL_REWARDS,
                PolarTerrorUnlimitedHuntDate.resolveEffectiveMode(stored, "2026-12-24", overrideDay.plusDays(1)));
        assertEquals(PolarTerrorMode.SPECIAL_REWARDS, PolarTerrorMode.fromStoredValue(stored));
    }
}
