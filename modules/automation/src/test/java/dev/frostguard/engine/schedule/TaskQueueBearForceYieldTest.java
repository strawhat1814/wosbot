package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.api.runtime.WorkspaceSession;
import dev.frostguard.engine.service.ProfileService;

class TaskQueueBearForceYieldTest {

    @BeforeAll
    static void initializeTestWorkspace() {
        WorkspaceSession.initializeLayout(WorkspacePaths.current());
    }

    @Test
    void nonBearHolderYieldsSlotWhenBearWaiterRequestsIt() {
        AccountDescriptor holder = persistedProfile("Carl");
        YieldRecordingQueue queue = new YieldRecordingQueue(holder);
        queue.retainLease();
        queue.enqueue(new ImmediateTask(holder, TpDailyTaskEnum.INTEL));

        AccountDescriptor waiter = new AccountDescriptor(holder.getId() + 100);
        waiter.setDisplayName("Kevin");
        waiter.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, true);

        queue.requestYieldForBearParticipation(waiter);
        queue.runSchedulerTick();

        assertEquals(List.of("close", "release"), queue.events);
        assertNull(queue.sessionOriginForTests());
        assertTrue(queue.statusModel.isIdleTimeExceeded());
    }

    @Test
    void bearHolderDoesNotYieldToAnotherBearWaiter() {
        AccountDescriptor holder = persistedProfile("Dave");
        YieldRecordingQueue queue = new YieldRecordingQueue(holder);
        queue.ownBearWindowOpen = true;
        queue.queuedBearWaiter = true;
        queue.retainLease();

        AccountDescriptor waiter = new AccountDescriptor(holder.getId() + 101);
        waiter.setDisplayName("Kevin");
        queue.requestYieldForBearParticipation(waiter);

        assertFalse(queue.applyPendingBearForceYield());
        assertEquals(List.of(), queue.events);
        assertTrue(queue.sessionOriginForTests() != null);
    }

    @Test
    void nonBearProfileDefersAcquireWhileBearWaiterIsQueued() {
        AccountDescriptor profile = persistedProfile("Stuart");
        YieldRecordingQueue queue = new YieldRecordingQueue(profile);
        queue.queuedBearWaiter = true;

        assertTrue(queue.shouldDeferSlotAcquireForBearWaiter());
        queue.runSchedulerTick();

        assertEquals(0, queue.acquireCount);
        assertNull(queue.sessionOriginForTests());
    }

    private static AccountDescriptor persistedProfile(String name) {
        AccountDescriptor profile = new AccountDescriptor(
                null, name + "-" + UUID.randomUUID(), "9", true, 50L, 30L);
        assertTrue(ProfileService.obtain().createAccount(profile));
        return profile;
    }

    private static final class ImmediateTask extends DelayedTask {
        private ImmediateTask(AccountDescriptor profile, TpDailyTaskEnum type) {
            super(profile, type);
            reschedule(LocalDateTime.now().minusSeconds(1));
        }

        @Override
        protected void execute() {
        }
    }

    private static final class YieldRecordingQueue extends TaskQueue {
        private final List<String> events = new ArrayList<>();
        private int acquireCount;
        private boolean queuedBearWaiter;
        private boolean ownBearWindowOpen;

        private YieldRecordingQueue(AccountDescriptor profile) {
            super(profile);
        }

        private void retainLease() {
            markSlotAcquired();
        }

        @Override
        protected void acquireSlot() {
            acquireCount++;
            markSlotAcquired();
        }

        @Override
        protected void releaseEmulatorSlotLease() {
            events.add("release");
        }

        @Override
        protected void closeEmulatorWhenYieldingSlot(DelayedTask task) {
            events.add("close");
        }

        @Override
        protected boolean hasQueuedBearParticipationWaiter() {
            return queuedBearWaiter;
        }

        @Override
        protected boolean isOwnBearParticipationWindowOpen() {
            return ownBearWindowOpen;
        }

        @Override
        boolean executeTask(DelayedTask task) {
            return true;
        }

        @Override
        protected void handleIdleTransitions() {
        }

        @Override
        protected void sleepSchedulerTick(long millis) {
        }
    }
}
