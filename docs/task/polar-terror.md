# Polar Terror Hunting

## Reward Details layouts

The supported 720x1280 Reward Details dialog has two layouts. Without Expert Bonus, `Special Rewards
(N left)` is initially at `(35,510)`–`(685,565)`. When Expert Bonus is active, its header is at
`(35,510)`–`(685,565)` and `Special Rewards (N left)` is initially at `(35,800)`–`(685,860)`. Both
layouts are read directly without scrolling.

`Not defined` probes the Expert Bonus header once on the first Special Rewards dialog of a task run. A
confirmed header persists `Exists` per profile. An inconclusive probe is transient `Not confirmed` and
uses the no-Expert mapping. Operators can set `Exists` or `Missing` when the Expert lifecycle is known.

## Special Rewards visit budget

In Special Rewards mode, the first successful count read becomes an in-memory budget for that task visit.
Each confirmed rally consumes one unit; failed, cancelled, and contested attempts do not. A zero budget
defers to daily reset. Any later visit reads the game counter again. A terminal failed hunt action retains
one workspace diagnostic frame and logs its retry decision.

## March return wake

The next wake after a confirmed rally is the earliest recorded return. Return time is the ticked
Hold-a-rally preparation time, plus the deployment travel time twice (march out and back), plus
5 seconds. When travel time cannot be read, the slot is held for 10 minutes. If no march slot is idle,
the wake is the earlier of those recorded returns and the march-panel estimate. Stamina below the
configured reserve, with item use off, can push that wake out until stamina regenerates.
