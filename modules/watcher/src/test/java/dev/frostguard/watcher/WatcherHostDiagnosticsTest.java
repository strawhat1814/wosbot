package dev.frostguard.watcher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

class WatcherHostDiagnosticsTest {

    @Test
    void classifyPressureUsesCommitRatioWhenAvailable() {
        assertEquals("NORMAL (~50% commit)",
                WatcherHostDiagnostics.classifyPressure(8L << 30, 16L << 30, 50L, 100L));
        assertEquals("PRESSURE (~90% commit)",
                WatcherHostDiagnostics.classifyPressure(8L << 30, 16L << 30, 90L, 100L));
        assertEquals("HOST_UNHEALTHY (~96% commit)",
                WatcherHostDiagnostics.classifyPressure(8L << 30, 16L << 30, 96L, 100L));
    }

    @Test
    void classifyPressureFallsBackToPhysicalFree() {
        assertEquals("NORMAL (physical free ~50%)",
                WatcherHostDiagnostics.classifyPressure(8L << 30, 16L << 30, null, null));
        assertEquals("PRESSURE (physical free ~10%)",
                WatcherHostDiagnostics.classifyPressure(1L << 30, 10L << 30, null, null));
        assertEquals("HOST_UNHEALTHY (physical free ~4%)",
                WatcherHostDiagnostics.classifyPressure(400L << 20, 10L << 30, null, null));
    }

    @Test
    void formatMarkdownIncludesWatcherOwnedSections() {
        WatcherHostDiagnostics.Snapshot snap = new WatcherHostDiagnostics.Snapshot(
                Duration.ofMinutes(95),
                new WatcherHostDiagnostics.FrostguardProbe(
                        true, 4242L, true, 12L, "ok", 250L, 3_600_000L),
                new WatcherHostDiagnostics.AdbProbe(
                        1L, List.of(111L), "Android Debug Bridge version 1.0.41", true,
                        "C:\\LDPlayer\\LDPlayer9\\adb.exe"),
                new WatcherHostDiagnostics.MemoryProbe(
                        12L << 30, 32L << 30, 80L << 30, 192L << 30, "NORMAL (~42% commit)"),
                3L,
                "none (watcher emergency path available)");

        String text = WatcherHostDiagnostics.formatMarkdown(snap);
        assertTrue(text.contains("Watcher-owned — does not use Frostguard"));
        assertTrue(text.contains("uptime `1h 35m`"));
        assertTrue(text.contains("PID `4242`"));
        assertTrue(text.contains("last heartbeat: `<1s`"));
        assertTrue(text.contains("process uptime: `1h 0m`"));
        assertTrue(text.contains("processes: `1`"));
        assertTrue(text.contains("PIDs `111`"));
        assertTrue(text.contains("dnplayer"));
        assertTrue(text.contains("owner: `none (watcher emergency path available)`"));
        assertFalse(text.contains("/command"));
    }

    @Test
    void formatAgeHandlesSubSecondAndHours() {
        assertEquals("<1s", WatcherHostDiagnostics.formatAge(250L));
        assertEquals("0s", WatcherHostDiagnostics.formatAge(0L));
        assertEquals("2h 3m", WatcherHostDiagnostics.formatAge((2 * 3600 + 3 * 60) * 1000L));
    }
}
