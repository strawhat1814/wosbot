# Heal Injured

## Behaviour

1. Farming launches hide Heal Injured and do not watch or run it.
2. The heal-only launcher uses workspace `nightly/heal-only`. Its profiles only
   run Initialize and Heal Injured. Heal-only does not run shared-login
   handshake. Other task pages stay hidden.
3. Heal-only inherits the farming workspace emulator, MuMu path, slot limit, and
   launch delay so it does not fall back to LDPlayer.
4. Heal Injured runs while the **Heal Injured** title is open, or while the
   **Troop Healing Speedup** window is covering that dialog.
5. Closing Heal Injured stops the routine. The routine does not reopen the dialog.
6. The idle **Heal** label and the healing **Help** label occupy the same right
   dialog button. OCR of that band failed on a live idle frame (`Ea` / `EE`),
   so both labels are identified by template.
7. The opening screenshot picks one random pixel inside the shared Heal/Help
   button. Later taps reuse that same pixel with radius 0. After that first
   look, a burst of 24 taps is sent with no screenshot between them. Delay
   after each tap is about 40 ms plus the usual upward delay jitter. A new
   screenshot is taken only after the burst, to see whether the dialog closed
   or Troop Healing Speedup opened. The same pixel therefore hits Heal, then
   Help, then Heal again.
8. The locked pixel is kept until the dialog closes or the bot stops. Closing
   the dialog, a click that dismisses it, or a bot stop is the interrupt that
   picks a new pixel on the next open.
9. The Heal button timer is how long the current selection will take. Tapping
   Heal turns that button into Help. Alliance Help is the intended finish.
10. A remaining timer of 5 seconds or less is treated as instant and is left
    running while Help is tapped.
11. After alliance Help is used up, Heal and Help templates stop matching. The
    routine does not tap the Speedup label. If **Troop Healing Speedup** is
    already open, it presses ESC once to leave that window. A second ESC is
    sent only while the speedup title is still visible, because ESC twice on
    Heal Injured closes the dialog. It never taps Finish, Use, or Quick Use.
    Back on Heal Injured, the round red minus cancels a timed heal. Troop
    counts are not edited automatically; the routine waits until the operator
    lowers them and the Heal timer is 5 seconds or less. After cancel, a
    "Troop(s) healed" toast can hide the Heal Injured title for a moment; the
    routine waits for the title before reading the timer again.
12. **Finish** is never tapped.
13. Initialize leaves an already open Heal Injured dialog or Troop Healing
    Speedup window in place. Heal-only does not run shared-login handshake.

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
