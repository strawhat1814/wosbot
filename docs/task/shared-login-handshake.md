# Shared-login dual-emulator handshake

Two profiles can share one game account on different emulators. Link them with
**Shared login peer** in Edit Profile (set on both). Each profile must have its
own Character name (or ID): that character is the one that profile must end on.

## Presence modes

| Mode | How set | Behavior |
|---|---|---|
| **DUAL** (default) | Telegram `🤝 DUAL` / `/dual` | Coordinated Frostguard↔Frostguard handshake |
| **SOLO_OFFLINE** | Auto when peer queue is missing | Bot verifies/switches **own** character only; gate opens for that side after conclusive match |
| **HUMAN_HOLDING** | Telegram `👤 SOLO` → pick character | Operator plays that character; peer profile is the bot and runs an assisted handshake |

Human-held profiles stay paused (`Paused — shared login human-held`) even when the
pair gate is ready. Only the bot side farms.

### Telegram assisted handshake (human + bot)

1. Operator taps **SOLO** and picks the character they will play. Telegram SOLO/DUAL
   **force-cancels** any in-flight dual Initialize (peer kicks alone must not interrupt;
   SOLO must, or assisted *NOW* never runs).
2. Bot Initialize sends a Telegram prompt with:
   - **NOW (I am on my char)** — bot is switcher (Connect to bot character, then human Reconnects when kicked).
   - **I will switch to my char** — human is switcher; after the cue, human Connects in-game; bot taps Reconnect.
3. Prep wait for the first Telegram choice may be long. The Connect/Reconnect race stays short after the in-game NOW — do not hunt Telegram mid-Connect.
4. **SOLO phone sync:** SOLO already chose the human character (no second role re-ask). Bot ensures emu Reconnect → ~5s arm → plain-text Telegram NOW (must get `ok=true` or abort — no Reconnect without delivery) → wait ~3s → bot Reconnect. Markdown notify was silent on parse failure; NOW must be plain text and verified.
5. Bot OCR-verifies only its owned character before opening the gate.

Restart / ready-path **conclusive** wrong character re-enters handshake (dual or
assisted by current presence). Inconclusive OCR never opens the gate on solo /
assisted paths.

## Behavior

During `INITIALIZE`, a paired profile joins an in-process handshake instead of
the normal character verify/switch path (unless presence selects solo/assisted).
Reconnection-time pauses are suppressed while the dual handshake is active.

The same recovery runs mid-day: if either paired profile hits Reconnect, both
queues skip the reconnection-time pause, the peer’s non-Initialize task is
cancelled, and both re-enter `INITIALIZE` for a fresh handshake.

Roles follow the live character on the connected emulator:

- Both already on home → skip Connect/Reconnect; OCR-verify owned characters.
- Both on Reconnect (kicked out / “logged in on another device”) → lower-id profile
  taps Reconnect alone (bootstrap), then roles follow the live character as usual.
- Live = profile A's character and peer shows Reconnect → profile B prep-reconnects
  if needed, switches to B's character, and both fire Connect (B) + Reconnect (A).
- Live = profile B's character and peer shows Reconnect → profile A switches while
  B taps Reconnect at the same barrier.

Inconclusive polls (neither home nor Reconnect) do not count as “disconnected”
and must not force a Switch Character dance. City/World chrome (pets/intel/shop)
counts as connected without opening the profile. When both sides are home, the
session goes straight to VERIFY; observe must not open the profile just to read
a live name. Profile OCR runs only when one side is connected and the other is
on Reconnect, and only trusted names (matching a paired character) are used —
garbage OCR must not fail the handshake. A blank or junk sheet read is retried
on the same VERIFY step; it must not count as a failed owned-character check or
restart the handshake. Accidental Back opens “Quit Game?”; that dialog is
dismissed via Cancel before observe/verify. Login/promo ads use the same
closeable-overlay dismisser as normal Initialize (no generic Back).

After commit (or the both-home shortcut), both sides OCR-verify their owned
character. Inconclusive sheet OCR retries the profile read without resetting
the handshake. After a conclusive report, that side waits for the peer without
reopening the profile. A conclusive mismatch retries a bounded number of times;
it does not fall back to the uncoordinated reconnect pause loop.

The switcher opens the avatar/profile sheet before Settings (with one Back+retry
if Settings is missing). If Switch Character / Connect fails, the session aborts
for both sides immediately (barrier waiters are released). Initialize re-kicks
the peer and keeps retrying with backoff until the handshake succeeds.

Until that success, a pair gate blocks every non-Initialize task on both
profiles (status: "Paused — shared login not ready"). No farming on the wrong
character. While waiting for a missing peer, Initialize re-requests the peer
join about every 20 seconds. Those kicks must not preempt an already-running
Initialize on the peer — equal-priority force-run used to thrash both sides so
neither stored observations and both looped on "Waiting for peer".
Abandoned coordinator sessions are dropped on a complete queue stop and are
also replaced on the next join if a WAITING_PEER clock already expired, so a
stop/start gap cannot fail peer-wait immediately on a stale session.

Outer handshake attempts are capped (three per Initialize). Session timeouts
and aborts must return from Initialize and reschedule on a multi-minute
backoff — never `while (true)` retry for hours. Inconclusive Home/Reconnect
Back escalation is rate-limited (~30s) so a stuck loading/login screen cannot
Back-spam every poll until ADB dies. Giving up retains an
`initialize/shared-login-timeout` diagnostic frame when snapshots are enabled.
Bootstrap Reconnect (both kicked) waits an extra settle after the tap before
re-observing.

Once the pair gate is ready, later Initialize runs (before other tasks) only
verify the owned character and skip the handshake. Peer kicks are ignored while
ready so the pair cannot thrash-reset; reconnect recovery markPending()s first,
then the kick is accepted.

Character verify only scores fields that are configured. An unset Character ID
must not make verification succeed (that bug let garbage OCR pass and farm Polar
on the wrong character). A **conclusive** ready-path mismatch (solid OCR of the
wrong identity) clears that profile’s Polar special-rewards budget before
re-handshaking. Inconclusive OCR (null / short junk / failed profile sheet) keeps
the pair ready and treats Initialize as success (no re-handshake, no Init loop).
It must not thrash Quit Game via repeated full handshakes.
When either side reports inconclusive Home/Reconnect polls (stuck on War, Intel,
formation, etc.), Initialize escalates with bounded Back + Quit-Game Cancel so the
handshake does not idle until timeout while the peer is already home.
