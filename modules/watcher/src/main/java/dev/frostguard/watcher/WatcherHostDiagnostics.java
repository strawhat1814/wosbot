package dev.frostguard.watcher;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Watcher-owned host/app/ADB snapshot. Must not depend on the Frostguard JVM
 * beyond optional localhost HTTP probes.
 */
final class WatcherHostDiagnostics {

    private WatcherHostDiagnostics() {
    }

    record FrostguardProbe(
            boolean processAlive,
            Long pid,
            boolean httpResponsive,
            Long httpLatencyMs,
            String httpDetail,
            Long heartbeatAgeMs,
            Long processUptimeMs) {
    }

    record AdbProbe(
            long processCount,
            List<Long> pids,
            String versionLine,
            boolean versionOk,
            String adbPath) {
    }

    record MemoryProbe(
            long freePhysicalBytes,
            long totalPhysicalBytes,
            Long committedBytes,
            Long commitLimitBytes,
            String pressureLabel) {
    }

    record Snapshot(
            Duration watcherUptime,
            FrostguardProbe frostguard,
            AdbProbe adb,
            MemoryProbe memory,
            long ldPlayerProcessCount,
            String recoveryOwner) {
    }

    static Snapshot capture(
            Instant watcherStartedAt,
            boolean frostguardProcessAlive,
            Long trackedPid,
            int localPort,
            String workspaceId,
            HttpClient httpClient,
            String preferredAdbPath) {
        Instant now = Instant.now();
        Duration uptime = watcherStartedAt == null
                ? Duration.ZERO
                : Duration.between(watcherStartedAt, now);
        if (uptime.isNegative()) {
            uptime = Duration.ZERO;
        }
        FrostguardProbe frostguard = probeFrostguard(
                frostguardProcessAlive, trackedPid, localPort, workspaceId, httpClient);
        AdbProbe adb = probeAdb(preferredAdbPath);
        MemoryProbe memory = probeMemory();
        long ldCount = countLdPlayerProcesses();
        // Ownership protocol not installed yet — report honest placeholder.
        String owner = frostguard.httpResponsive()
                ? "frostguard (normal; no shared lock yet)"
                : "none (watcher emergency path available)";
        return new Snapshot(uptime, frostguard, adb, memory, ldCount, owner);
    }

    static String formatMarkdown(Snapshot snap) {
        StringBuilder sb = new StringBuilder();
        sb.append("🔌 *Watcher ADB / host status*\n");
        sb.append("_Watcher-owned — does not use Frostguard_\n\n");

        sb.append("*Watcher*\n");
        sb.append("• running, uptime `").append(formatDuration(snap.watcherUptime())).append("`\n\n");

        FrostguardProbe fg = snap.frostguard();
        sb.append("*Frostguard*\n");
        sb.append("• process: ").append(fg.processAlive() ? "✅ alive" : "🔴 not running");
        if (fg.pid() != null) {
            sb.append(" PID `").append(fg.pid()).append('`');
        }
        sb.append('\n');
        sb.append("• HTTP `/pid`: ");
        if (fg.httpResponsive()) {
            sb.append("✅ ok");
            if (fg.httpLatencyMs() != null) {
                sb.append(" (`").append(fg.httpLatencyMs()).append(" ms`)");
            }
        } else {
            sb.append("🔴 ").append(escapeTicks(fg.httpDetail()));
        }
        sb.append('\n');
        sb.append("• last heartbeat: ");
        if (fg.heartbeatAgeMs() != null) {
            sb.append('`').append(formatAge(fg.heartbeatAgeMs())).append('`');
        } else {
            sb.append("`unavailable`");
        }
        if (fg.processUptimeMs() != null) {
            sb.append("\n• process uptime: `").append(formatAge(fg.processUptimeMs())).append('`');
        }
        sb.append("\n\n");

        AdbProbe adb = snap.adb();
        sb.append("*ADB*\n");
        sb.append("• processes: `").append(adb.processCount()).append('`');
        if (!adb.pids().isEmpty()) {
            sb.append(" PIDs `").append(adb.pids().stream()
                    .map(String::valueOf).collect(Collectors.joining(", "))).append('`');
        }
        sb.append('\n');
        sb.append("• version: ");
        if (adb.versionOk()) {
            sb.append('`').append(escapeTicks(adb.versionLine())).append('`');
        } else {
            sb.append("⚠️ `").append(escapeTicks(adb.versionLine())).append('`');
        }
        if (adb.adbPath() != null && !adb.adbPath().isBlank()) {
            sb.append("\n• path: `").append(escapeTicks(shortPath(adb.adbPath()))).append('`');
        }
        sb.append("\n\n");

        MemoryProbe mem = snap.memory();
        sb.append("*Windows memory*\n");
        sb.append("• physical free/total: `")
                .append(formatGiB(mem.freePhysicalBytes())).append(" / ")
                .append(formatGiB(mem.totalPhysicalBytes())).append(" GiB`\n");
        if (mem.committedBytes() != null && mem.commitLimitBytes() != null
                && mem.commitLimitBytes() > 0) {
            double pct = 100.0 * mem.committedBytes() / mem.commitLimitBytes();
            sb.append("• commit: `")
                    .append(formatGiB(mem.committedBytes())).append(" / ")
                    .append(formatGiB(mem.commitLimitBytes())).append(" GiB` (`")
                    .append(String.format(Locale.ROOT, "%.0f", pct))
                    .append("%`)\n");
        } else {
            sb.append("• commit: `unavailable`\n");
        }
        sb.append("• pressure: `").append(escapeTicks(mem.pressureLabel())).append("`\n\n");

        sb.append("*LDPlayer*\n");
        sb.append("• `dnplayer`/`Ld9BoxHeadless` processes: `")
                .append(snap.ldPlayerProcessCount()).append("`\n\n");

        sb.append("*Recovery*\n");
        sb.append("• owner: `").append(escapeTicks(snap.recoveryOwner())).append("`\n");
        return sb.toString().trim();
    }

    static FrostguardProbe probeFrostguard(
            boolean processAlive,
            Long trackedPid,
            int localPort,
            String workspaceId,
            HttpClient httpClient) {
        long start = System.nanoTime();
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + localPort + "/pid"))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            long latencyMs = (System.nanoTime() - start) / 1_000_000L;
            if (response.statusCode() != 200) {
                return new FrostguardProbe(processAlive, trackedPid, false, latencyMs,
                        "HTTP " + response.statusCode(), null, null);
            }
            // Avoid hard dependency on Jackson here — cheap parse for pid.
            Long httpPid = extractJsonLong(response.body(), "pid");
            String remoteWorkspace = extractJsonString(response.body(), "workspaceId");
            if (workspaceId != null && remoteWorkspace != null
                    && !workspaceId.equals(remoteWorkspace)) {
                return new FrostguardProbe(processAlive, trackedPid, false, latencyMs,
                        "workspace mismatch", null, null);
            }
            Long pid = httpPid != null ? httpPid : trackedPid;
            Long heartbeatEpochMs = extractJsonLong(response.body(), "heartbeatEpochMs");
            Long startedAtEpochMs = extractJsonLong(response.body(), "startedAtEpochMs");
            long nowMs = System.currentTimeMillis();
            Long heartbeatAgeMs = heartbeatEpochMs == null ? null : Math.max(0L, nowMs - heartbeatEpochMs);
            Long processUptimeMs = startedAtEpochMs == null ? null : Math.max(0L, nowMs - startedAtEpochMs);
            return new FrostguardProbe(true, pid, true, latencyMs, "ok", heartbeatAgeMs, processUptimeMs);
        } catch (Exception e) {
            return new FrostguardProbe(processAlive, trackedPid, false, null,
                    e.getClass().getSimpleName() + ": " + String.valueOf(e.getMessage()),
                    null, null);
        }
    }

    static AdbProbe probeAdb(String preferredAdbPath) {
        List<Long> pids = new ArrayList<>();
        String pathFromProcess = null;
        try {
            for (ProcessHandle handle : ProcessHandle.allProcesses().toList()) {
                if (!handle.isAlive()) {
                    continue;
                }
                String cmd = handle.info().command().orElse("").toLowerCase(Locale.ROOT);
                String name = new File(cmd).getName();
                if (!name.equals("adb.exe") && !name.equals("adb")) {
                    continue;
                }
                pids.add(handle.pid());
                if (pathFromProcess == null && !cmd.isBlank()) {
                    pathFromProcess = handle.info().command().orElse(null);
                }
            }
        } catch (Exception ignored) {
            // keep empty
        }
        String adbPath = firstExisting(
                preferredAdbPath,
                pathFromProcess,
                "C:\\LDPlayer\\LDPlayer14\\adb.exe",
                "C:\\LDPlayer\\LDPlayer9\\adb.exe");
        String versionLine = "adbPathMissing";
        boolean versionOk = false;
        if (adbPath != null) {
            try {
                ProcessBuilder pb = new ProcessBuilder(adbPath, "version");
                pb.directory(new File(adbPath).getParentFile());
                pb.redirectErrorStream(true);
                Process p = pb.start();
                boolean finished = p.waitFor(5, TimeUnit.SECONDS);
                if (!finished) {
                    p.destroyForcibly();
                    versionLine = "version timed out";
                } else {
                    String output;
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                        output = reader.lines().collect(Collectors.joining("\n")).trim();
                    }
                    versionOk = p.exitValue() == 0;
                    versionLine = versionOk ? firstLine(output) : ("exit=" + p.exitValue()
                            + " out=" + abbreviate(output));
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                versionLine = "interrupted";
            } catch (Exception e) {
                versionLine = e.getClass().getSimpleName() + ":" + e.getMessage();
            }
        }
        return new AdbProbe(pids.size(), List.copyOf(pids), versionLine, versionOk,
                adbPath == null ? "" : adbPath);
    }

    static MemoryProbe probeMemory() {
        long free = -1L;
        long total = -1L;
        try {
            com.sun.management.OperatingSystemMXBean os =
                    (com.sun.management.OperatingSystemMXBean)
                            ManagementFactory.getOperatingSystemMXBean();
            free = os.getFreeMemorySize();
            total = os.getTotalMemorySize();
        } catch (Exception e) {
            try {
                Runtime rt = Runtime.getRuntime();
                // Heap only — last resort.
                free = rt.freeMemory();
                total = rt.totalMemory();
            } catch (Exception ignored) {
                // leave -1
            }
        }
        Long committed = null;
        Long commitLimit = null;
        try {
            Optional<long[]> commit = readCommitCounters();
            if (commit.isPresent()) {
                committed = commit.get()[0];
                commitLimit = commit.get()[1];
            }
        } catch (Exception ignored) {
            // optional
        }
        String pressure = classifyPressure(free, total, committed, commitLimit);
        return new MemoryProbe(Math.max(0L, free), Math.max(0L, total), committed, commitLimit, pressure);
    }

    /** Package-visible for tests. */
    static String classifyPressure(
            long freePhysical,
            long totalPhysical,
            Long committed,
            Long commitLimit) {
        if (committed != null && commitLimit != null && commitLimit > 0) {
            double pct = 100.0 * committed / commitLimit;
            if (pct >= 95.0) {
                return "HOST_UNHEALTHY (~" + Math.round(pct) + "% commit)";
            }
            if (pct >= 85.0) {
                return "PRESSURE (~" + Math.round(pct) + "% commit)";
            }
            return "NORMAL (~" + Math.round(pct) + "% commit)";
        }
        if (totalPhysical > 0) {
            double freePct = 100.0 * freePhysical / totalPhysical;
            if (freePct <= 5.0) {
                return "HOST_UNHEALTHY (physical free ~" + Math.round(freePct) + "%)";
            }
            if (freePct <= 15.0) {
                return "PRESSURE (physical free ~" + Math.round(freePct) + "%)";
            }
            return "NORMAL (physical free ~" + Math.round(freePct) + "%)";
        }
        return "UNKNOWN";
    }

    static long countLdPlayerProcesses() {
        long count = 0L;
        try {
            for (ProcessHandle handle : ProcessHandle.allProcesses().toList()) {
                if (!handle.isAlive()) {
                    continue;
                }
                String cmd = handle.info().command().orElse("").toLowerCase(Locale.ROOT);
                String name = new File(cmd).getName();
                if (name.equals("dnplayer.exe") || name.equals("dnplayer")
                        || name.equals("ld9boxheadless.exe") || name.equals("ld9boxheadless")) {
                    count++;
                }
            }
        } catch (Exception ignored) {
            return 0L;
        }
        return count;
    }

    private static Optional<long[]> readCommitCounters() {
        // Prefer Performance Counter CIM class when present.
        String script = String.join(" ",
                "$m = Get-CimInstance Win32_PerfFormattedData_PerfOS_Memory -ErrorAction SilentlyContinue;",
                "if ($null -ne $m -and $m.CommitLimit -gt 0) {",
                "  Write-Output ($m.CommittedBytes.ToString() + '|' + $m.CommitLimit.ToString());",
                "  exit 0",
                "}",
                "$raw = Get-CimInstance Win32_PerfRawData_PerfOS_Memory -ErrorAction SilentlyContinue;",
                "if ($null -ne $raw -and $raw.CommitLimit -gt 0) {",
                "  Write-Output ($raw.CommittedBytes.ToString() + '|' + $raw.CommitLimit.ToString());",
                "  exit 0",
                "}",
                "exit 1");
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", script);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            boolean finished = p.waitFor(8, TimeUnit.SECONDS);
            if (!finished) {
                p.destroyForcibly();
                return Optional.empty();
            }
            String out;
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                out = reader.lines().map(String::trim).filter(s -> !s.isEmpty()).findFirst().orElse("");
            }
            if (p.exitValue() != 0 || out.isBlank() || !out.contains("|")) {
                return Optional.empty();
            }
            String[] parts = out.split("\\|", 2);
            long committed = Long.parseLong(parts[0].trim());
            long limit = Long.parseLong(parts[1].trim());
            if (committed < 0 || limit <= 0) {
                return Optional.empty();
            }
            return Optional.of(new long[]{committed, limit});
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private static String firstExisting(String... candidates) {
        for (String c : candidates) {
            if (c == null || c.isBlank()) {
                continue;
            }
            File f = new File(c);
            if (f.isFile()) {
                return f.getAbsolutePath();
            }
        }
        return null;
    }

    private static String firstLine(String text) {
        if (text == null || text.isBlank()) {
            return "(empty)";
        }
        int nl = text.indexOf('\n');
        return abbreviate(nl < 0 ? text.trim() : text.substring(0, nl).trim());
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 120 ? text : text.substring(0, 120) + "...";
    }

    private static String escapeTicks(String text) {
        if (text == null) {
            return "";
        }
        return text.replace('`', '\'');
    }

    private static String shortPath(String path) {
        if (path == null) {
            return "";
        }
        return path.length() <= 64 ? path : "…" + path.substring(path.length() - 63);
    }

    private static String formatGiB(long bytes) {
        return String.format(Locale.ROOT, "%.1f", bytes / (1024.0 * 1024.0 * 1024.0));
    }

    static String formatDuration(Duration d) {
        if (d == null || d.isZero() || d.isNegative()) {
            return "0s";
        }
        return formatAge(d.toMillis());
    }

    static String formatAge(long millis) {
        if (millis < 0L) {
            millis = 0L;
        }
        long seconds = millis / 1000L;
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long secs = seconds % 60;
        if (hours > 0) {
            return hours + "h " + minutes + "m";
        }
        if (minutes > 0) {
            return minutes + "m " + secs + "s";
        }
        if (seconds == 0L && millis > 0L) {
            return "<1s";
        }
        return secs + "s";
    }

    private static Long extractJsonLong(String json, String field) {
        if (json == null) {
            return null;
        }
        String key = "\"" + field + "\"";
        int idx = json.indexOf(key);
        if (idx < 0) {
            return null;
        }
        int colon = json.indexOf(':', idx + key.length());
        if (colon < 0) {
            return null;
        }
        int i = colon + 1;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) {
            i++;
        }
        int j = i;
        while (j < json.length() && (Character.isDigit(json.charAt(j)))) {
            j++;
        }
        if (j == i) {
            return null;
        }
        try {
            return Long.parseLong(json.substring(i, j));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String extractJsonString(String json, String field) {
        if (json == null) {
            return null;
        }
        String key = "\"" + field + "\"";
        int idx = json.indexOf(key);
        if (idx < 0) {
            return null;
        }
        int colon = json.indexOf(':', idx + key.length());
        if (colon < 0) {
            return null;
        }
        int q1 = json.indexOf('"', colon + 1);
        if (q1 < 0) {
            return null;
        }
        int q2 = json.indexOf('"', q1 + 1);
        if (q2 < 0) {
            return null;
        }
        return json.substring(q1 + 1, q2);
    }
}
