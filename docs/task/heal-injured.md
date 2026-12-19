# Heal Injured

## Behaviour

1. Off until the profile Events toggle **Heal Injured** is enabled.
2. When enabled, runs only while the **Heal Injured** title is open on a monitored profile.
3. Closing the dialog stops the routine. The routine does not reopen the dialog.
4. If healing is already running and the timer is longer than 5 seconds, tap the
   round red minus, compute seconds per selected troop from that timer, keep only
   enough troops for a heal of about 5 seconds, and tap Heal.
5. A timer of 5 seconds or less is treated as instant and is left running.
6. **Finish** is never tapped.

The cancel-confirm dialog was not captured on a live frame. Confirm is tapped
only when the healing label remains and the dialog text contains Confirm.

## Templates

| Key | Asset | Role |
|---|---|---|
| `HEAL_INJURED_TITLE` | `healInjuredTitle.png` | Dialog open / preemption |
| `HEAL_INJURED_HEALING` | `healHealingLabel.png` | Timed heal in progress |
| `HEAL_INJURED_CANCEL` | `healCancelMinus.png` | Red minus on the healing bar |
