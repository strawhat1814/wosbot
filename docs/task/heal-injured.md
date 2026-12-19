# Heal Injured

## Behaviour

1. Farming launches hide Heal Injured and do not watch or run it.
2. The heal-only launcher uses workspace `nightly/heal-only`. Its profiles only
   run Initialize and Heal Injured. Initialize still runs shared-login handshake
   when those profiles are paired. Other task pages stay hidden.
3. Heal-only inherits the farming workspace emulator, MuMu path, slot limit, and
   launch delay so it does not fall back to LDPlayer.
4. Heal Injured runs while the **Heal Injured** title is open, or while the
   **Troop Healing Speedup** window is covering that dialog.
5. Closing Heal Injured stops the routine. The routine does not reopen the dialog.
6. The idle **Heal** label and the healing **Help** label occupy the same right
   dialog button. OCR of that band failed on a live idle frame (`Ea` / `EE`),
   so both labels are identified by template.
7. The first match picks one random point inside that button. Later taps reuse
   the same point with radius 0. Delay between those taps is about 90 ms plus
   the usual upward delay jitter. The same point therefore hits Heal, then Help,
   then Heal again.
8. The locked point is kept until the dialog closes or the bot stops. A cancel
   interrupts the heal and the next lock uses a new point inside the button.
9. The Heal button timer is how long the current selection will take. Tapping
   Heal turns that button into Help. Alliance Help is the intended finish.
10. A remaining timer of 5 seconds or less is treated as instant and is left
    running while Help is tapped.
11. After alliance Help is used up, the same right button can become **Speedup**.
    A locked tap then opens **Troop Healing Speedup**, which spends speedups.
    Rapid taps stop as soon as that window is visible. The routine presses ESC
    once to leave that window. A second ESC is sent only while the speedup title
    is still visible, because ESC twice on Heal Injured closes the dialog. It
    never taps Finish, Use, or Quick Use. Back on Heal Injured, the round red
    minus cancels the heal, troops are reduced from the observed seconds per
    troop, and Heal is tapped again. After cancel, a "Troop(s) healed" toast can
    hide the Heal Injured title for a moment; the routine waits for the title
    before reducing counts. If the dialog is already idle after ESC, troops are
    still reduced from the Heal button timer.
12. **Finish** is never tapped.
13. Initialize leaves an already open Heal Injured dialog or Troop Healing
    Speedup window in place. Shared-login handshake still runs when that dialog
    is closed. While the dialog stays open, handshake is deferred so Initialize
    does not tap or Back out of Heal Injured.

The farming app and the heal-only app share emulators, so only one of them
should run at a time.

Heal-bot source lives in `E:\Desktop\frostguard-heal` on `local/heal-bot`.
Farming source stays in `E:\Desktop\frostguard-daily`. Do not mix those two
folders.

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
| `HEAL_INJURED_SPEEDUP` | `healSpeedupTitle.png` | Troop Healing Speedup title |
