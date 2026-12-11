package dev.frostguard.engine.emulator;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Detects LDPlayer {@code Ld9BoxHeadless} VMs whose private working set has
 * ballooned far past the configured RAM (common overnight leak) and selects
 * one emulator index to quit/launch. Mapping uses {@code --comment leidianN}
 * on the process command line.
 */
public final class LdPlayerVmMemoryGuard {

    private static final Logger LOG = LoggerFactory.getLogger(LdPlayerVmMemoryGuard.class);

    static final long DEFAULT_LIMIT_BYTES = 20L * 1024 * 1024 * 1024;
    static final long DEFAULT_CHECK_INTERVAL_MS = 120_000L;
    static final long DEFAULT_COOLDOWN_MS = 45L * 60_000L;
    /** Extra divisor shares for OS / ADB / Frostguard (and spare headroom). */
    public static final int DEFAULT_RESERVE_SHARES = 2;
    /** Slow-host floor — stay above typical LDPlayer ~6 GB setting. */
    public static final long DEFAULT_AUTO_FLOOR_BYTES = 8L * 1024 * 1024 * 1024;
    /**
     * Fast-host ceiling — trip before multi-slot commit cliffs, but stay above the
     * normal long-run LDPlayer private working set (~15–18 GB on this game). A 15 GB
     * ceiling caused near-hourly quit/launch thrash on whale hosts; 32 GB still fires
     * well before the 40–50+ GB leak cliffs while matching fair-share on a ~192 GB
     * commit budget with four active emulators.
     */
    public static final long DEFAULT_AUTO_CEILING_BYTES = 32L * 1024 * 1024 * 1024;
    private static final long GB = 1024L * 1024L * 1024L;

    private static final Pattern LEIDIAN_INDEX = Pattern.compile(
            "(?i)--comment\\s+leidian(\\d+)\\b|\\bleidian(\\d+)\\b");
    private static final Pattern SAMPLE_LINE = Pattern.compile(
            "^(\\d+)\\|(\\d+)\\|(\\d+)\\s*$");

    private final Map<String, Long> cooldownUntilMsByIndex = new ConcurrentHashMap<>();
    private final Supplier<List<VmSample>> sampleSource;
    /** {@code -1} means never checked — first call should run immediately. */
    private volatile long lastCheckMs = -1L;
    private volatile long checkIntervalMs = DEFAULT_CHECK_INTERVAL_MS;
    private volatile long cooldownMs = DEFAULT_COOLDOWN_MS;
    private volatile long limitBytes = DEFAULT_LIMIT_BYTES;

    public LdPlayerVmMemoryGuard() {
        this(LdPlayerVmMemoryGuard::scanHostLdPlayerVms);
    }

    /** Test hook with a fixed sample supplier. */
    LdPlayerVmMemoryGuard(Supplier<List<VmSample>> sampleSource) {
        this.sampleSource = sampleSource == null
                ? List::of
                : sampleSource;
    }

    public void configure(long limitBytes, long checkIntervalMs, long cooldownMs) {
        this.limitBytes = Math.max(1L, limitBytes);
        this.checkIntervalMs = Math.max(15_000L, checkIntervalMs);
        this.cooldownMs = Math.max(60_000L, cooldownMs);
    }

    public long limitBytes() {
        return limitBytes;
    }

    /**
     * Portable auto limit: {@code clamp(floor, host / (active + reserve), ceiling)}.
     * Fair-share scales down on small commit budgets; the ceiling keeps whale hosts
     * from waiting until extreme per-slot leaks; the floor avoids restart-thrash near
     * the normal LDPlayer ~6 GB setting on slow PCs.
     */
    public static long autoPrivateLimitBytes(long hostBytes, int activeEmuCount) {
        return autoPrivateLimitBytes(
                hostBytes,
                activeEmuCount,
                DEFAULT_RESERVE_SHARES,
                DEFAULT_AUTO_FLOOR_BYTES,
                DEFAULT_AUTO_CEILING_BYTES);
    }

    public static long autoPrivateLimitBytes(
            long hostBytes,
            int activeEmuCount,
            int reserveShares,
            long floorBytes,
            long ceilingBytes) {
        long fair = fairShareLimitBytes(hostBytes, activeEmuCount, reserveShares);
        long floor = Math.max(GB, floorBytes);
        long ceiling = Math.max(floor, ceilingBytes);
        return Math.min(ceiling, Math.max(floor, fair));
    }

    /**
     * Raw fair-share: {@code hostBytes / (activeEmuCount + reserveShares)}.
     * {@code reserveShares} defaults to 2 (OS/ADB share + extra headroom).
     */
    public static long fairShareLimitBytes(long hostBytes, int activeEmuCount) {
        return fairShareLimitBytes(hostBytes, activeEmuCount, DEFAULT_RESERVE_SHARES);
    }

    public static long fairShareLimitBytes(long hostBytes, int activeEmuCount, int reserveShares) {
        long host = Math.max(GB, hostBytes);
        int active = Math.max(0, activeEmuCount);
        int reserve = Math.max(1, reserveShares);
        return Math.max(GB, host / (active + (long) reserve));
    }

    /**
     * Prefer Windows commit limit (CreateProcess 1455 domain). Fall back to
     * physical RAM total when commit counters are unavailable.
     */
    public static long preferredHostBudgetBytes() {
        Optional<Long> commitLimit = readWindowsCommitLimitBytes();
        if (commitLimit.isPresent() && commitLimit.get() > 0L) {
            return commitLimit.get();
        }
        return readPhysicalTotalBytes();
    }

    public static Optional<Long> readWindowsCommitLimitBytes() {
        if (!isWindows()) {
            return Optional.empty();
        }
        String script = String.join(" ",
                "$m = Get-CimInstance Win32_PerfFormattedData_PerfOS_Memory -ErrorAction SilentlyContinue;",
                "if ($null -ne $m -and $m.CommitLimit -gt 0) { Write-Output $m.CommitLimit; exit 0 }",
                "$raw = Get-CimInstance Win32_PerfRawData_PerfOS_Memory -ErrorAction SilentlyContinue;",
                "if ($null -ne $raw -and $raw.CommitLimit -gt 0) { Write-Output $raw.CommitLimit; exit 0 }",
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
            if (p.exitValue() != 0 || out.isBlank()) {
                return Optional.empty();
            }
            long limit = Long.parseLong(out.trim());
            return limit > 0L ? Optional.of(limit) : Optional.empty();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    static long readPhysicalTotalBytes() {
        try {
            com.sun.management.OperatingSystemMXBean os =
                    (com.sun.management.OperatingSystemMXBean)
                            ManagementFactory.getOperatingSystemMXBean();
            long total = os.getTotalMemorySize();
            if (total > 0L) {
                return total;
            }
        } catch (Exception ignored) {
            // fall through
        }
        return 32L * GB;
    }

    public boolean shouldCheckNow(long nowMs) {
        if (lastCheckMs < 0L) {
            return true;
        }
        return nowMs - lastCheckMs >= checkIntervalMs;
    }

    /**
     * Among {@code watchedIndexes}, return the fattest VM over the private-byte
     * limit that is not in cooldown. At most one index so restarts stay staggered.
     */
    public Optional<VmSample> selectRestart(Collection<String> watchedIndexes, long nowMs) {
        lastCheckMs = nowMs;
        if (watchedIndexes == null || watchedIndexes.isEmpty()) {
            return Optional.empty();
        }
        List<VmSample> samples;
        try {
            samples = sampleSource.get();
        } catch (Exception e) {
            LOG.warn("LDPlayer VM memory scan failed: {}", e.getMessage());
            return Optional.empty();
        }
        if (samples == null || samples.isEmpty()) {
            return Optional.empty();
        }

        Optional<VmSample> chosen = samples.stream()
                .filter(s -> watchedIndexes.contains(s.index()))
                .filter(s -> s.privateBytes() >= limitBytes)
                .filter(s -> !coolingDown(s.index(), nowMs))
                .max(Comparator.comparingLong(VmSample::privateBytes));
        chosen.ifPresent(s -> LOG.warn(
                "OUTAGE marker=LDPLAYER_VM_BLOATED index={} privateGb={} limitGb={} pid={}",
                s.index(),
                String.format(Locale.ROOT, "%.1f", s.privateBytes() / (1024.0 * 1024.0 * 1024.0)),
                String.format(Locale.ROOT, "%.1f", limitBytes / (1024.0 * 1024.0 * 1024.0)),
                s.pid()));
        return chosen;
    }

    public void markRestarted(String index, long nowMs) {
        if (index == null || index.isBlank()) {
            return;
        }
        cooldownUntilMsByIndex.put(index.trim(), nowMs + cooldownMs);
    }

    boolean coolingDown(String index, long nowMs) {
        Long until = cooldownUntilMsByIndex.get(index);
        return until != null && nowMs < until;
    }

    /**
     * Parse scanner lines {@code index|privateBytes|pid}. Package-visible for tests.
     */
    static List<VmSample> parseSampleLines(String output) {
        List<VmSample> out = new ArrayList<>();
        if (output == null || output.isBlank()) {
            return out;
        }
        for (String raw : output.split("\\R")) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            Matcher m = SAMPLE_LINE.matcher(line);
            if (!m.matches()) {
                continue;
            }
            out.add(new VmSample(m.group(1), Long.parseLong(m.group(2)), Long.parseLong(m.group(3))));
        }
        return out;
    }

    static Optional<String> parseLeidianIndex(String commandLine) {
        if (commandLine == null || commandLine.isBlank()) {
            return Optional.empty();
        }
        Matcher m = LEIDIAN_INDEX.matcher(commandLine);
        if (!m.find()) {
            return Optional.empty();
        }
        String a = m.group(1);
        String b = m.group(2);
        return Optional.of(a != null ? a : b);
    }

    private static List<VmSample> scanHostLdPlayerVms() {
        if (!isWindows()) {
            return List.of();
        }
        // Use -EncodedCommand so nested CIM/filter quotes cannot be stripped by the
        // process command line. The old -Filter "Name='…'" form returned zero rows
        // in practice, so bloated VMs never tripped the guard.
        String script = String.join("\n",
                "Get-Process -Name 'Ld9BoxHeadless' -ErrorAction SilentlyContinue | ForEach-Object {",
                "  $id = $_.Id",
                "  $private = [int64]$_.PrivateMemorySize64",
                "  $cim = Get-CimInstance Win32_Process -Filter (\"ProcessId=$id\") -ErrorAction SilentlyContinue",
                "  if ($null -eq $cim) { return }",
                "  $m = [regex]::Match([string]$cim.CommandLine, 'leidian(\\d+)')",
                "  if (-not $m.Success) { return }",
                "  Write-Output ($m.Groups[1].Value + '|' + $private + '|' + $id)",
                "}");
        String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        try {
            BoundedProcessRunner.ProcessResult result = BoundedProcessRunner.run(
                    new ProcessBuilder(
                            "powershell.exe",
                            "-NoProfile",
                            "-ExecutionPolicy", "Bypass",
                            "-EncodedCommand", encoded),
                    Duration.ofSeconds(20));
            if (result.timedOut()) {
                LOG.warn("LDPlayer VM memory scan timed out");
                return List.of();
            }
            List<VmSample> samples = parseSampleLines(result.output());
            if (samples.isEmpty() && result.exitCode() != 0) {
                LOG.warn("LDPlayer VM memory scan empty exit={} out={}",
                        result.exitCode(), abbreviate(result.output()));
            }
            return samples;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return List.of();
        } catch (Exception e) {
            LOG.warn("LDPlayer VM memory scan error: {}", e.getMessage());
            return List.of();
        }
    }

    private static String abbreviate(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String t = text.replace('\r', ' ').replace('\n', ' ').trim();
        return t.length() <= 160 ? t : t.substring(0, 160) + "...";
    }

    private static boolean isWindows() {
        String os = System.getProperty("os.name", "");
        return os.toLowerCase(Locale.ROOT).contains("win");
    }

    public record VmSample(String index, long privateBytes, long pid) {
        public double privateGb() {
            return privateBytes / (1024.0 * 1024.0 * 1024.0);
        }
    }
}
