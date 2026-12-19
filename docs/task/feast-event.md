# Feast Event

## Behaviour

1. Start when **red-dot HUD** is visible (preemption or 3-minute poll / Force Run).
2. Tap HUD → Eat when available.
3. **Keep going until yellow Extra Course** — dotted HUD disappearing is a false end.
4. On Extra Course: Back out, resume other tasks.
5. Reschedule Feast **+3 minutes** to check for the next red-dot.

## Templates

| Key | Asset | Role |
|---|---|---|
| `FEAST_HUD_DOT` | `feastHudDot.png` | Start wave / preemption (tables ready) |
| `FEAST_HUD` | `feastHud.png` | Mid-wave reopen if dot is gone |
| `FEAST_EAT` | `feastEat.png` | Eat button |
| `FEAST_END` | `feastEnd.png` | Yellow **Extra Course** = wave over |
