# Bear rally join

Mode B Join stays on Alliance War and taps a green `+`. A configured preset flag
is required before Deploy. After a confirmed join, the next visible green `+` is
used immediately. Solo→Rally refresh runs only when no green `+` remains, or
after a soft fail. When the join scan just proved the War title, Solo and Rally
are tapped immediately with no second title capture. The next captured frame
proves the War title and searches for a green `+` together. If that first frame
still shows the old list, one more capture covers the Rally tab paint. A soft
fail still re-proves the title before the tab taps, because a formation abort
can leave War. Consecutive empty Solo→Rally refreshes settle from 400 ms up to
1.5 s, and that wait resets as soon as a green `+` is visible. A march-queue-full
popup waits 5–8 s before the next join scan so Join does not retry while every
march is already out.

A grey or already-joined blue `+` is not joinable. The plus template still
matches a live grey `+` at threshold 90, so joinability is decided by vivid-green
pixels on the matched button. Saved frames: a green `+` is accepted; a grey `+`
matches the template and is rejected; a blue already-joined `+` is not a target.

Troop used/max is read from the same captured frame. Join marches are 120,000
troops. If the top green rally has less than 120,000 room and a lower green `+`
is visible, Join skips the top row and takes the lower one. A high-fill rally
still joins when 120,000 troops fit. The next pass looks back at the skipped
row. Unreadable troop OCR keeps top-first order. A listed max below 120,000 is
treated as unreadable: a live misread such as `200/740` is not a Bear rally
capacity. If every visible green `+` has a readable fill below 120,000 room,
Join still taps the top row and attempts Deploy. Slot count is not the skip
signal: a rally can be troop-full with free slots, and that state already greys
the `+`.

Solo→Rally taps require the Alliance War title (`allianceWarTitle.png`). The
home War icon is also visible on World, so a missing icon is not proof that War
UI is open. If the title is missing, the routine reopens War from the home War
button when that icon is visible; otherwise it skips the tab taps.

A join is confirmed only when the War title is visible again after Deploy.
Deploy disappearing without that title is an unknown outcome and is not counted
as a join. Confirmed joins and own rallies increment the daily Telegram
counters `Bear Trap Rallies Joined` and `Bear Trap Own Rallies`.
