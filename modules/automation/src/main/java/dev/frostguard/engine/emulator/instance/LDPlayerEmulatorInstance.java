package dev.frostguard.engine.emulator.instance;

import dev.frostguard.engine.emulator.EmulatorInstance;
import dev.frostguard.engine.emulator.LdPlayerHostProcessKiller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

// Drives LDPlayer via its ldconsole.exe CLI.  ADB port = 5555 + (index * 2).
public class LDPlayerEmulatorInstance extends EmulatorInstance {

    private static final Logger LOG = LoggerFactory.getLogger(LDPlayerEmulatorInstance.class);
    private static final int CMD_TIMEOUT = 30;
    /** Soft quit / force-kill verify window before escalate continues to launch. */
    private static final Duration CLOSE_VERIFY_TIMEOUT = Duration.ofSeconds(10);

    public LDPlayerEmulatorInstance(String path) { super(path); }

    @Override protected String getDeviceSerial(String id) {
        return "127.0.0.1:" + (5555 + Integer.parseInt(id) * 2);
    }

    @Override public void launchEmulator(String id) {
        exec("launch", "--index", id);
        LOG.info("LDPlayer {} boot requested", id);
    }

    /**
     * Soft {@code ldconsole quit}, retry once, then force-kill {@code dnplayer}
     * / {@code Ld9BoxHeadless} for this index when zombies remain. Used by normal
     * close and by ADB escalate {@code /emureboot}.
     */
    @Override public void closeEmulator(String id) {
        exec("quit", "--index", id);
        LOG.info("LDPlayer {} shutdown requested", id);
        if (awaitFullyStopped(id, CLOSE_VERIFY_TIMEOUT)) {
            return;
        }
        LOG.warn("LDPlayer {} still alive after quit; retrying soft quit", id);
        exec("quit", "--index", id);
        if (awaitFullyStopped(id, CLOSE_VERIFY_TIMEOUT)) {
            return;
        }
        LOG.warn("LDPlayer {} remained after quit retry; force-killing host process tree", id);
        LdPlayerHostProcessKiller.forceKillIndex(id);
        if (!awaitFullyStopped(id, CLOSE_VERIFY_TIMEOUT)) {
            LOG.error("LDPlayer {} still has host processes after force kill", id);
        }
    }

    // Prefer ldconsole runapp over ADB monkey so the game reaches the foreground
    // reliably on cold LDPlayer starts.
    @Override public void launchApp(String id, String pkg) {
        exec("runapp", "--index", id, "--packagename", pkg);
        LOG.info("LDPlayer runapp {} on index {}", pkg, id);
    }

    @Override public boolean isRunning(String id) {
        try {
            Process p = pb("isrunning", "--index", id).start();
            String line;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                line = r.readLine();
            }
            if (!p.waitFor(CMD_TIMEOUT, TimeUnit.SECONDS)) { p.destroyForcibly(); return false; }
            return line != null && "running".equalsIgnoreCase(line.trim());
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
          catch (IOException e)          { LOG.error("LDPlayer status check failed for {}", id, e); }
        return false;
    }

    /**
     * Stopped when ldconsole reports not-running <em>and</em> no host process
     * still owns this index (covers soft-quit zombies that lie about state).
     */
    boolean awaitFullyStopped(String id, Duration timeout) {
        long deadline = System.currentTimeMillis() + Math.max(1L, timeout.toMillis());
        while (System.currentTimeMillis() < deadline) {
            if (isFullyStopped(id)) {
                return true;
            }
            try {
                Thread.sleep(500L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return isFullyStopped(id);
            }
        }
        return isFullyStopped(id);
    }

    private boolean isFullyStopped(String id) {
        boolean cliRunning = false;
        try {
            cliRunning = isRunning(id);
        } catch (Exception e) {
            LOG.debug("LDPlayer isrunning probe failed for {}: {}", id, e.getMessage());
        }
        return !cliRunning && !LdPlayerHostProcessKiller.anyAliveForIndex(id);
    }

    private void exec(String... args) {
        try {
            String[] cmd = new String[args.length + 1];
            cmd[0] = cli();
            System.arraycopy(args, 0, cmd, 1, args.length);
            Process p = new ProcessBuilder(cmd).directory(new File(consolePath)).start();
            if (!p.waitFor(CMD_TIMEOUT, TimeUnit.SECONDS)) p.destroyForcibly();
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
          catch (IOException e)          { LOG.error("LDPlayer CLI error: {}", String.join(" ", args), e); }
    }

    private ProcessBuilder pb(String... args) {
        String[] cmd = new String[args.length + 1];
        cmd[0] = cli();
        System.arraycopy(args, 0, cmd, 1, args.length);
        return new ProcessBuilder(cmd).directory(new File(consolePath));
    }

    private String cli() { return Paths.get(consolePath, "ldconsole.exe").toString(); }
}
