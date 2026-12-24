package dev.frostguard.engine.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.android.ddmlib.IDevice;

class EmulatorInstanceTapCacheTest {

    @Test
    void tapRetriesReuseCachedRunningAndDeviceProbes() {
        CacheHarness harness = new CacheHarness();
        harness.invokeWithRetries("0", "tap");
        harness.invokeWithRetries("0", "tap");

        assertEquals(1, harness.runningCalls.get(), "running probe should stay cached for 5 s");
        assertEquals(1, harness.findCalls.get(), "device lookup should stay cached for 30 s");
    }

    @Test
    void failedTapFallsBackToALiveDeviceProbe() {
        CacheHarness harness = new CacheHarness();
        harness.invokeWithRetries("0", "tap");
        harness.failNextAction = true;
        harness.invokeWithRetries("0", "tap");
        harness.invokeWithRetries("0", "tap");

        assertTrue(harness.findCalls.get() >= 2, "a failed tap must drop the cache and scan again");
        assertTrue(harness.runningCalls.get() >= 2, "a failed tap must refresh the running cache");
    }

    private static final class CacheHarness extends EmulatorInstance {
        final AtomicInteger runningCalls = new AtomicInteger();
        final AtomicInteger findCalls = new AtomicInteger();
        boolean failNextAction;
        private final IDevice device = (IDevice) Proxy.newProxyInstance(
                IDevice.class.getClassLoader(),
                new Class<?>[] {IDevice.class},
                (proxy, method, args) -> {
                    if ("isOnline".equals(method.getName())) {
                        return true;
                    }
                    if ("getSerialNumber".equals(method.getName())) {
                        return "127.0.0.1:5555";
                    }
                    Class<?> type = method.getReturnType();
                    if (type == boolean.class) {
                        return false;
                    }
                    if (type == int.class) {
                        return 0;
                    }
                    return null;
                });

        CacheHarness() {
            super("unused");
            this.bridge = null;
        }

        @Override
        protected void initBridge() {
        }

        @Override
        protected String getDeviceSerial(String idx) {
            return "127.0.0.1:5555";
        }

        @Override
        public void launchEmulator(String idx) {
        }

        @Override
        public void closeEmulator(String idx) {
        }

        @Override
        public boolean isRunning(String idx) {
            runningCalls.incrementAndGet();
            return true;
        }

        @Override
        protected IDevice findDevice(String idx) {
            findCalls.incrementAndGet();
            return device;
        }

        void invokeWithRetries(String idx, String tag) {
            withRetries(idx, found -> {
                if (failNextAction) {
                    failNextAction = false;
                    throw new RuntimeException("tap failed");
                }
                return Boolean.TRUE;
            }, tag);
        }
    }
}
