# Idle soft-wake batch

When inactivity closes the emulator / game, Frostguard no longer always logs
back in for the earliest due task.

## Policy

- **Hard** tasks wake on their schedule (Bear, pet skills, pet adventure,
  training, intel, research, storehouse, alliance tech, arena, bank, city
  upgrades, feast, autojoin, and any unclassified task).
- **Soft** tasks may wait for the next hard wake. Alone, they postpone login
  for at most `IDLE_SOFT_WAKE_HOLD_HOURS_INT` hours after they become due
  (default **3**).
- Soft work still runs normally during an **active** session. The batching
  only reshapes the idle wake / login target after logout.

## Soft set (explicit)

Polar hunting, gathering / gather boost, mail rewards, survivors, daily
missions, alliance chests / championship / mobilization / pet treasure /
triumph / shop, chief orders, labyrinth, recruitment, war academy, crystal
lab, exploration (+ chest), life essence (+ caring), nomadic, mystery shop,
mercenary, fishing, tundra truck, journey of light, myriad bazaar, hero
mission, VIP, beast hunting, trek automation / supplies.

## Config

| Key | Default | Meaning |
|---|---|---|
| `IDLE_SOFT_WAKE_BATCH_BOOL` | `true` | Enable soft/hard idle wake batching |
| `IDLE_SOFT_WAKE_HOLD_HOURS_INT` | `3` | Max soft-only hold after due (0–12) |

## Evidence

- automated tests: `IdleWakePolicyTest`
- live account-log confirmation: still unverified
