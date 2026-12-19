# Heal Injured

## Behaviour

1. Farming launches hide Heal Injured and do not watch or run it.
2. The heal-only launcher uses workspace `nightly/heal-only`. Its profiles only
   run Initialize and Heal Injured. Initialize still runs shared-login handshake
   when those profiles are paired. Other task pages stay hidden.
3. Heal-only inherits the farming workspace emulator, MuMu path, slot limit, and
   launch delay so it does not fall back to LDPlayer.
4. Heal Injured runs only while the **Heal Injured** title is open.
5. Closing the dialog stops the routine. The routine does not reopen the dialog.
6. If healing is already running and the timer is longer than 5 seconds, tap the
   round red minus, compute seconds per selected troop from that timer, keep only
   enough troops for a heal of about 5 seconds, and tap Heal.
7. A timer of 5 seconds or less is treated as instant and is left running.
8. **Finish** is never tapped.
9. Initialize leaves an already open Heal Injured dialog in place. Shared-login
   handshake still runs when that dialog is closed. While the dialog stays open,
   handshake is deferred so Initialize does not tap or Back out of Heal Injured.

The farming app and the heal-only app share emulators, so only one of them
should run at a time.

The cancel-confirm dialog was not captured on a live frame. Confirm is tapped
only when the healing label remains and the dialog text contains Confirm.

## Templates

| Key | Asset | Role |
|---|---|---|
| `HEAL_INJURED_TITLE` | `healInjuredTitle.png` | Dialog open / preemption |
| `HEAL_INJURED_HEALING` | `healHealingLabel.png` | Timed heal in progress |
| `HEAL_INJURED_CANCEL` | `healCancelMinus.png` | Red minus on the healing bar |
