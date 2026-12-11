# ADB outage tracking

## Grep markers (frostguard.log)

| Marker | Meaning |
|---|---|
| `OUTAGE marker=ADB_CIRCUIT_OPEN` | Coordinated recovery started; includes host ADB process/version snapshot |
| `OUTAGE marker=ADB_RECOVERY_OK` | Fleet pass found at least one healthy device (may still be partial) |
| `OUTAGE marker=ADB_PARTIAL_FOLLOWUP` | Failed-index-only quit+launch round started |
| `OUTAGE marker=ADB_PARTIAL_FOLLOWUP_OK` | Failed-index follow-up healed the remaining ❌ devices |
| `OUTAGE marker=ADB_PARTIAL_FOLLOWUP_EXHAUSTED` | Follow-up budget used; some indexes still unhealthy; quiet begins |
| `OUTAGE marker=ADB_RECOVERY_FAILED` | Recovery failed; `causeClass=HOST_ADB_DEAD` or `DEVICES_UNREACHABLE` |
| `OUTAGE marker=ADB_HOST_SUSPENDED` | Host `adb.exe` still dead after bounded kill-server attempts; queues stay paused; kill-server loops stopped; Telegram alert sent once |
| `OUTAGE marker=LDPLAYER_FORCE_KILL` | Soft `ldconsole quit` left zombies; force-killed that index’s `dnplayer` / `Ld9BoxHeadless` tree |

## Coordinated recovery behavior

`/adbreboot` and automatic breaker recovery:

1. Pause queues / suppress captures.
2. `adb kill-server`, then **force-kill** remaining host `adb.exe` processes.
3. Recreate the single ddmlib bridge.
4. Probe each enabled emulator; on ❌ quit+launch that LDPlayer index and poll ADB up to ~60s (staggered).
5. Resume when **any** device is healthy so working profiles are not paused forever.
6. If still **partial**, run up to **3 failed-index-only** follow-up rounds (backoff ~75s, no host `kill-server` when ADB still looks healthy). Telegram reports heal or exhaust.
7. Each LDPlayer quit used by escalate / `/emureboot` is **soft quit → retry → force-kill** of that index’s `dnplayer` / `Ld9BoxHeadless` process tree when zombies remain (`OUTAGE marker=LDPLAYER_FORCE_KILL`).
8. **Auto-recovery quiet ~5 min** after the attempt (including follow-up) so Connection-reset thrash cannot reopen the breaker every minute. Manual `/adbreboot` bypasses quiet. Failed recovery (0 healthy) also uses a **~5 min cooldown** (captures suppressed).

### Telegram remote controls

| Command | Behavior |
|---|---|
| `/adbreboot` | Full coordinated recovery + failed-index follow-up; live ✅/❌ lines |
| `/emureboot <index\|profile>` | Quit+launch one slot only; wait for ADB (no host kill-server) |
| `/adbstatus` | Circuit state, quiet/cooldown remaining, host ADB token, last probe map |
| `/wadbstatus` | **Watcher-owned** host diagnostics (never forwards to Frostguard): watcher uptime, Frostguard process/HTTP/`/pid` heartbeat, ADB count+version, Windows commit pressure, LDPlayer process count, recovery owner placeholder |
| `/hoststatus` | Alias for `/wadbstatus` |

Operator path after `ADB_HOST_SUSPENDED`:

1. Dismiss `adb.exe` / `ldconsole.exe` error popups on the PC (or reboot the PC).
2. Telegram `/adbreboot` — clears `SUSPENDED`, runs one coordinated recovery, resumes queues on success.
3. If still suspended: reboot PC, then `/adbreboot` or `/startbot` (Frostguard does not auto-start after a Windows reboot unless you configure Windows autostart separately).

Also correlate Windows **Application** log around the same second for:

- `adb.exe` / `ldconsole.exe` popup or fault `0xc000012d` / `0xc0000142` / `0xc0000409`
- `CreateProcess error=1455` (paging file too small) when spawning `adb.exe`

## LDPlayer VM private-memory guard

Overnight `Ld9BoxHeadless` processes can balloon to 40–50 GB private each even when
LDPlayer is set to 6 GB RAM. That drives host **Committed** toward the limit and
yields `CreateProcess error=1455` / `0xc000012d` on `ldconsole`/`adb`.

Observed on the daily-driver host (2026-12-10): after the scanner fix, VMs still
reached the 15 GB auto ceiling in roughly an hour, with live growth samples of
about **5–15 GiB/h** private while Frostguard was capturing. Continuous
GlobalMonitor screencaps (formerly every 2s × all profiles) are treated as an
accelerant; the always-on ticker is **5s**.

GlobalMonitor (VM scan every ~2 min when enabled; runs even while ADB captures are gated):

1. Scan host `Ld9BoxHeadless` private bytes via PowerShell `-EncodedCommand`
   (plain `-Filter "Name=…"` was returning zero rows, so the guard never fired);
   map `--comment leidianN` → emulator index.
2. Limit when `EMULATOR_VM_PRIVATE_LIMIT_GB_INT` is **0** (default):
   `clamp(8 GB, hostCommitOrRam / (activeMonitoredEmus + 2), 32 GB)`
   (commit limit preferred; physical RAM fallback). Ceiling still trips before
   40–50+ GB leak cliffs on whale hosts; the old 15 GB ceiling matched normal
   long-run private working set and caused near-hourly quit/launch thrash.
   Floor protects slow PCs from restart-thrash near the ~6 GB LDPlayer setting.
   Set the config to a positive GB value for a fixed override.
3. If a **monitored** index is ≥ that limit:
   Telegram warn → `quit` + `launch` that index only.
4. Per-index cooldown (~45 min) so one leak cannot reboot-loop.

Markers: `LDPLAYER_VM_BLOATED`, `LDPLAYER_VM_RESTARTED`.

## Prevention margin (host)

Good 4-client days stay under the cliff; bad days tip over it. Reduce tip risk:

- Prefer the VM memory guard above; also fully quit/relaunch LDPlayers after long runs.
- Before overnight: only **one** healthy `adb.exe` after a quiet `/adbreboot`; quit scrcpy / extra SDK platform-tools / other bots on the same ports.
- Do not run Nightly and the fork against the same LDPlayers at once.
- Pagefile on this host is already large (~192 GB commit limit); enlarging it further does not fix Ld9BoxHeadless leaks.

## 2026-10-14 outage (evidence)

- **07:39:38** Frostguard: `Connection reset` → circuit OPEN (Stuart)
- **07:39:38** Windows: `adb.exe` Application Error `0xc0000142`
- **07:40:06** Windows: `adb.exe` `0xc000012d`
- **07:40:47–49** Windows: `adb.exe` `0xc0000142`, `ldconsole.exe` `0xc000012d`
- Soft screencap flakes earlier (00:09, ~06:13) did not open the breaker alone
- **16:26** second wave: Windows `adb.exe` `0xc000012d` again → OPEN burst while clients already white

Conclusion: host `adb.exe` crash/init failure is the outage trigger; the breaker storm is amplification on a dead host bridge. `SUSPENDED` + auto-recovery quiet exist so Frostguard stops that amplification and pages the operator instead of looping kill-server for hours.

## 2026-11-22 weekend (evidence)

- Soft `ShellCommandUnresponsive` / offline across Fri–Sun.
- **Sat ~07:30**: `HOST_ADB_DEAD` with `CreateProcess error=1455` (paging file too small) spawning LDPlayer `adb.exe`, `exit=-1073741502`.
- Later: `/adbreboot` `DEVICES_UNREACHABLE` 0/7; Main Profile B thrash with `RECOVERY_OK` **2/3** every ~minute until quiet/escalation fixes.

## 2026-12-07 morning (evidence)

- Main Profile B / LDPlayer index **4** (`127.0.0.1:5563`) stayed unhealthy for hours while recovery repeatedly closed on **partial** `1/3`–`2/3` and entered auto-recovery quiet.
- Follow-up work: failed-index-only retries + `/emureboot` / `/adbstatus` so a single sick emu is not abandoned for the quiet window.
