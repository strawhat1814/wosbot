# How to run overnight from your fork

## Short version

1. Quit **Frostguard Nightly**.
2. Double-click on Desktop: **`Start Frostguard FROM FORK.cmd`**
3. That script **restarts the fork Telegram watcher**, then starts the bot.
4. Wait for Maven to compile, then the Frostguard window opens.
5. Workspace must be **`nightly\default`**.

That window is **your fork code**, not the Nightly installer.

## Manual command (same thing)

```powershell
# Quit Nightly first!
cd C:\Users\Panagiotis\Documents\wos\wosbot
.\Launch-Frostguard-Fork.cmd
```

(`FROSTGUARD_WORKSPACE` alone is not enough — `javafx:run` sets a JVM workspace flag that must be overridden.)

## Rules

- One app at a time on `nightly\default`.
- Do not start Nightly.exe for overnight once you switch.
- First start can take several minutes (download/compile).

## Telegram

1. Watcher starts automatically from **`Start Frostguard FROM FORK.cmd`** (or run `Start-Frostguard-Fork-Watcher.cmd` alone).
2. `/launch` starts the **fork** via `Launch-Frostguard-Fork.cmd` (`-Dfrostguard.launcher`).
3. `/startbot` starts the **task queue** (routines) inside the already-running app. It does not start Nightly.
4. Stats: `/stats` = all-time, `/dailystats` = today UTC (`/allstats` still works as an alias for `/stats`).
5. While the fork is already open, normal bot commands talk to it on port `54717`.
6. If Telegram is silent: re-run the start script (it restarts the watcher), confirm a `TelegramWatcher` java process with `Launch-Frostguard-Fork.cmd` in its command line, try `/whelp`.
