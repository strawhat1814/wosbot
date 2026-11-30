package dev.frostguard.engine.emulator.instance;

import dev.frostguard.engine.emulator.BoundedProcessRunner;
import dev.frostguard.engine.emulator.EmulatorInstance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Controls MuMu Player emulator instances through the {@code MuMuManager.exe}
 * CLI.  Handles lifecycle operations (boot / shutdown) and ADB serial
 * resolution using MuMu's port-mapping convention.
 *
 * <p>Current MuMu Nx builds expose {@code control -v &lt;index&gt; launch|shutdown}
 * and {@code info -v &lt;index&gt;} JSON. The legacy {@code api -v &lt;index&gt;
 * *_player} verbs frequently return exit code {@code -2} without stopping the
 * instance, which left more physical clients running than {@code MAX_RUNNING_EMULATORS}.
 */
public class MuMuEmulatorInstance extends EmulatorInstance {

    private static final Logger log = LoggerFactory.getLogger(MuMuEmulatorInstance.class);

    private static final int ADB_BASE_PORT = 16384;
    private static final int ADB_PORT_STRIDE = 32;
    private static final Duration STATE_PROBE_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration ACTION_TIMEOUT = Duration.ofSeconds(45);
    private static final Duration CLOSE_VERIFY_TIMEOUT = Duration.ofSeconds(20);
    private static final long CLOSE_POLL_MILLIS = 500L;
    private static final String RUNNING_TOKEN = "state=start_finished";
    private static final ReentrantLock MANAGER_LOCK = new ReentrantLock();

    public MuMuEmulatorInstance(String executablePath) {
        super(executablePath);
    }

    /**
     * MuMu ADB port formula: {@code 16384 + index × 32}.
     */
    @Override
    protected String getDeviceSerial(String identifier) {
        int idx = Integer.parseInt(identifier);
        return "127.0.0.1:" + (ADB_BASE_PORT + idx * ADB_PORT_STRIDE);
    }

    @Override
    public void launchEmulator(String identifier) {
        executeControlAction(identifier, "launch");
        log.info("Launch requested for MuMu instance {}", identifier);
    }

    @Override
    public void closeEmulator(String identifier) {
        executeControlAction(identifier, "shutdown");
        log.info("Shutdown requested for MuMu instance {}", identifier);
        if (awaitStopped(identifier, CLOSE_VERIFY_TIMEOUT)) {
            return;
        }
        log.warn("MuMu instance {} still running after shutdown; retrying once", identifier);
        executeControlAction(identifier, "shutdown");
        if (!awaitStopped(identifier, CLOSE_VERIFY_TIMEOUT)) {
            log.error("MuMu instance {} remained running after shutdown retry", identifier);
        }
    }

    @Override
    public boolean isRunning(String identifier) {
        try {
            return readRunningState(buildInfoProcess(identifier), STATE_PROBE_TIMEOUT);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            log.debug("State probe interrupted for MuMu #{}", identifier);
        } catch (IOException ioe) {
            log.error("Cannot query MuMu state for instance #{}", identifier, ioe);
        }
        return false;
    }

    // ── internal helpers ─────────────────────────────────────────────

    private Path resolveManagerBinary() {
        return Paths.get(consolePath, "MuMuManager.exe");
    }

    private ProcessBuilder buildControlProcess(String instanceId, String action) {
        List<String> cmd = List.of(
                resolveManagerBinary().toString(),
                "control", "-v", instanceId, action);
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(Paths.get(consolePath).getParent().toFile());
        return pb;
    }

    private ProcessBuilder buildInfoProcess(String instanceId) {
        List<String> cmd = List.of(
                resolveManagerBinary().toString(),
                "info", "-v", instanceId);
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(Paths.get(consolePath).getParent().toFile());
        return pb;
    }

    private void executeControlAction(String instanceId, String action) {
        MANAGER_LOCK.lock();
        try {
            BoundedProcessRunner.ProcessResult result = BoundedProcessRunner.run(
                    buildControlProcess(instanceId, action), ACTION_TIMEOUT);
            if (result.timedOut()) {
                log.error("MuMu control '{}' timed out after {} seconds; killed the manager process",
                        action, ACTION_TIMEOUT.toSeconds());
                return;
            }
            if (result.exitCode() != 0) {
                log.error("MuMu control '{}' exited with code {}", action, result.exitCode());
                return;
            }
            Integer errCode = parseErrCode(result.output());
            if (errCode != null && errCode != 0) {
                log.error("MuMu control '{}' replied errcode={} output={}",
                        action, errCode, summarize(result.output()));
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            log.debug("MuMu control '{}' interrupted; killed the manager process", action);
        } catch (IOException ioe) {
            log.error("Failed to execute MuMu control '{}'", action, ioe);
        } finally {
            MANAGER_LOCK.unlock();
        }
    }

    private boolean awaitStopped(String identifier, Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (!isRunning(identifier)) {
                return true;
            }
            try {
                TimeUnit.MILLISECONDS.sleep(CLOSE_POLL_MILLIS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return !isRunning(identifier);
            }
        }
        return !isRunning(identifier);
    }

    static boolean readRunningState(ProcessBuilder managerProcess, Duration timeout)
            throws IOException, InterruptedException {
        MANAGER_LOCK.lock();
        try {
            BoundedProcessRunner.ProcessResult result = BoundedProcessRunner.run(managerProcess, timeout);
            if (result.timedOut()) {
                log.warn("MuMu state probe timed out after {} seconds; killed the manager process",
                        timeout.toSeconds());
                return false;
            }
            if (result.exitCode() != 0) {
                return false;
            }
            return isRunningOutput(result.output());
        } finally {
            MANAGER_LOCK.unlock();
        }
    }

    /**
     * Accepts either modern {@code info -v} JSON or the legacy {@code player_state}
     * token so unit fixtures and older manager builds keep working.
     */
    static boolean isRunningOutput(String output) {
        if (output == null || output.isBlank()) {
            return false;
        }
        String normalized = output.toLowerCase(Locale.ROOT);
        if (normalized.contains("\"is_process_started\": true")
                || normalized.contains("\"is_process_started\":true")) {
            return true;
        }
        if (normalized.contains("\"is_process_started\": false")
                || normalized.contains("\"is_process_started\":false")) {
            return false;
        }
        return output.contains(RUNNING_TOKEN);
    }

    static Integer parseErrCode(String output) {
        if (output == null || output.isBlank()) {
            return null;
        }
        int key = output.indexOf("\"errcode\"");
        if (key < 0) {
            return null;
        }
        int colon = output.indexOf(':', key);
        if (colon < 0) {
            return null;
        }
        int start = colon + 1;
        while (start < output.length() && Character.isWhitespace(output.charAt(start))) {
            start++;
        }
        int end = start;
        if (end < output.length() && output.charAt(end) == '-') {
            end++;
        }
        while (end < output.length() && Character.isDigit(output.charAt(end))) {
            end++;
        }
        if (end == start || (end == start + 1 && output.charAt(start) == '-')) {
            return null;
        }
        try {
            return Integer.parseInt(output.substring(start, end));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String summarize(String output) {
        if (output == null) {
            return "";
        }
        String trimmed = output.replace('\n', ' ').trim();
        return trimmed.length() <= 160 ? trimmed : trimmed.substring(0, 160) + "...";
    }
}
