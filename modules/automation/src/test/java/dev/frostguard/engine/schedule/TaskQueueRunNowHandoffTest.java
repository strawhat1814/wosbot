package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.api.runtime.WorkspaceSession;
import dev.frostguard.engine.service.ProfileService;

class TaskQueueRunNowHandoffTest {

    @BeforeAll
    static void initializeTestWorkspace() {
        WorkspaceSession.initializeLayout(WorkspacePaths.current());
        DelayedTaskRegistry.registerFactory(StubAllianceTask::maybeCreate);
    }

    @Test
    void runNowFromWorkerDoesNotPreemptEqualPriorityCurrentTask() {
        AccountDescriptor profile = persistedProfile("HandoffWorker");
        TaskQueue queue = new TaskQueue(profile);
        DelayedTask runningTech = DelayedTaskRegistry.create(TpDailyTaskEnum.ALLIANCE_TECH, profile);
        queue.bindRunningTaskForTest(runningTech);

        LocalDateTime offsetWake = LocalDateTime.now().plusMinutes(200);
        runningTech.rescheduleExact(offsetWake);

        AtomicBoolean shopQueued = new AtomicBoolean();
        queue.runOnWorkerThreadForTest(() -> {
            queue.runNow(TpDailyTaskEnum.ALLIANCE_SHOP, true);
            shopQueued.set(true);
        });

        assertTrue(shopQueued.get());
        assertFalse(runningTech.isPreemptionTriggeredForTest(),
                "in-task Alliance Shop handoff must not ForceRun-preempt Alliance Tech");
        assertEquals(offsetWake, runningTech.getScheduled(),
                "Tech offset wake must survive the Shop handoff enqueue");
        assertEquals(TpDailyTaskEnum.ALLIANCE_SHOP, queue.getNextQueuedTaskTypes(1).getFirst(),
                "Shop must still be queued for immediate execution after Tech yields");
    }

    @Test
    void runNowFromExternalThreadStillPreemptsEqualPriorityCurrentTask() {
        AccountDescriptor profile = persistedProfile("HandoffExternal");
        TaskQueue queue = new TaskQueue(profile);
        DelayedTask runningTech = DelayedTaskRegistry.create(TpDailyTaskEnum.ALLIANCE_TECH, profile);
        queue.bindRunningTaskForTest(runningTech);

        queue.runNow(TpDailyTaskEnum.ALLIANCE_SHOP, true);

        assertTrue(runningTech.isPreemptionTriggeredForTest(),
                "UI/Telegram force-run must still preempt equal-priority Tech");
        assertEquals(TpDailyTaskEnum.ALLIANCE_SHOP, queue.getNextQueuedTaskTypes(1).getFirst());
    }

    private static AccountDescriptor persistedProfile(String name) {
        AccountDescriptor profile = new AccountDescriptor(
                null, name + "-" + UUID.randomUUID(), "9", true, 50L, 30L);
        assertTrue(ProfileService.obtain().createAccount(profile));
        return profile;
    }

    private static final class StubAllianceTask extends DelayedTask {
        private StubAllianceTask(AccountDescriptor profile, TpDailyTaskEnum kind) {
            super(profile, kind);
        }

        static DelayedTask maybeCreate(TpDailyTaskEnum kind, AccountDescriptor profile) {
            if (kind == TpDailyTaskEnum.ALLIANCE_TECH || kind == TpDailyTaskEnum.ALLIANCE_SHOP) {
                return new StubAllianceTask(profile, kind);
            }
            return null;
        }

        @Override
        protected void execute() {
            // no-op stub for registry-backed enqueue in unit tests
        }
    }
}
