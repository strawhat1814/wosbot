package dev.frostguard.engine.schedule;

import java.util.Objects;

import dev.frostguard.api.domain.AccountDescriptor;

/**
 * Worker thread waiting in the emulator device-slot queue.
 *
 * <p>Order: open Bear participation window first, then descending profile
 * priority, then arrival time. Bear boost is refreshed by the slot waiter so a
 * freed slot goes to the Bear profile instead of a higher-priority non-Bear
 * head.
 */
public class QueuedEmulatorTask implements Comparable<QueuedEmulatorTask> {

    final Thread workerThread;
    final Long schedulingPriority;
    final Long arrivalTimestampNs;
    final Long associatedProfileId;
    final String targetDeviceIndex;
    private volatile boolean bearParticipationBoost;

    public QueuedEmulatorTask(Thread workerThread, AccountDescriptor profile) {
        this.workerThread = workerThread;
        this.schedulingPriority = profile.getPriority() != null ? profile.getPriority() : 0L;
        this.associatedProfileId = profile.getId();
        this.arrivalTimestampNs = System.nanoTime();
        this.targetDeviceIndex = profile.getEmulatorNumber();
        this.bearParticipationBoost = BearTrapParticipationSchedule.isSelectedWindowOpen(profile);
    }

    /** Test / refresh hook for live Bear-window boost. */
    public void setBearParticipationBoost(boolean boost) {
        this.bearParticipationBoost = boost;
    }

    public boolean hasBearParticipationBoost() {
        return bearParticipationBoost;
    }

    // Bear window first, then higher profile priority, then FIFO.
    @Override
    public int compareTo(QueuedEmulatorTask other) {
        int byBear = Boolean.compare(other.bearParticipationBoost, this.bearParticipationBoost);
        if (byBear != 0) {
            return byBear;
        }
        int byPriority = Long.compare(other.schedulingPriority, this.schedulingPriority);
        if (byPriority != 0) {
            return byPriority;
        }
        return Long.compare(this.arrivalTimestampNs, other.arrivalTimestampNs);
    }

    @Override
    public boolean equals(Object obj) {
        return this == obj;
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(this);
    }

    public Long getProfileId() {
        return associatedProfileId;
    }

    public Thread getThread() {
        return workerThread;
    }

    public String getEmulatorNumber() {
        return targetDeviceIndex;
    }

    @Override
    public String toString() {
        return "QueuedEmulatorTask{profileId=" + associatedProfileId
                + ", priority=" + schedulingPriority
                + ", bearBoost=" + bearParticipationBoost
                + ", device=" + targetDeviceIndex
                + ", thread=" + Objects.toString(workerThread, "?")
                + "}";
    }
}
