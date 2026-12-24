package dev.frostguard.engine.emulator;

import java.io.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.function.Supplier;

import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.api.configs.GameVersionEnum;
import dev.frostguard.engine.error.ADBConnectionException;
import dev.frostguard.api.domain.*;
import com.android.ddmlib.*;
import dev.frostguard.vision.ocr.OcrException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/*
 * Abstract ADB-backed device driver.  Provides screenshot capture, input dispatch,
 * OCR, app lifecycle, and a 3-phase escalating retry (standard → emulator restart → post-restart).
 * Subclasses supply serial mapping and platform-specific commands.
 */
public abstract class EmulatorInstance {

    private static final Logger LOG = LoggerFactory.getLogger(EmulatorInstance.class);

    protected static final int RETRY_CEILING = 10, INTER_RETRY_MS = 3000;
    protected static final int BRIDGE_PROBE_LOOPS = 10, BRIDGE_PROBE_WAIT = 500;
    private static final Duration ADB_CONNECT_TIMEOUT = Duration.ofSeconds(10);
    /** Poll interval while waiting for a quit/launch'd emulator to answer ADB. */
    static final long EMU_ESCALATE_POLL_MS = 3_000L;
    /** Max wait after escalating one dead emulator during coordinated recovery. */
    static final long EMU_ESCALATE_TIMEOUT_MS = 60_000L;
    /** Pause between escalating two failed emulators so boots do not stampede. */
    static final long EMU_ESCALATE_STAGGER_MS = 5_000L;

    protected String consolePath;
    protected AndroidDebugBridge bridge;

    private final ConcurrentHashMap<String, IDevice>      devCache  = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long>         devExpiry = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Boolean>      runCache  = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long>         runExpiry = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, RawImageData> lastFrame = new ConcurrentHashMap<>();
    private final ReentrantLock bridgeMtx = new ReentrantLock();
    private final AdbCircuitBreaker circuitBreaker = new AdbCircuitBreaker();

    protected abstract String  getDeviceSerial(String idx);
    public    abstract void    launchEmulator(String idx);
    public    abstract void    closeEmulator(String idx);
    public    abstract boolean isRunning(String idx);

    protected EmulatorInstance(String consolePath) {
        this.consolePath = consolePath;
        circuitBreaker.configure(
                () -> {},
                () -> {},
                Collections::emptyList,
                this::recoverAdbFully,
                this::adbPath);
        initBridge();
    }

    public AdbCircuitBreaker circuitBreaker() {
        return circuitBreaker;
    }

    // --- ADB bridge lifecycle ---

    protected void initBridge() {
        if (bridge != null) return;
        teardown(); AndroidDebugBridge.init(false);
        bridge = AndroidDebugBridge.createBridge(adbPath(), true, 5000, TimeUnit.MILLISECONDS);
    }

    /**
     * Recreate the ddmlib bridge. Prefer {@link #requestCoordinatedAdbRecovery(String)}
     * when queues are running — bare restarts race GlobalMonitor and peer profiles.
     */
    public void restartAdb() {
        if (!bridgeMtx.tryLock()) {
            LOG.debug("ADB restart in progress elsewhere");
            return;
        }
        try {
            recreateBridgeLocked();
        } finally {
            bridgeMtx.unlock();
        }
    }

    /**
     * Exclusive force-kill of hung host {@code adb.exe}, bridge recreate, then
     * reconnect/probe every device. Failed probes escalate that emulator
     * (quit + launch) and poll until the device answers or the wait expires.
     * Invoked by {@link AdbCircuitBreaker} during coordinated recovery.
     * Calls {@code onDeviceProbed} once per device with the <em>final</em> probe
     * result so Telegram can report live.
     */
    public AdbRecoveryReport recoverAdbFully(Collection<String> deviceIndexes,
            java.util.function.BiConsumer<String, Boolean> onDeviceProbed)
            throws InterruptedException {
        bridgeMtx.lock();
        try {
            LOG.warn("Coordinated ADB recovery: force-kill adb + bridge restart");
            killAdb();
            sleep(2000);
            recreateBridgeLocked();
            sleep(3000);
        } finally {
            bridgeMtx.unlock();
        }

        java.util.function.BiConsumer<String, Boolean> listener =
                onDeviceProbed == null ? (index, ok) -> {} : onDeviceProbed;
        Map<String, Boolean> deviceOk = new LinkedHashMap<>();
        boolean escalatedAny = false;
        if (deviceIndexes != null) {
            for (String idx : deviceIndexes) {
                if (idx == null || idx.isBlank()) {
                    continue;
                }
                if (escalatedAny) {
                    sleep(EMU_ESCALATE_STAGGER_MS);
                }
                invalidateAllCaches(idx);
                boolean ok = probe(idx);
                if (!ok) {
                    LOG.warn("ADB recovery probe failed for dev {} — escalating emulator", idx);
                    ok = escalateEmulatorAndAwaitAdb(idx);
                    escalatedAny = true;
                }
                deviceOk.put(idx, ok);
                if (ok) {
                    LOG.info("ADB recovery probe ok for dev {}", idx);
                } else {
                    LOG.warn("ADB recovery probe still failed for dev {} after escalate", idx);
                }
                try {
                    listener.accept(idx, ok);
                } catch (Exception e) {
                    LOG.warn("ADB recovery device probe listener failed for {}: {}",
                            idx, e.getMessage());
                }
            }
        }
        AdbRecoveryReport report = new AdbRecoveryReport(deviceOk);
        if (!report.anyHealthy()) {
            LOG.error("Coordinated ADB recovery: devices healthy {}/{}",
                    report.okCount(), report.totalCount());
        } else if (report.okCount() < report.totalCount()) {
            LOG.warn("Coordinated ADB recovery partial: devices healthy {}/{}",
                    report.okCount(), report.totalCount());
        }
        return report;
    }

    /**
     * Re-probe and escalate only the still-unhealthy indexes without force-killing
     * host {@code adb.exe}. Used by {@link AdbCircuitBreaker} partial follow-up.
     */
    public AdbRecoveryReport recoverFailedIndexesOnly(Collection<String> failedIndexes,
            java.util.function.BiConsumer<String, Boolean> onDeviceProbed)
            throws InterruptedException {
        java.util.function.BiConsumer<String, Boolean> listener =
                onDeviceProbed == null ? (index, ok) -> {} : onDeviceProbed;
        Map<String, Boolean> deviceOk = new LinkedHashMap<>();
        boolean escalatedAny = false;
        if (failedIndexes != null) {
            for (String idx : failedIndexes) {
                if (idx == null || idx.isBlank()) {
                    continue;
                }
                if (escalatedAny) {
                    sleep(EMU_ESCALATE_STAGGER_MS);
                }
                invalidateAllCaches(idx);
                boolean ok = probe(idx);
                if (!ok) {
                    LOG.warn("ADB failed-index follow-up: escalating emulator {}", idx);
                    ok = escalateEmulatorAndAwaitAdb(idx);
                    escalatedAny = true;
                } else {
                    LOG.info("ADB failed-index follow-up: probe ok for dev {} without relaunch", idx);
                }
                deviceOk.put(idx, ok);
                try {
                    listener.accept(idx, ok);
                } catch (Exception e) {
                    LOG.warn("ADB failed-index probe listener failed for {}: {}",
                            idx, e.getMessage());
                }
            }
        }
        return new AdbRecoveryReport(deviceOk);
    }

    /**
     * Quit + launch one emulator, then poll ADB until {@link #probe} succeeds
     * or {@link #EMU_ESCALATE_TIMEOUT_MS} elapses. Used only during coordinated
     * recovery so a single dead VM does not leave the fleet on a 2/3 "OK".
     */
    boolean escalateEmulatorAndAwaitAdb(String idx) throws InterruptedException {
        return escalateEmulatorAndAwaitAdb(idx, 5_000L, EMU_ESCALATE_POLL_MS, EMU_ESCALATE_TIMEOUT_MS);
    }

    /**
     * Package-visible timing overload for tests. {@code settleMs} is the pause
     * after quit before launch; then poll every {@code pollMs} until timeout.
     */
    boolean escalateEmulatorAndAwaitAdb(String idx, long settleMs, long pollMs, long timeoutMs)
            throws InterruptedException {
        try {
            closeEmulator(idx);
            sleep(Math.max(0L, settleMs));
            launchEmulator(idx);
        } catch (Exception e) {
            LOG.error("ADB recovery emulator escalate failed for {}: {}", idx, e.getMessage());
            return false;
        }
        long deadline = System.currentTimeMillis() + Math.max(0L, timeoutMs);
        while (System.currentTimeMillis() < deadline) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("interrupted while awaiting ADB after escalate");
            }
            sleep(Math.max(1L, pollMs));
            invalidateAllCaches(idx);
            if (probe(idx)) {
                LOG.info("ADB recovery escalate succeeded for dev {}", idx);
                return true;
            }
            LOG.debug("ADB recovery escalate still waiting for dev {}", idx);
        }
        return false;
    }

    public boolean requestCoordinatedAdbRecovery(String reason) {
        return circuitBreaker.requestRecovery(reason);
    }

    private void recreateBridgeLocked() {
        teardown();
        AndroidDebugBridge.init(false);
        bridge = AndroidDebugBridge.createBridge(adbPath(), true, 5000, TimeUnit.MILLISECONDS);
        devCache.clear();
        devExpiry.clear();
        runCache.clear();
        runExpiry.clear();
        LOG.info("ADB bridge restarted");
    }

    private void teardown() {
        try {
            AndroidDebugBridge.disconnectBridge(5000, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            LOG.warn("disconnectBridge failed: {}", e.getMessage());
        }
        try {
            AndroidDebugBridge.terminate();
        } catch (Exception e) {
            LOG.warn("AndroidDebugBridge.terminate failed: {}", e.getMessage());
        }
        bridge = null;
    }

    private String adbPath() {
        String wd = System.getProperty("user.dir");
        for (String sub : new String[]{"tools", "packaging/desktop/target/input/lib"}) {
            File f = new File(wd, sub + File.separator + "adb" + File.separator + "adb.exe");
            if (f.exists()) return f.getAbsolutePath();
        }
        return consolePath + File.separator + "adb.exe";
    }

    /**
     * Ask adb to stop, then force-terminate any remaining host {@code adb.exe}
     * processes. {@code kill-server} alone hangs when the binary is deadlocked;
     * orphan processes also explain multi-count {@code hostAdbProcesses} flakes.
     */
    private void killAdb() {
        try {
            Process p = new ProcessBuilder(adbPath(), "kill-server")
                    .directory(new File(adbPath()).getParentFile()).start();
            if (!p.waitFor(10, TimeUnit.SECONDS)) {
                LOG.warn("kill-server did not finish in 10s — destroying subprocess");
                p.destroyForcibly();
            }
        } catch (Exception e) {
            LOG.error("kill-server failed: {}", e.getMessage());
        }
        forceKillHostAdbProcesses();
    }

    /** Package-visible for tests. Returns how many adb processes were signalled. */
    int forceKillHostAdbProcesses() {
        int signalled = 0;
        try {
            List<ProcessHandle> victims = ProcessHandle.allProcesses()
                    .filter(EmulatorInstance::isHostAdbProcess)
                    .toList();
            for (ProcessHandle handle : victims) {
                try {
                    if (handle.destroyForcibly()) {
                        signalled++;
                        LOG.warn("Force-killed host ADB process pid={}", handle.pid());
                    }
                } catch (Exception e) {
                    LOG.warn("Could not force-kill ADB pid={}: {}", handle.pid(), e.getMessage());
                }
            }
            if (signalled > 0) {
                sleep(1_000);
            }
        } catch (Exception e) {
            LOG.error("Force-kill host ADB scan failed: {}", e.getMessage());
        }
        return signalled;
    }

    private static boolean isHostAdbProcess(ProcessHandle handle) {
        String cmd = handle.info().command().orElse("").toLowerCase(Locale.ROOT);
        String name = new File(cmd).getName();
        return name.equals("adb.exe") || name.equals("adb");
    }

    public String getAdbPath()                     { return adbPath(); }
    public String getPublicDeviceSerial(String idx) { return getDeviceSerial(idx); }

    // --- device discovery ---

    private void waitForBridge() throws InterruptedException {
        for (int i = 0; i < BRIDGE_PROBE_LOOPS; i++) {
            if (bridge != null && bridge.hasInitialDeviceList()) return;
            Thread.sleep(BRIDGE_PROBE_WAIT);
        }
    }

    protected IDevice findDevice(String idx) throws InterruptedException {
        waitForBridge();
        String serial = getDeviceSerial(idx);
        IDevice d = scan(serial);
        if (d != null) return d;

        LOG.info("Device {} not in bridge, connecting", serial);
        if (!adbConnect(serial)) { LOG.warn("Cannot reach {}", serial); return null; }
        for (int i = 0; i < 5; i++) {
            d = scan(serial);
            if (d != null) { LOG.info("Connected {}", serial); return d; }
            Thread.sleep(1000);
        }
        LOG.warn("Device {} still absent after connect", serial);
        return null;
    }

    /** Package-visible for null-bridge unit tests. */
    IDevice scan(String serial) {
        AndroidDebugBridge active = bridge;
        if (active == null) {
            circuitBreaker.recordFailure("this.bridge is null during device scan");
            return null;
        }
        IDevice[] devices;
        try {
            devices = active.getDevices();
        } catch (Exception e) {
            circuitBreaker.recordFailure("bridge.getDevices failed: " + e.getMessage());
            return null;
        }
        if (devices == null) {
            return null;
        }
        for (IDevice d : devices) {
            if (serial.equals(d.getSerialNumber())) {
                return d;
            }
        }
        return null;
    }

    private boolean adbConnect(String serial) {
        if (Thread.currentThread().isInterrupted()) return false;
        if (!circuitBreaker.isTransportAllowed()) {
            LOG.debug("Skipping adb connect while circuit breaker is open/cooldown");
            return false;
        }
        try {
            String ep = serial.startsWith("emulator-") ? "127.0.0.1:" + serial.substring(9) : serial;
            BoundedProcessRunner.ProcessResult result = BoundedProcessRunner.run(
                    new ProcessBuilder(adbPath(), "connect", ep)
                            .directory(new File(adbPath()).getParentFile()),
                    ADB_CONNECT_TIMEOUT);
            if (result.timedOut()) {
                String msg = "adb connect to " + ep + " did not respond within "
                        + ADB_CONNECT_TIMEOUT.toSeconds() + " seconds; killed the subprocess";
                LOG.error(msg);
                circuitBreaker.recordFailure(msg);
                return false;
            }
            String output = result.output();
            return result.exitCode() == 0
                    && (output.contains("connected") || output.contains("already connected"));
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
          catch (Exception e) {
              LOG.error("Connect error {}: {}", serial, e.getMessage());
              circuitBreaker.recordFailure("Connect error " + serial + ": " + e.getMessage());
          }
        return false;
    }

    // --- caching ---

    protected IDevice getCachedDevice(String idx) throws InterruptedException {
        if (devCache == null || devExpiry == null) {
            return findDevice(idx);
        }
        long now = System.currentTimeMillis();
        IDevice d = devCache.get(idx); Long ts = devExpiry.get(idx);
        if (d != null && ts != null && now - ts < 30_000 && d.isOnline()) return d;
        d = findDevice(idx);
        if (d != null) { devCache.put(idx, d); devExpiry.put(idx, now); }
        return d;
    }

    protected void invalidateDeviceCache(String idx) {
        if (devCache != null) {
            devCache.remove(idx);
        }
        if (devExpiry != null) {
            devExpiry.remove(idx);
        }
    }

    protected boolean isRunningCached(String idx) {
        if (runCache == null || runExpiry == null) {
            return isRunning(idx);
        }
        long now = System.currentTimeMillis();
        Boolean v = runCache.get(idx); Long ts = runExpiry.get(idx);
        if (v != null && ts != null && now - ts < 5_000) return v;
        boolean live = isRunning(idx);
        runCache.put(idx, live); runExpiry.put(idx, now);
        return live;
    }

    protected void invalidateRunningStatusCache(String idx) {
        if (runCache != null) {
            runCache.remove(idx);
        }
        if (runExpiry != null) {
            runExpiry.remove(idx);
        }
    }
    public void invalidateAllCaches(String idx) { invalidateDeviceCache(idx); invalidateRunningStatusCache(idx); }

    // --- 3-phase retry ---

    protected <T> T withRetries(String idx, Function<IDevice, T> action, String tag) {
        if (!isRunningCached(idx)) LOG.warn("Device {} appears offline before {} — will attempt retries", idx, tag);

        // Never close/relaunch LDPlayer while ADB is in coordinated recovery or
        // cooldown — multi-boot connect timeouts open the breaker, and treating
        // that as "emulator dead" reboots instances that are still starting.
        if (!circuitBreaker.isCaptureAllowed()) {
            throw unavailableDuringBreaker(tag, idx);
        }

        // Phase 1: standard retries
        T result = retryLoop(idx, action, tag, "");
        if (result != null) return result;

        if (!circuitBreaker.isCaptureAllowed()) {
            throw unavailableDuringBreaker(tag, idx);
        }

        // Phase 2: emulator restart — never for early-boot package probes.
        // "installed" runs right after ldconsole says running; quit+launch there
        // stacks InvalidMachine / stuck-boot on half-ready LDPlayer instances.
        if (!allowsEmulatorRestartRecovery(tag)) {
            throw new ADBConnectionException(
                    "Exhausted retries for " + tag + " on " + idx
                            + " (emulator restart skipped for startup probe)");
        }

        if (Thread.currentThread().isInterrupted())
            throw new ADBConnectionException("Interrupted before recovery for " + tag);
        LOG.warn("Recovering emulator for {} on dev {}", tag, idx);
        try { closeEmulator(idx); sleep(5000); launchEmulator(idx); sleep(15000); }
        catch (Exception e) { throw new ADBConnectionException("Recovery failed for " + tag, e); }

        invalidateAllCaches(idx);
        // Phase 3: post-restart retries
        result = retryLoop(idx, action, tag, "post-restart ");
        if (result != null) return result;

        throw new ADBConnectionException("Exhausted retries for " + tag + " on " + idx);
    }

    /** Tags that must not quit/launch the emulator when ADB is merely slow to appear. */
    static boolean allowsEmulatorRestartRecovery(String tag) {
        if (tag == null || tag.isBlank()) {
            return true;
        }
        return !"installed".equalsIgnoreCase(tag.trim());
    }

    private ADBConnectionException unavailableDuringBreaker(String tag, String idx) {
        AdbCircuitBreaker.State st = circuitBreaker.state();
        return new ADBConnectionException(
                "ADB unavailable for " + tag + " on " + idx
                        + "; circuit breaker=" + st
                        + " — skipping emulator reboot");
    }

    private <T> T retryLoop(String idx, Function<IDevice, T> action, String tag, String prefix) {
        // Taps reuse the 30 s device cache. A live ADB scan runs only after a miss
        // or a failed action, matching screencap's getCachedDevice() path.
        boolean liveProbe = false;
        for (int i = 1; i <= RETRY_CEILING; i++) {
            if (Thread.currentThread().isInterrupted())
                throw new ADBConnectionException("Interrupted during " + prefix + tag);
            if (!circuitBreaker.isCaptureAllowed()) {
                return null;
            }
            try {
                IDevice d = liveProbe ? findDevice(idx) : getCachedDevice(idx);
                if (d == null) {
                    liveProbe = true;
                    invalidateDeviceCache(idx);
                    if (i == RETRY_CEILING / 2
                            && circuitBreaker.isCaptureAllowed()
                            && allowsEmulatorRestartRecovery(tag)) {
                        requestCoordinatedAdbRecovery("device absent mid-retry for " + tag);
                    }
                    sleep(INTER_RETRY_MS / 2);
                    continue;
                }
                if (!d.isOnline()) {
                    liveProbe = true;
                    invalidateDeviceCache(idx);
                    sleep(2000);
                    continue;
                }
                if (liveProbe && devCache != null && devExpiry != null) {
                    devCache.put(idx, d);
                    devExpiry.put(idx, System.currentTimeMillis());
                }
                return action.apply(d);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ADBConnectionException("Interrupted during " + prefix + tag, e);
            } catch (Exception e) {
                liveProbe = true;
                invalidateAllCaches(idx);
                LOG.warn("{}Attempt {}/{} for {}: {}", prefix, i, RETRY_CEILING, tag, e.getMessage());
                circuitBreaker.recordFailure(e.getMessage());
                if (i >= RETRY_CEILING - 2
                        && circuitBreaker.isCaptureAllowed()
                        && allowsEmulatorRestartRecovery(tag)) {
                    requestCoordinatedAdbRecovery("retries exhausted for " + tag + ": " + e.getMessage());
                    sleep(INTER_RETRY_MS);
                } else {
                    sleep(INTER_RETRY_MS / 2);
                }
            }
        }
        return null;
    }

    // --- ADB health check ---

    /**
     * Default bound for {@link #waitUntilAdbReady(String)} after {@code ldconsole}
     * reports running but Android/ADB is still coming up (cold LDPlayer boot).
     */
    public static final Duration DEFAULT_ADB_READY_TIMEOUT = Duration.ofMinutes(3);
    /** Poll while waiting for first ADB shell after the emulator process appears. */
    static final long ADB_READY_POLL_MS = 2_000L;

    public boolean performAdbHealthCheck(String idx) {
        LOG.info("ADB health check for dev {}", idx);
        if (probe(idx)) return true;
        if (!circuitBreaker.isCaptureAllowed()) {
            LOG.warn("ADB health check skipped coordinated recovery — circuit breaker={}",
                    circuitBreaker.state());
            return false;
        }

        LOG.warn("Failed — requesting coordinated ADB recovery");
        requestCoordinatedAdbRecovery("health check failed for dev " + idx);
        return probe(idx);
    }

    /**
     * Block until a soft ADB shell probe succeeds, or {@code timeout} elapses.
     * Used after the emulator <em>process</em> is up and before {@code pm}/package
     * checks. Does not open the circuit breaker or quit/launch the emulator —
     * those recoveries thrash half-booted LDPlayer instances.
     */
    public boolean waitUntilAdbReady(String idx) {
        return waitUntilAdbReady(idx, DEFAULT_ADB_READY_TIMEOUT);
    }

    public boolean waitUntilAdbReady(String idx, Duration timeout) {
        Duration bound = timeout == null || timeout.isNegative() || timeout.isZero()
                ? DEFAULT_ADB_READY_TIMEOUT
                : timeout;
        long deadline = System.currentTimeMillis() + bound.toMillis();
        int attempts = 0;
        LOG.info("Waiting up to {}s for ADB on dev {} (emulator process may be up before Android)",
                bound.toSeconds(), idx);
        while (System.currentTimeMillis() < deadline) {
            if (Thread.currentThread().isInterrupted()) {
                Thread.currentThread().interrupt();
                return false;
            }
            if (!circuitBreaker.isTransportAllowed()) {
                LOG.warn("ADB ready wait aborted for dev {} — circuit breaker={}",
                        idx, circuitBreaker.state());
                return false;
            }
            attempts++;
            if (softProbe(idx)) {
                LOG.info("ADB ready on dev {} after {} soft probe(s)", idx, attempts);
                return true;
            }
            sleep(ADB_READY_POLL_MS);
        }
        LOG.warn("ADB not ready on dev {} after {}s ({} soft probes)",
                idx, bound.toSeconds(), attempts);
        return false;
    }

    /** Package-visible so recovery escalate unit tests can stub device readiness. */
    boolean probe(String idx) {
        try {
            invalidateDeviceCache(idx);
            IDevice d = findDevice(idx);
            if (d == null || !d.isOnline()) return false;
            CollectingOutputReceiver r = new CollectingOutputReceiver();
            d.executeShellCommand("echo adb_ok", r, 5000, TimeUnit.MILLISECONDS);
            return r.getOutput().trim().contains("adb_ok");
        } catch (Exception e) { return false; }
    }

    /**
     * Like {@link #probe(String)} but never records circuit failures or requests
     * coordinated recovery — safe to poll during cold boot.
     */
    boolean softProbe(String idx) {
        try {
            invalidateDeviceCache(idx);
            waitForBridge();
            String serial = getDeviceSerial(idx);
            IDevice d = scan(serial);
            if (d == null) {
                softAdbConnect(serial);
                d = scan(serial);
            }
            if (d == null || !d.isOnline()) {
                return false;
            }
            CollectingOutputReceiver r = new CollectingOutputReceiver();
            d.executeShellCommand("echo adb_ok", r, 5000, TimeUnit.MILLISECONDS);
            return r.getOutput().trim().contains("adb_ok");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /** {@code adb connect} without {@link AdbCircuitBreaker#recordFailure}. */
    private boolean softAdbConnect(String serial) {
        if (Thread.currentThread().isInterrupted()) {
            return false;
        }
        if (!circuitBreaker.isTransportAllowed()) {
            return false;
        }
        try {
            String ep = serial.startsWith("emulator-") ? "127.0.0.1:" + serial.substring(9) : serial;
            BoundedProcessRunner.ProcessResult result = BoundedProcessRunner.run(
                    new ProcessBuilder(adbPath(), "connect", ep)
                            .directory(new File(adbPath()).getParentFile()),
                    ADB_CONNECT_TIMEOUT);
            if (result.timedOut()) {
                return false;
            }
            String output = result.output();
            return result.exitCode() == 0
                    && (output.contains("connected") || output.contains("already connected"));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    // --- screen capture ---

    public RawImageData captureScreenshot(String idx) {
        String serial = getDeviceSerial(idx);
        if (serial == null) throw new ADBConnectionException("No serial for dev " + idx);
        if (!circuitBreaker.isCaptureAllowed()) {
            AdbCircuitBreaker.State st = circuitBreaker.state();
            throw new ADBConnectionException(
                    "ADB capture suppressed; circuit breaker=" + st
                            + (st == AdbCircuitBreaker.State.COOLDOWN
                                    ? " until " + circuitBreaker.lastOpenReason()
                                    : " reason=" + circuitBreaker.lastOpenReason()));
        }
        ByteArrayOutputStream buf = new ByteArrayOutputStream(720 * 1280 * 4 + 64);
        try {
            IDevice d = getCachedDevice(idx);
            if (d == null || !d.isOnline()) {
                throw new ADBConnectionException("Device is offline");
            }
            d.executeShellCommand("screencap", new CollectingOutputReceiver() {
                @Override public void addOutput(byte[] data, int off, int len) { buf.write(data, off, len); }
            }, 2000, TimeUnit.MILLISECONDS);
            byte[] raw = buf.toByteArray();
            if (raw.length < 12) throw new RuntimeException("screencap too small");
            int w = le32(raw, 0), h = le32(raw, 4), fmt = le32(raw, 8);
            int bitsPerPixel = (fmt == 1) ? 32 : 16;
            int bytesPerPixel = bitsPerPixel / 8;
            int headerLength = raw.length - (w * h * bytesPerPixel);
            if (headerLength < 12 || headerLength > 64) {
                headerLength = 12;
            }
            byte[] px = new byte[raw.length - headerLength];
            System.arraycopy(raw, headerLength, px, 0, px.length);
            RawImageData frame = RawImageData.capture(px, w, h, bitsPerPixel);
            lastFrame.put(idx, frame);
            circuitBreaker.recordSuccess();
            return frame;
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            String message = captureFailureMessage(idx, serial, buf.size(), e);
            circuitBreaker.recordFailure(message);
            throw new RuntimeException(message, e);
        }
    }

    static String captureFailureMessage(String idx, String serial, int receivedBytes, Exception failure) {
        String timeout = failure instanceof com.android.ddmlib.TimeoutException
                ? "commandTimeoutMs=2000"
                : "commandTimeoutMs=2000 (not reached or not identified as timeout)";
        return "ADB screencap failed; emulator=" + idx
                + "; serial=" + serial
                + "; command=screencap"
                + "; " + timeout
                + "; receivedBytes=" + receivedBytes
                + "; exitDetail=ddmlib shell capture exposes no process exit code"
                + "; cause=" + failure.getClass().getSimpleName() + ": "
                + Objects.requireNonNullElse(failure.getMessage(), "no message");
    }

    private static int le32(byte[] b, int o) {
        return (b[o]&0xFF) | ((b[o+1]&0xFF)<<8) | ((b[o+2]&0xFF)<<16) | ((b[o+3]&0xFF)<<24);
    }

    // --- input ---

    // Package-private on purpose: only EmulatorController (same package) may
    // dispatch physical taps, and it is itself restricted to the shared input
    // layer by the repository-wide TapInputArchitectureTest rules.
    boolean touchArea(String idx, PointData a, PointData b)                    { return tap(idx, a, b, 1, 0); }
    boolean touchArea(String idx, PointData a, PointData b, int n, int delMs) { return tap(idx, a, b, n, delMs); }

    private boolean tap(String idx, PointData c1, PointData c2, int reps, int delMs) {
        return withRetries(idx, dev -> {
            Random rng = new Random();
            int x0 = Math.min(c1.getX(), c2.getX()), x1 = Math.max(c1.getX(), c2.getX());
            int y0 = Math.min(c1.getY(), c2.getY()), y1 = Math.max(c1.getY(), c2.getY());
            for (int t = 0; t < reps; t++) {
                int tx = x0 + rng.nextInt(Math.max(1, x1 - x0 + 1));
                int ty = y0 + rng.nextInt(Math.max(1, y1 - y0 + 1));
                try { dev.executeShellCommand("input tap " + tx + " " + ty, new NullOutputReceiver()); Thread.sleep(delMs); }
                catch (Exception e) { throw new RuntimeException(e); }
            }
            return Boolean.TRUE;
        }, "tap");
    }

    public void swipe(String idx, PointData from, PointData to) {
        swipe(idx, from, to, null);
    }

    public void swipe(String idx, PointData from, PointData to, int durationMs) {
        if (durationMs <= 0) {
            throw new IllegalArgumentException("Swipe duration must be positive");
        }
        swipe(idx, from, to, Integer.valueOf(durationMs));
    }

    private void swipe(String idx, PointData from, PointData to, Integer durationMs) {
        withRetries(idx, dev -> {
            try {
                // Timed holds (e.g. Growth furniture Upgrade) must outlive the swipe itself.
                // Default ddmlib timeout is too short for multi-second swipes → UnresponsiveException
                // → retry storms that keep holding and can crash the game client.
                long timeoutMs = durationMs == null
                        ? 5_000L
                        : Math.max(5_000L, durationMs.longValue() + 3_000L);
                dev.executeShellCommand(
                        swipeCommand(from, to, durationMs),
                        new NullOutputReceiver(),
                        timeoutMs,
                        TimeUnit.MILLISECONDS);
            }
            catch (Exception e) { throw new RuntimeException(e); }
            return Boolean.TRUE;
        }, "swipe");
    }

    static String swipeCommand(PointData from, PointData to, Integer durationMs) {
        String command = "input swipe " + from.getX() + " " + from.getY()
                + " " + to.getX() + " " + to.getY();
        return durationMs == null ? command : command + " " + durationMs;
    }

    public void pressBackButton(String idx) {
        withRetries(idx, dev -> {
            try { dev.executeShellCommand("input keyevent KEYCODE_BACK", new NullOutputReceiver()); }
            catch (Exception e) { throw new RuntimeException(e); }
            return Boolean.TRUE;
        }, "back");
    }

    public void writeText(String idx, String text) {
        withRetries(idx, dev -> {
            try { dev.executeShellCommand("input text \"" + esc(text) + "\"", new NullOutputReceiver()); }
            catch (Exception e) { throw new RuntimeException(e); }
            return Boolean.TRUE;
        }, "text");
    }

    public void clearText(String idx, int n) {
        withRetries(idx, dev -> {
            try { for (int c = 0; c < n; c++) { dev.executeShellCommand("input keyevent KEYCODE_DEL", new NullOutputReceiver()); Thread.sleep(50); } }
            catch (Exception e) { throw new RuntimeException(e); }
            return Boolean.TRUE;
        }, "clear");
    }

    private String esc(String s) {
        if (s == null || s.isEmpty()) return "";
        return s.replace(" ", "%s").replace("\"", "\\\"").replace("'", "\\'")
                .replace("$", "\\$").replace("`", "\\`").replace("\\", "\\\\")
                .replace("&", "\\&").replace("|", "\\|").replace(";", "\\;")
                .replace("<", "\\<").replace(">", "\\>").replace("(", "\\(").replace(")", "\\)");
    }

    // --- app management ---

    public boolean isAppInstalled(String idx, String pkg) {
        return withRetries(idx, dev -> {
            try {
                StringBuilder out = new StringBuilder();
                dev.executeShellCommand("pm list packages | grep " + pkg, new IShellOutputReceiver() {
                    public void addOutput(byte[] d, int o, int l) { out.append(new String(d, o, l)); }
                    public void flush() {} public boolean isCancelled() { return false; }
                });
                return !out.toString().trim().isEmpty();
            } catch (Exception e) { throw new RuntimeException(e); }
        }, "installed");
    }

    public boolean isPackageRunning(String idx, String pkg) {
        return withRetries(idx, dev -> {
            try {
                for (String cmd : List.of("dumpsys window windows", "dumpsys window displays",
                        "dumpsys window", "dumpsys activity activities")) {
                    CollectingOutputReceiver r = new CollectingOutputReceiver();
                    dev.executeShellCommand(cmd, r, 5, TimeUnit.SECONDS);
                    for (String line : r.getOutput().split("\\r?\\n")) {
                        String t = line.trim();
                        boolean win = cmd.contains("window"), act = cmd.contains("activity");
                        if (win && (t.contains("mCurrentFocus") || t.contains("mFocusedApp")) && t.contains(pkg + "/")) return true;
                        if (act && t.contains("mResumedActivity") && t.contains(pkg + "/")) return true;
                    }
                }
                return false;
            } catch (Exception e) { throw new RuntimeException(e); }
        }, "running");
    }

    public void launchApp(String idx, String pkg) {
        withRetries(idx, dev -> {
            try { dev.executeShellCommand("monkey -p " + pkg + " -c android.intent.category.LAUNCHER 1", new NullOutputReceiver()); LOG.info("Launched {} on {}", pkg, idx); }
            catch (Exception e) { throw new RuntimeException(e); }
            return Boolean.TRUE;
        }, "launch");
    }

    public void forceStopApp(String idx, String pkg) {
        withRetries(idx, dev -> {
            try {
                dev.executeShellCommand("am force-stop " + pkg, new NullOutputReceiver());
                LOG.info("Force-stopped {} on {}", pkg, idx);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            return Boolean.TRUE;
        }, "force-stop");
    }

    public void sendGameToBackground(String idx) {
        withRetries(idx, dev -> {
            try { dev.executeShellCommand("input keyevent KEYCODE_HOME", new NullOutputReceiver()); }
            catch (Exception e) { throw new RuntimeException(e); }
            return Boolean.TRUE;
        }, "home");
    }

    // --- OCR ---

    public String readText(String idx, PointData a, PointData b) throws IOException, OcrException {
        return readText(idx, a, b, null, false);
    }

    public String readText(String idx, PointData a, PointData b, OcrSettingsData cfg) throws IOException, OcrException {
        return readText(idx, a, b, cfg, false);
    }

    public String readText(String idx, PointData a, PointData b, OcrSettingsData cfg, boolean reuseFrame) throws IOException, OcrException {
        RawImageData scr = selectFrame(lastFrame, idx, reuseFrame, () -> captureScreenshot(idx));
        if (scr == null) throw new IOException("Capture null");
        String lang = (EmulatorController.GAME == GameVersionEnum.CHINA) ? "eng+chi_sim" : "eng";
        if (cfg == null) {
            return OcrEngine.recognizeText(scr, a, b, lang);
        }
        return OcrEngine.recognizeText(scr, a, b, cfg);
    }

    static RawImageData selectFrame(Map<String, RawImageData> frames, String idx,
            boolean reuseFrame, Supplier<RawImageData> capture) {
        RawImageData cached = reuseFrame ? frames.get(idx) : null;
        return cached != null ? cached : capture.get();
    }

    protected int getColorComponent(RawImage img, int base, int bit) {
        return bit == -1 ? 0 : img.data[base + (bit / 8)] & 0xFF;
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
