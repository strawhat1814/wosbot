package dev.frostguard.engine.emulator;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Force-kills host processes that belong to one LDPlayer slot when soft
 * {@code ldconsole quit} leaves zombies. Matches {@code dnplayer.exe index=N}
 * and {@code Ld9BoxHeadless.exe ... leidianN}. Uses {@link ProcessHandle} so
 * recovery does not depend on spawning PowerShell under commit pressure.
 */
public final class LdPlayerHostProcessKiller {

    private static final Logger LOG = LoggerFactory.getLogger(LdPlayerHostProcessKiller.class);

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
        return !findHandles(index).isEmpty();
    }

    /**
     * Force-destroy every live host process for {@code index}. Returns how many
     * processes were signalled.
     */
    public static int forceKillIndex(String index) {
        List<ProcessHandle> victims = findHandles(index);
        if (victims.isEmpty()) {
            LOG.info("No LDPlayer host processes left to force-kill for index {}", index);
            return 0;
        }
        int signalled = 0;
        for (ProcessHandle handle : victims) {
            if (forceKillHandle(handle, index)) {
                signalled++;
            }
            // Also tear down children so a headless child cannot outlive dnplayer.
            try {
                handle.descendants().forEach(child -> forceKillHandle(child, index));
            } catch (Exception e) {
                LOG.debug("Could not enumerate descendants for LDPlayer index {}: {}",
                        index, e.getMessage());
            }
        }
        if (signalled > 0) {
            LOG.warn("OUTAGE marker=LDPLAYER_FORCE_KILL index={} signalled={}", index, signalled);
            sleepQuietly(1_000L);
        }
        return signalled;
    }

    private static List<ProcessHandle> findHandles(String index) {
        List<ProcessHandle> found = new ArrayList<>();
        if (index == null || index.isBlank()) {
            return found;
        }
        try {
            ProcessHandle.allProcesses().forEach(handle -> {
                if (!handle.isAlive()) {
                    return;
                }
                String commandLine = handle.info().commandLine().orElse("");
                if (commandLine.isBlank()) {
                    // Fallback: some JVMs omit args; path-only cannot prove index ownership.
                    return;
                }
                if (commandLineOwnsIndex(commandLine, index.trim())) {
                    found.add(handle);
                }
            });
        } catch (Exception e) {
            LOG.warn("LDPlayer host process scan failed for index {}: {}", index, e.getMessage());
        }
        return found;
    }

    private static boolean forceKillHandle(ProcessHandle handle, String index) {
        if (handle == null || !handle.isAlive()) {
            return false;
        }
        try {
            if (handle.destroyForcibly()) {
                String cmd = handle.info().command().orElse("?");
                LOG.warn("Force-killed LDPlayer host process pid={} index={} cmd={}",
                        handle.pid(), index, new File(cmd).getName());
                return true;
            }
        } catch (Exception e) {
            LOG.warn("Force-kill LDPlayer pid={} index={} failed: {}",
                    handle.pid(), index, e.getMessage());
        }
        return false;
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

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(Math.max(0L, ms));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
