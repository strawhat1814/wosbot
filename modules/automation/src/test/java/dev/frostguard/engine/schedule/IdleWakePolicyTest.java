package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.engine.schedule.IdleWakePolicy.ScheduledWake;

class IdleWakePolicyTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 12, 0);
    private static final Duration HOLD = Duration.ofHours(3);

    @Test
    void classifiesAgreedSoftAndHardTasks() {
        assertTrue(IdleWakePolicy.isSoft(TpDailyTaskEnum.EVENT_POLAR_TERROR));
        assertTrue(IdleWakePolicy.isSoft(TpDailyTaskEnum.GATHER_RESOURCES));
        assertTrue(IdleWakePolicy.isSoft(TpDailyTaskEnum.MAIL_REWARDS));
        assertTrue(IdleWakePolicy.isSoft(TpDailyTaskEnum.ALLIANCE_CHESTS));
        assertTrue(IdleWakePolicy.isSoft(TpDailyTaskEnum.TREK_AUTOMATION));

        assertTrue(IdleWakePolicy.isHard(TpDailyTaskEnum.BEAR_TRAP));
        assertTrue(IdleWakePolicy.isHard(TpDailyTaskEnum.PET_SKILLS));
        assertTrue(IdleWakePolicy.isHard(TpDailyTaskEnum.PET_ADVENTURE));
        assertTrue(IdleWakePolicy.isHard(TpDailyTaskEnum.TRAINING_TROOPS));
        assertTrue(IdleWakePolicy.isHard(TpDailyTaskEnum.INTEL));
        assertTrue(IdleWakePolicy.isHard(TpDailyTaskEnum.RESEARCH));
        assertTrue(IdleWakePolicy.isHard(TpDailyTaskEnum.STOREHOUSE_CHEST));
        assertTrue(IdleWakePolicy.isHard(TpDailyTaskEnum.ALLIANCE_TECH));
        assertTrue(IdleWakePolicy.isHard(TpDailyTaskEnum.ARENA));
        assertTrue(IdleWakePolicy.isHard(TpDailyTaskEnum.BANK));
        assertTrue(IdleWakePolicy.isHard(TpDailyTaskEnum.EVENT_FEAST));
        assertTrue(IdleWakePolicy.isHard(TpDailyTaskEnum.HEAL_INJURED));
        assertTrue(IdleWakePolicy.isHard(TpDailyTaskEnum.ALLIANCE_AUTOJOIN));
        assertFalse(IdleWakePolicy.isHard(TpDailyTaskEnum.INITIALIZE));
    }

    @Test
    void softAloneWakesAtDuePlusHold() {
        LocalDateTime softDue = NOW.plusMinutes(20);
        Optional<LocalDateTime> wake = IdleWakePolicy.resolveWakeAt(
                List.of(new ScheduledWake(TpDailyTaskEnum.EVENT_POLAR_TERROR, softDue)),
                NOW,
                HOLD);

        assertEquals(Optional.of(softDue.plus(HOLD)), wake);
    }

    @Test
    void hardWithinSoftHoldWinsOverSoftDeadline() {
        LocalDateTime softDue = NOW;
        LocalDateTime hardDue = NOW.plusHours(2);
        Optional<LocalDateTime> wake = IdleWakePolicy.resolveWakeAt(
                List.of(
                        new ScheduledWake(TpDailyTaskEnum.MAIL_REWARDS, softDue),
                        new ScheduledWake(TpDailyTaskEnum.INTEL, hardDue)),
                NOW,
                HOLD);

        assertEquals(Optional.of(hardDue), wake);
    }

    @Test
    void softHoldCapsWhenHardIsFar() {
        LocalDateTime softDue = NOW;
        LocalDateTime hardDue = NOW.plusHours(8);
        Optional<LocalDateTime> wake = IdleWakePolicy.resolveWakeAt(
                List.of(
                        new ScheduledWake(TpDailyTaskEnum.GATHER_RESOURCES, softDue),
                        new ScheduledWake(TpDailyTaskEnum.INTEL, hardDue)),
                NOW,
                HOLD);

        assertEquals(Optional.of(softDue.plus(HOLD)), wake);
    }

    @Test
    void hardAloneWakesOnSchedule() {
        LocalDateTime hardDue = NOW.plusMinutes(45);
        Optional<LocalDateTime> wake = IdleWakePolicy.resolveWakeAt(
                List.of(new ScheduledWake(TpDailyTaskEnum.PET_SKILLS, hardDue)),
                NOW,
                HOLD);

        assertEquals(Optional.of(hardDue), wake);
    }

    @Test
    void ignoresInitializeWhenChoosingWake() {
        Optional<LocalDateTime> wake = IdleWakePolicy.resolveWakeAt(
                List.of(
                        new ScheduledWake(TpDailyTaskEnum.INITIALIZE, NOW),
                        new ScheduledWake(TpDailyTaskEnum.EVENT_POLAR_TERROR, NOW.plusHours(1))),
                NOW,
                HOLD);

        assertEquals(Optional.of(NOW.plusHours(1).plus(HOLD)), wake);
    }

    @Test
    void defersSoftOnlyBeforeWake() {
        LocalDateTime wakeAt = NOW.plusHours(2);
        assertTrue(IdleWakePolicy.shouldDeferSoftUntilWake(
                TpDailyTaskEnum.EVENT_POLAR_TERROR, wakeAt, NOW));
        assertFalse(IdleWakePolicy.shouldDeferSoftUntilWake(
                TpDailyTaskEnum.INTEL, wakeAt, NOW));
        assertFalse(IdleWakePolicy.shouldDeferSoftUntilWake(
                TpDailyTaskEnum.EVENT_POLAR_TERROR, wakeAt, wakeAt));
    }
}
