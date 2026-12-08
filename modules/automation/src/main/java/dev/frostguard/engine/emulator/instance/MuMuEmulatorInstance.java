package dev.frostguard.engine.emulator.instance;

import dev.frostguard.engine.emulator.BoundedProcessRunner;
import dev.frostguard.engine.emulator.EmulatorInstance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Controls MuMu Player emulator instances through the {@code MuMuManager.exe}
 * CLI.  Handles lifecycle operations (boot / shutdown) and ADB serial
 * resolution using MuMu's port-mapping convention.
 *
 * <p>Current MuMu Nx builds expose {@code control -v &lt;index&gt; launch|shutdown}
 * and {@code info -v &lt;index&gt;} JSON. The legacy {@code api -v &lt;index&gt;
 * *_player} verbs frequently return exit code {@code -2} without stopping the
 * instance, which left more physical clients running than {@code MAX_RUNNING_EMULATORS}.
 *
 * <p>When {@code control shutdown} still leaves {@code MuMuNxDevice.exe} alive,
 * close falls back to a host force-kill of that index's device process. Do not
 * tree-kill: every device shares one {@code MuMuNxMain.exe} parent.
 */
public class MuMuEmulatorInstance extends EmulatorInstance {

    private static final Logger log = LoggerFactory.getLogger(MuMuEmulatorInstance.class);

    private static final int ADB_BASE_PORT = 16384;
    private static final int ADB_PORT_STRIDE = 32;
    private static final Duration STATE_PROBE_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration ACTION_TIMEOUT = Duration.ofSeconds(45);
    private static final Duration CLOSE_VERIFY_TIMEOUT = Duration.ofSeconds(20);
    private static final Duration FORCE_KILL_SCAN_TIMEOUT = Duration.ofSeconds(15);
    private static final long CLOSE_POLL_MILLIS = 500L;
    private static final String RUNNING_TOKEN = "state=start_finished";
    private static final String DEVICE_PROCESS_NAME = "MuMuNxDevice.exe";
    private static final ReentrantLock MANAGER_LOCK = new ReentrantLock();
    private static final Pattern PID_LINE = Pattern.compile("^(\\d+)\\s*$", Pattern.MULTILINE);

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
        if (awaitStopped(identifier, CLOSE_VERIFY_TIMEOUT)) {
            return;
        }
        log.warn("MuMu instance {} remained after shutdown retry; force-killing host device process",
                identifier);
        forceKillHostDevice(identifier);
        if (!awaitStopped(identifier, CLOSE_VERIFY_TIMEOUT)) {
            log.error("MuMu instance {} remained running after force kill", identifier);
        }
    }

    @Override
    public boolean isRunning(String identifier) {
        boolean infoSaysRunning = false;
        try {
            infoSaysRunning = readRunningState(buildInfoProcess(identifier), STATE_PROBE_TIMEOUT);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            log.debug("State probe interrupted for MuMu #{}", identifier);
        } catch (IOException ioe) {
            log.error("Cannot query MuMu state for instance #{}", identifier, ioe);
        }
        if (infoSaysRunning) {
            return true;
        }
        // MuMu info can time out or report stopped while MuMuNxDevice.exe is still
        // alive. Trust the host process for orphan sweeps and close verification.
        List<Long> hostPids = findDevicePidsByCommandLine(identifier);
        if (!hostPids.isEmpty()) {
            log.warn("MuMu info reports stopped/unavailable for instance {} but host device process is alive pids={}",
                    identifier, hostPids);
            return true;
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

    /**
     * Reads {@code "pid": N} from MuMu {@code info -v} JSON. The field can be
     * stale after a soft restart, so callers must also match by command line.
     */
    static Long parsePid(String output) {
        if (output == null || output.isBlank()) {
            return null;
        }
        int key = output.indexOf("\"pid\"");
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
        while (end < output.length() && Character.isDigit(output.charAt(end))) {
            end++;
        }
        if (end == start) {
            return null;
        }
        try {
            long pid = Long.parseLong(output.substring(start, end));
            return pid > 0 ? pid : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /**
     * True when a host command line targets MuMu index {@code identifier}
     * ({@code -v N} as a whole token, so {@code -v 1} does not match {@code -v 10}).
     */
    static boolean commandLineTargetsIndex(String commandLine, String identifier) {
        if (commandLine == null || commandLine.isBlank() || identifier == null || identifier.isBlank()) {
            return false;
        }
        Pattern pattern = Pattern.compile(
                "(?i)(?:^|\\s)-v\\s+" + Pattern.quote(identifier.trim()) + "(?:\\s|$)");
        return pattern.matcher(commandLine).find();
    }

    static List<Long> parsePidLines(String output) {
        if (output == null || output.isBlank()) {
            return List.of();
        }
        List<Long> pids = new ArrayList<>();
        Matcher matcher = PID_LINE.matcher(output);
        while (matcher.find()) {
            try {
                long pid = Long.parseLong(matcher.group(1));
                if (pid > 0) {
                    pids.add(pid);
                }
            } catch (NumberFormatException ignored) {
                // skip malformed lines
            }
        }
        return pids;
    }

    private void forceKillHostDevice(String identifier) {
        Set<Long> candidates = new LinkedHashSet<>();
        Long infoPid = readInfoPid(identifier);
        if (infoPid != null) {
            candidates.add(infoPid);
        }
        candidates.addAll(findDevicePidsByCommandLine(identifier));
        if (candidates.isEmpty()) {
            log.error("No host PID found to force-kill MuMu instance {}", identifier);
            return;
        }
        int signalled = 0;
        for (long pid : candidates) {
            if (forceKillPid(pid, identifier)) {
                signalled++;
            }
        }
        if (signalled == 0) {
            log.error("Force-kill candidates for MuMu instance {} were already dead: {}",
                    identifier, candidates);
        }
    }

    private Long readInfoPid(String identifier) {
        try {
            BoundedProcessRunner.ProcessResult result;
            MANAGER_LOCK.lock();
            try {
                result = BoundedProcessRunner.run(buildInfoProcess(identifier), STATE_PROBE_TIMEOUT);
            } finally {
                MANAGER_LOCK.unlock();
            }
            if (result.timedOut() || result.exitCode() != 0) {
                return null;
            }
            return parsePid(result.output());
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return null;
        } catch (IOException ioe) {
            log.warn("Cannot read MuMu info PID for instance {}: {}", identifier, ioe.getMessage());
            return null;
        }
    }

    private List<Long> findDevicePidsByCommandLine(String identifier) {
        if (!isWindows() || identifier == null || identifier.isBlank()) {
            return List.of();
        }
        // Match -v N as a whole token; never tree-kill (shared MuMuNxMain parent).
        String script = String.join(" ",
                "Get-CimInstance Win32_Process -Filter \"Name='" + DEVICE_PROCESS_NAME + "'\" |",
                "Where-Object { [string]$_.CommandLine -match ('(?i)(?:^|\\s)-v\\s+' + [regex]::Escape('"
                        + identifier.trim() + "') + '(?:\\s|$)') } |",
                "ForEach-Object { $_.ProcessId }");
        try {
            BoundedProcessRunner.ProcessResult result = BoundedProcessRunner.run(
                    new ProcessBuilder(
                            "powershell.exe",
                            "-NoProfile",
                            "-ExecutionPolicy", "Bypass",
                            "-Command", script),
                    FORCE_KILL_SCAN_TIMEOUT);
            if (result.timedOut()) {
                log.warn("MuMu device PID scan timed out for instance {}", identifier);
                return List.of();
            }
            return parsePidLines(result.output());
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return List.of();
        } catch (IOException ioe) {
            log.warn("MuMu device PID scan failed for instance {}: {}", identifier, ioe.getMessage());
            return List.of();
        }
    }

    private boolean forceKillPid(long pid, String identifier) {
        Optional<ProcessHandle> handle = ProcessHandle.of(pid);
        if (handle.isEmpty() || !handle.get().isAlive()) {
            return false;
        }
        try {
            if (handle.get().destroyForcibly()) {
                log.warn("Force-killed {} pid={} for MuMu instance {}",
                        DEVICE_PROCESS_NAME, pid, identifier);
                return true;
            }
        } catch (Exception e) {
            log.warn("Force-kill pid={} for MuMu instance {} failed: {}",
                    pid, identifier, e.getMessage());
        }
        return false;
    }

    private static boolean isWindows() {
        String os = System.getProperty("os.name", "");
        return os.toLowerCase(Locale.ROOT).contains("win");
    }

    private static String summarize(String output) {
        if (output == null) {
            return "";
        }
        String trimmed = output.replace('\n', ' ').trim();
        return trimmed.length() <= 160 ? trimmed : trimmed.substring(0, 160) + "...";
    }
}
