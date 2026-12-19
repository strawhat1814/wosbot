# Bear rally join

Mode B Join stays on Alliance War and taps the top green `+`. A configured
preset flag is required before Deploy. After a confirmed join, the next visible
`+` is used immediately. Solo→Rally refresh runs only when no green `+` remains,
or after a soft fail.

Solo→Rally taps require the Alliance War title (`allianceWarTitle.png`). The
home War icon is also visible on World, so a missing icon is not proof that War
UI is open. If the title is missing, the routine reopens War from the home War
button when that icon is visible; otherwise it skips the tab taps.

A join is confirmed only when the War title is visible again after Deploy.
Deploy disappearing without that title is an unknown outcome and is not counted
as a join.
