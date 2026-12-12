package dev.frostguard.engine.emulator;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmulatorInstanceAdbReadyWaitTest {

    @Test
    void allowsEmulatorRestartRecoverySkipsInstalledTag() {
        assertFalse(EmulatorInstance.allowsEmulatorRestartRecovery("installed"));
        assertFalse(EmulatorInstance.allowsEmulatorRestartRecovery("Installed"));
        assertTrue(EmulatorInstance.allowsEmulatorRestartRecovery("screencap"));
        assertTrue(EmulatorInstance.allowsEmulatorRestartRecovery("running"));
    }

    @Test
    void waitUntilAdbReadyReturnsTrueWhenSoftProbeSucceeds() {
        AtomicInteger probes = new AtomicInteger();
        ReadyHarness harness = new ReadyHarness(probes, 2);
        assertTrue(harness.waitUntilAdbReady("4", Duration.ofSeconds(5)));
        assertEquals(2, probes.get());
    }

    @Test
    void waitUntilAdbReadyTimesOutWhenSoftProbeNeverSucceeds() {
        AtomicInteger probes = new AtomicInteger();
        ReadyHarness harness = new ReadyHarness(probes, Integer.MAX_VALUE);
        assertFalse(harness.waitUntilAdbReady("4", Duration.ofMillis(50)));
        assertTrue(probes.get() >= 1);
    }

    private static final class ReadyHarness extends EmulatorInstance {
        private final AtomicInteger probes;
        private final int succeedOnAttempt;

        ReadyHarness(AtomicInteger probes, int succeedOnAttempt) {
            super("unused");
            this.probes = probes;
            this.succeedOnAttempt = succeedOnAttempt;
        }

        @Override
        protected void initBridge() {
        }

        @Override
        protected String getDeviceSerial(String idx) {
            return "127.0.0.1:5563";
        }

        @Override
        public void launchEmulator(String idx) {
        }

        @Override
        public void closeEmulator(String idx) {
        }

        @Override
        public boolean isRunning(String idx) {
            return true;
        }

        @Override
        boolean softProbe(String idx) {
            return probes.incrementAndGet() >= succeedOnAttempt;
        }
    }
}
