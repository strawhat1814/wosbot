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
6. The idle **Heal** label and the healing **Help** label occupy the same right
   dialog button. OCR of that band failed on a live idle frame (`Ea` / `EE`),
   so both labels are identified by template.
7. The first match picks one random point inside that button. Later taps reuse
   the same point with radius 0. Delay between those taps is about 90 ms plus
   the usual upward delay jitter. The same point therefore hits Heal, then Help,
   then Heal again.
8. The locked point is kept until the dialog closes or the bot stops. A cancel
   interrupts the heal and the next lock uses a new point inside the button.
9. If healing is already running and the timer is longer than 5 seconds, tap the
   round red minus, compute seconds per selected troop from that timer, keep only
   enough troops for a heal of about 5 seconds, and tap Heal.
10. A timer of 5 seconds or less is treated as instant and is left running while
    Help is tapped.
11. **Finish** is never tapped.
12. Initialize leaves an already open Heal Injured dialog in place. Shared-login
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
| `HEAL_INJURED_HEAL_BUTTON` | `healInjuredHealButton.png` | Idle Heal label |
| `HEAL_INJURED_HELP_BUTTON` | `healInjuredHelpButton.png` | Healing Help label |
