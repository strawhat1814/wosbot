# Bear rally join

Mode B Join stays on Alliance War and taps a green `+`. A configured preset flag
is required before Deploy. After a confirmed join, the next visible green `+` is
used immediately. When no usable green `+` remains, Join scrolls down once by
about one card (live `+` rows sit near y=390 and y=800) and looks again. If that
finds nothing, or after a soft fail, Solo→Rally refresh runs. The list is not
scrolled a second time before that refresh, which is assumed to return it to the
top; neither the drag distance nor that reset is live-verified yet. When the join scan just proved the War title, Solo and Rally
are tapped with no second title capture. A 200–300 ms pause separates the two
taps: in live logs, taps under 60 ms apart rarely surfaced a rally, while
100–250 ms gaps did far more often. The next captured frame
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
The `+` search uses the measured column `590,160–690,1120`. Saved War frames
place the button at x=611–670 with the template match at `(622, 372)`. Those
fixtures show only the first card, so the list y stays between the Rally tabs
and Auto-Join.

Troop used/max is read from the same captured frame, and the frame is converted
once for the green-pixel gate. A lone green `+` skips troop OCR unless the list
is scrolled, where it may be a tight rally already passed over. Join marches
are 120,000 troops. If the top green rally has less than 120,000 room and a
lower green `+` is visible, Join skips the top row and takes the lower one. A
high-fill rally still joins when 120,000 troops fit. The next pass looks back
at the skipped row. Unreadable troop OCR keeps top-first order. A listed max
below 120,000 is treated as unreadable: a live misread such as `200/740` is
not a Bear rally capacity. If every visible green `+` has a readable fill
below 120,000 room, Join scrolls once and then refreshes without joining a
tight rally. Slot count
is not the skip signal: a rally can be troop-full with free slots, and that
state already greys the `+`.

After the `+` tap, Join polls until Troop Training or Deploy is visible, then
selects the flag. After the flag, one formation frame is enough to check troops
once and to search Deploy. Join does not spend stamina, so the red-cost check
is skipped. Deploy is searched in `460,1160–640,1279`: saved join-formation
frames match `bearDeployButton.png` at `(493, 1196)`, to the right of the left
Equalize bar. After Deploy, Join polls for the War title with an 800 ms timeout
instead of a blind 350 ms wait.

Solo→Rally taps require the Alliance War title (`allianceWarTitle.png`). The
home War icon is also visible on World, so a missing icon is not proof that War
UI is open. If the title is missing, the routine reopens War from the home War
button when that icon is visible; otherwise it skips the tab taps.

A join is confirmed only when the War title is visible again after Deploy.
Deploy disappearing without that title is an unknown outcome and is not counted
as a join. Confirmed joins and own rallies increment the daily Telegram
counters `Bear Trap Rallies Joined` and `Bear Trap Own Rallies`.
