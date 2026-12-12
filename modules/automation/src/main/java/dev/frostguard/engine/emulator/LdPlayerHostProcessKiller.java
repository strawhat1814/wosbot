package dev.frostguard.engine.emulator;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Force-kills host processes that belong to one LDPlayer slot when soft
 * {@code ldconsole quit} leaves zombies. Matches {@code dnplayer.exe index=N}
 * and {@code Ld9BoxHeadless.exe ... leidianN}.
 *
 * <p>Prefers {@link ProcessHandle} command lines. On Windows those are often
 * blank for elevated/VBox processes, so a CIM fallback (same technique as
 * {@link LdPlayerVmMemoryGuard}) recovers pid + command line when the JVM
 * cannot see args — otherwise bloated quit/launch stacks InvalidMachine boots
 * on top of a living headless zombie.
 */
public final class LdPlayerHostProcessKiller {

    private static final Logger LOG = LoggerFactory.getLogger(LdPlayerHostProcessKiller.class);
    private static final Pattern SAMPLE_LINE = Pattern.compile("^(\\d+)\\|(.+)$");

    private LdPlayerHostProcessKiller() {
    }

    /**
     * True when a process command line belongs to LDPlayer {@code index}.
     * Rejects prefix collisions ({@code index=4} vs {@code index=40},
     * {@code leidian4} vs {@code leidian40}).
     */
    static boolean commandLineOwnsIndex(String commandLine, String index) {
        if (commandLine == null || commandLine.isBlank() || index == null || index.isBlank()) {
            return false;
        }
        if (!index.chars().allMatch(Character::isDigit)) {
            return false;
        }
        String cmd = commandLine.toLowerCase(Locale.ROOT);
        String name = processName(cmd);
        boolean dnplayer = name.equals("dnplayer.exe") || name.equals("dnplayer")
                || cmd.contains("\\dnplayer.exe") || cmd.contains("/dnplayer.exe");
        boolean headless = name.equals("ld9boxheadless.exe") || name.equals("ld9boxheadless")
                || cmd.contains("ld9boxheadless");
        if (!dnplayer && !headless) {
            return false;
        }
        if (dnplayer) {
            // Real dnplayer cmdline often ends as index=4| — require non-digit boundary only.
            Pattern indexToken = Pattern.compile(
                    "(?i)(?:^|[\\s\"'/]|--)index\\s*=\\s*" + Pattern.quote(index) + "(?!\\d)");
            return indexToken.matcher(commandLine).find();
        }
        Pattern leidian = Pattern.compile(
                "(?i)leidian" + Pattern.quote(index) + "(?!\\d)");
        return leidian.matcher(commandLine).find();
    }

    /** True when any live host process still owns this LDPlayer index. */
    public static boolean anyAliveForIndex(String index) {
        return !findPids(index).isEmpty();
    }

    /**
     * Force-destroy every live host process for {@code index}. Returns how many
     * processes were signalled.
     */
    public static int forceKillIndex(String index) {
        Set<Long> pids = findPids(index);
        if (pids.isEmpty()) {
            LOG.info("No LDPlayer host processes left to force-kill for index {}", index);
            return 0;
        }
        int signalled = 0;
        for (long pid : pids) {
            if (forceKillPid(pid, index)) {
                signalled++;
            }
        }
        if (signalled > 0) {
            LOG.warn("OUTAGE marker=LDPLAYER_FORCE_KILL index={} signalled={} pids={}",
                    index, signalled, pids);
            sleepQuietly(1_000L);
        }
        return signalled;
    }

    /**
     * Force-kill one known PID (e.g. bloated {@code Ld9BoxHeadless} sample).
     * Uses {@link ProcessHandle} first, then Windows {@code taskkill} when the
     * handle cannot destroy a VBox zombie.
     */
    public static boolean forceKillPid(long pid, String indexLabel) {
        if (pid <= 0L) {
            return false;
        }
        Optional<ProcessHandle> handle = ProcessHandle.of(pid);
        if (handle.isPresent() && handle.get().isAlive()) {
            try {
                ProcessHandle ph = handle.get();
                if (ph.destroyForcibly()) {
                    LOG.warn("Force-killed LDPlayer host process pid={} index={} via ProcessHandle",
                            pid, indexLabel);
                    ph.descendants().forEach(child -> {
                        try {
                            child.destroyForcibly();
                        } catch (Exception ignored) {
                            // best-effort
                        }
                    });
                    sleepQuietly(500L);
                    if (!ph.isAlive()) {
                        return true;
                    }
                }
            } catch (Exception e) {
                LOG.warn("ProcessHandle destroy failed for pid={} index={}: {}",
                        pid, indexLabel, e.getMessage());
            }
        }
        if (!isWindows()) {
            return false;
        }
        try {
            BoundedProcessRunner.ProcessResult result = BoundedProcessRunner.run(
                    new ProcessBuilder("taskkill.exe", "/F", "/PID", Long.toString(pid), "/T"),
                    Duration.ofSeconds(15));
            boolean gone = ProcessHandle.of(pid).map(h -> !h.isAlive()).orElse(true);
            if (gone || result.exitCode() == 0) {
                LOG.warn("OUTAGE marker=LDPLAYER_TASKKILL pid={} index={} exit={} gone={}",
                        pid, indexLabel, result.exitCode(), gone);
                return true;
            }
            LOG.warn("taskkill did not clear pid={} index={} exit={} out={}",
                    pid, indexLabel, result.exitCode(), abbreviate(result.output()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            LOG.warn("taskkill failed for pid={} index={}: {}", pid, indexLabel, e.getMessage());
        }
        return ProcessHandle.of(pid).map(h -> !h.isAlive()).orElse(true);
    }

    static Set<Long> findPids(String index) {
        Set<Long> found = new LinkedHashSet<>();
        if (index == null || index.isBlank()) {
            return found;
        }
        String trimmed = index.trim();
        try {
            ProcessHandle.allProcesses().forEach(handle -> {
                if (!handle.isAlive()) {
                    return;
                }
                String commandLine = handle.info().commandLine().orElse("");
                if (commandLine.isBlank()) {
                    return;
                }
                if (commandLineOwnsIndex(commandLine, trimmed)) {
                    found.add(handle.pid());
                }
            });
        } catch (Exception e) {
            LOG.warn("LDPlayer host process scan failed for index {}: {}", trimmed, e.getMessage());
        }
        if (found.isEmpty() && isWindows()) {
            found.addAll(findPidsViaWindowsCim(trimmed));
        }
        return found;
    }

    /**
     * CIM fallback when {@link ProcessHandle} omits command lines (common for
     * LDPlayer14 {@code Ld9BoxHeadless} on Windows).
     */
    static Set<Long> findPidsViaWindowsCim(String index) {
        Set<Long> found = new LinkedHashSet<>();
        String script = String.join("\n",
                "$names = @('Ld9BoxHeadless','dnplayer')",
                "Get-CimInstance Win32_Process -ErrorAction SilentlyContinue |",
                "  Where-Object { $names -contains $_.Name.Replace('.exe','') -or $names -contains $_.Name } |",
                "  ForEach-Object {",
                "    $cmd = [string]$_.CommandLine",
                "    if ([string]::IsNullOrWhiteSpace($cmd)) { return }",
                "    Write-Output ($_.ProcessId.ToString() + '|' + $cmd)",
                "  }");
        try {
            String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
            BoundedProcessRunner.ProcessResult result = BoundedProcessRunner.run(
                    new ProcessBuilder(
                            "powershell.exe",
                            "-NoProfile",
                            "-ExecutionPolicy", "Bypass",
                            "-EncodedCommand", encoded),
                    Duration.ofSeconds(20));
            if (result.timedOut()) {
                LOG.warn("LDPlayer CIM process scan timed out for index {}", index);
                return found;
            }
            for (String raw : result.output().split("\\R")) {
                String line = raw.trim();
                if (line.isEmpty()) {
                    continue;
                }
                Matcher m = SAMPLE_LINE.matcher(line);
                if (!m.matches()) {
                    continue;
                }
                String commandLine = m.group(2);
                if (commandLineOwnsIndex(commandLine, index)) {
                    found.add(Long.parseLong(m.group(1)));
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            LOG.warn("LDPlayer CIM process scan failed for index {}: {}", index, e.getMessage());
        }
        return found;
    }

    private static boolean isWindows() {
        String os = System.getProperty("os.name", "");
        return os.toLowerCase(Locale.ROOT).contains("win");
    }

    private static String processName(String commandLineLower) {
        String trimmed = commandLineLower.trim();
        if (trimmed.startsWith("\"")) {
            int end = trimmed.indexOf('"', 1);
            if (end > 1) {
                trimmed = trimmed.substring(1, end);
            }
        } else {
            int space = trimmed.indexOf(' ');
            if (space > 0) {
                trimmed = trimmed.substring(0, space);
            }
        }
        return new File(trimmed).getName();
    }

    private static String abbreviate(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String t = text.replace('\r', ' ').replace('\n', ' ').trim();
        return t.length() <= 160 ? t : t.substring(0, 160) + "...";
    }

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(Math.max(0L, ms));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
