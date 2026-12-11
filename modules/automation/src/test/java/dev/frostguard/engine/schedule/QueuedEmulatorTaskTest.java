package dev.frostguard.engine.schedule;

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AccountDescriptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class QueuedEmulatorTaskTest {

    @Test
    void bearBoostOutranksHigherProfilePriority() {
        AccountDescriptor highPriority = new AccountDescriptor(8L, "A", "7", true, 89L, 0L);
        AccountDescriptor bearWaiter = new AccountDescriptor(10L, "C", "6", true, 50L, 0L);

        QueuedEmulatorTask high = new QueuedEmulatorTask(Thread.currentThread(), highPriority);
        QueuedEmulatorTask bear = new QueuedEmulatorTask(new Thread(), bearWaiter);
        high.setBearParticipationBoost(false);
        bear.setBearParticipationBoost(true);

        PriorityQueue<QueuedEmulatorTask> queue = new PriorityQueue<>();
        queue.add(high);
        queue.add(bear);

        assertSame(bear, queue.peek());
    }

    @Test
    void withoutBearBoostHigherProfilePriorityWins() {
        AccountDescriptor highPriority = new AccountDescriptor(8L, "A", "7", true, 89L, 0L);
        AccountDescriptor lowPriority = new AccountDescriptor(10L, "C", "6", true, 50L, 0L);

        QueuedEmulatorTask high = new QueuedEmulatorTask(Thread.currentThread(), highPriority);
        QueuedEmulatorTask low = new QueuedEmulatorTask(new Thread(), lowPriority);
        high.setBearParticipationBoost(false);
        low.setBearParticipationBoost(false);

        PriorityQueue<QueuedEmulatorTask> queue = new PriorityQueue<>();
        queue.add(low);
        queue.add(high);

        assertSame(high, queue.peek());
    }

    @Test
    void equalPriorityUsesArrivalOrder() throws InterruptedException {
        AccountDescriptor firstProfile = new AccountDescriptor(9L, "B", "4", true, 50L, 0L);
        AccountDescriptor secondProfile = new AccountDescriptor(10L, "C", "6", true, 50L, 0L);

        QueuedEmulatorTask first = new QueuedEmulatorTask(Thread.currentThread(), firstProfile);
        Thread.sleep(2L);
        QueuedEmulatorTask second = new QueuedEmulatorTask(new Thread(), secondProfile);
        first.setBearParticipationBoost(false);
        second.setBearParticipationBoost(false);

        PriorityQueue<QueuedEmulatorTask> queue = new PriorityQueue<>();
        queue.add(second);
        queue.add(first);

        List<QueuedEmulatorTask> order = new ArrayList<>();
        while (!queue.isEmpty()) {
            order.add(queue.poll());
        }
        assertEquals(List.of(first, second), order);
    }
}
