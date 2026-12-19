package dev.frostguard.tasks.city;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.runtime.HealInjuredTapLock;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.engine.input.TapJitterPolicy;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.convert.GameTimeUtils;

/**
 * Heals while the Heal Injured dialog stays open.
 * Heal and Help share the right dialog button. One interior tap is locked
 * and repeated until the dialog closes or the bot stops.
 * Healing is finished with alliance Help. Troop Healing Speedup spends
 * speedups, so that window is left with one ESC. A second ESC would close
 * Heal Injured. After the heal dialog is back, the red minus cancels the heal
 * and selected counts are reduced so the next heal fits the instant window.
 * Finish, Use, and Quick Use are never tapped.
 */
public class HealInjuredRoutine extends DelayedTask {

    static final int POLL_MINUTES = 1;
    static final int INSTANT_SECONDS = 5;
    static final int MAX_ROUNDS = 48;
    static final int MAX_SCROLLS = 3;
    static final int RAPID_BURST = 8;
    static final int RAPID_DELAY_MS = 90;
    static final String RETRY_FALLBACK =
            "fallback retry; outcome is a fallback, not a completed heal";

    private static final long SETTLE_MS = 700L;
    private static final long AFTER_CANCEL_MS = 900L;

    /** Title measured on a 720x1280 Heal Injured frame. */
    private static final AreaData TITLE_AREA = AreaData.of(180, 200, 540, 310);
    private static final AreaData HEALING_AREA = AreaData.of(100, 730, 280, 810);
    private static final AreaData CANCEL_AREA = AreaData.of(540, 720, 640, 810);
    private static final AreaData TIMER_AREA = AreaData.of(390, 746, 548, 782);
    /** Idle Heal button estimated timer on a 720x1280 frame. */
    private static final AreaData IDLE_TIMER_AREA = AreaData.of(534, 846, 666, 886);
    /**
     * Right Heal/Help button on the idle 720x1280 dialog. Help occupies the
     * same control while a heal is running, so the locked tap stays inside it.
     */
    static final AreaData HEAL_HELP_BUTTON_AREA = AreaData.of(502, 812, 672, 890);
    private static final AreaData HEAL_HELP_SEARCH_AREA = AreaData.of(490, 800, 685, 905);
    private static final AreaData CONFIRM_TEXT_AREA = AreaData.of(120, 400, 600, 780);
    private static final AreaData CONFIRM_TAP_AREA = AreaData.of(250, 680, 470, 770);
    /** Troop Healing Speedup title measured on a live 720x1280 frame. */
    private static final AreaData SPEEDUP_AREA = AreaData.of(60, 200, 520, 360);

    private static final int COUNT_LEFT = 522;
    private static final int COUNT_RIGHT = 608;
    private static final int COUNT_TOP = 446;
    private static final int COUNT_BOTTOM = 482;
    private static final int ROW_PITCH = 144;
    private static final int VISIBLE_ROWS = 3;
    /** While healing, count pills at or below this row sit under the healing bar. */
    private static final int HEALING_COUNT_FLOOR_Y = 720;
    private static final int IDLE_COUNT_FLOOR_Y = 790;

    private static final SearchConfig TITLE_SEARCH = SearchConfig.builder()
            .withMaxAttempts(2)
            .withDelay(120L)
            .withThreshold(85)
            .withArea(TITLE_AREA)
            .build();

    private static final SearchConfig HEALING_SEARCH = SearchConfig.builder()
            .withMaxAttempts(2)
            .withDelay(100L)
            .withThreshold(80)
            .withArea(HEALING_AREA)
            .build();

    private static final SearchConfig CANCEL_SEARCH = SearchConfig.builder()
            .withMaxAttempts(2)
            .withDelay(100L)
            .withThreshold(80)
            .withArea(CANCEL_AREA)
            .build();

    private static final SearchConfig HEAL_HELP_SEARCH = SearchConfig.builder()
            .withMaxAttempts(2)
            .withDelay(80L)
            .withThreshold(85)
            .withArea(HEAL_HELP_SEARCH_AREA)
            .build();

    private static final SearchConfig SPEEDUP_SEARCH = SearchConfig.builder()
            .withMaxAttempts(2)
            .withDelay(80L)
            .withThreshold(85)
            .withArea(SPEEDUP_AREA)
            .build();

    private static final SearchConfig SPEEDUP_BURST_SEARCH = SearchConfig.builder()
            .withMaxAttempts(1)
            .withDelay(0L)
            .withThreshold(85)
            .withArea(SPEEDUP_AREA)
            .build();

    public HealInjuredRoutine(AccountDescriptor profile, TpDailyTaskEnum tpDailyTask) {
        super(profile, tpDailyTask);
    }

    @Override
    public LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.ANY;
    }

    @Override
    protected void execute() {
        if (!enabled()) {
            setRecurring(false);
            logInfo("Heal Injured disabled — not watching the dialog");
            return;
        }
        if (!sessionOpen()) {
            clearTapLock();
            scheduleClosedWindowCheck();
            return;
        }

        logInfo("Heal Injured open — healing until the dialog closes");
        boolean retryScheduled = false;
        try {
            for (int round = 1; round <= MAX_ROUNDS; round++) {
                if (speedupVisible()) {
                    if (!handleSpeedupWindow(round)) {
                        retryScheduled = sessionOpen();
                        return;
                    }
                    continue;
                }
                if (!windowOpen()) {
                    clearTapLock();
                    logInfo("Heal Injured closed — stopping");
                    return;
                }
                if (healingVisible()) {
                    if (!tapLockedHealHelp(round)) {
                        retryScheduled = sessionOpen();
                        return;
                    }
                    continue;
                }
                if (!tapLockedHealHelp(round)) {
                    retryScheduled = sessionOpen();
                    return;
                }
            }
            logWarning("Heal Injured still open after " + MAX_ROUNDS
                    + " rounds; " + diagnosticSnapshot("round-limit"));
        } finally {
            if (!sessionOpen()) {
                clearTapLock();
            }
            if (enabled() && !retryScheduled) {
                scheduleNextCheck("dialog watch");
            }
        }
    }

    static double secondsPerTroop(long healSeconds, int selectedTroops) {
        if (healSeconds <= 0 || selectedTroops <= 0) {
            return 0;
        }
        return (double) healSeconds / selectedTroops;
    }

    /**
     * Keeps only as many selected troops as fit in the instant window.
     * The live timer already includes healing-speed bonuses.
     */
    static int[] reducedCounts(int[] selected, long healSeconds, int instantSeconds) {
        int[] reduced = selected.clone();
        int total = 0;
        for (int count : selected) {
            total += Math.max(0, count);
        }
        if (total <= 0 || healSeconds <= instantSeconds) {
            return reduced;
        }
        int keep = Math.max(1, (int) Math.floor(instantSeconds * (double) total / healSeconds));
        if (keep >= total) {
            return reduced;
        }
        int assigned = 0;
        int largest = 0;
        for (int i = 0; i < selected.length; i++) {
            if (selected[i] <= 0) {
                reduced[i] = 0;
                continue;
            }
            reduced[i] = (int) Math.floor(selected[i] * (double) keep / total);
            assigned += reduced[i];
            if (selected[i] > selected[largest]) {
                largest = i;
            }
        }
        if (assigned == 0) {
            reduced[largest] = 1;
            return reduced;
        }
        for (int i = 0; i < reduced.length && assigned < keep; i++) {
            if (selected[i] > reduced[i]) {
                reduced[i]++;
                assigned++;
            }
        }
        return reduced;
    }

    static LocalDateTime nextCheckAt(LocalDateTime now) {
        return now.plusMinutes(POLL_MINUTES);
    }

    static boolean insideHealHelpButton(PointData point) {
        if (point == null) {
            return false;
        }
        return point.getX() >= HEAL_HELP_BUTTON_AREA.topLeft().getX()
                && point.getX() <= HEAL_HELP_BUTTON_AREA.bottomRight().getX()
                && point.getY() >= HEAL_HELP_BUTTON_AREA.topLeft().getY()
                && point.getY() <= HEAL_HELP_BUTTON_AREA.bottomRight().getY();
    }

    static AreaData buttonTapArea(ImageSearchResultData match) {
        if (match == null || match.getPoint() == null) {
            return HEAL_HELP_BUTTON_AREA;
        }
        int cx = match.getPoint().getX();
        int cy = match.getPoint().getY();
        // Heal/Help label sits in the upper half of the measured right button.
        AreaData around = AreaData.of(cx - 78, cy - 24, cx + 92, cy + 56);
        return intersect(around, HEAL_HELP_BUTTON_AREA);
    }

    private boolean handleSpeedupWindow(int round) {
        logInfo("Heal Injured speedup window on round " + round
                + " — ESC once, cancel with the red minus, and reduce troops");
        pressBack();
        sleepTask(AFTER_CANCEL_MS);
        if (speedupVisible()) {
            // Still on Troop Healing Speedup, so a second ESC cannot close Heal Injured.
            pressBack();
            sleepTask(AFTER_CANCEL_MS);
        }
        if (speedupVisible() || !waitForWindow()) {
            logWarning("Heal Injured speedup window did not return to the heal dialog; "
                    + diagnosticSnapshot("speedup-close"));
            scheduleRetry("speedup window did not close");
            return false;
        }
        if (healingVisible() || locateCancelMinus() != null) {
            Duration remaining = readHealTimer();
            if (remaining == null) {
                logWarning("Heal Injured speedup closed but the heal timer was unreadable; "
                        + diagnosticSnapshot("speedup-timer"));
                scheduleRetry("speedup heal timer unreadable");
                return false;
            }
            logInfo("Heal Injured alliance Help was not enough — cancel, reduce, and heal again");
            return cancelAndReduce(remaining);
        }
        Duration idleTimer = readIdleHealTimer();
        if (idleTimer == null) {
            logWarning("Heal Injured speedup closed on an idle dialog but the Heal timer was unreadable; "
                    + diagnosticSnapshot("speedup-idle-timer"));
            scheduleRetry("idle heal timer unreadable after speedup");
            return false;
        }
        logInfo("Heal Injured speedup closed on an idle dialog — reducing troops for "
                + formatTimer(idleTimer));
        interruptTapLock();
        if (!reduceSelectedCounts(idleTimer)) {
            scheduleRetry("troop counts could not be reduced");
            return false;
        }
        return true;
    }

    private boolean cancelAndReduce(Duration remaining) {
        if (!cancelTimedHeal()) {
            logWarning("Heal Injured cancel did not clear the timer; "
                    + diagnosticSnapshot("cancel-failed"));
            scheduleRetry("cancel did not clear the healing timer");
            return false;
        }
        interruptTapLock();
        if (!waitForWindow()) {
            logWarning("Heal Injured dialog did not return after cancel; "
                    + diagnosticSnapshot("cancel-dialog"));
            scheduleRetry("dialog missing after cancel");
            return false;
        }
        if (!reduceSelectedCounts(remaining)) {
            scheduleRetry("troop counts could not be reduced");
            return false;
        }
        return true;
    }

    private boolean tapLockedHealHelp(int round) {
        PointData locked = HealInjuredTapLock.current(profile.getId());
        if (locked == null) {
            ImageSearchResultData button = locateHealOrHelp();
            if (button == null) {
                logInfo("Heal Injured has no Heal or Help button on round " + round + " — waiting");
                sleepTask(SETTLE_MS);
                return windowOpen();
            }
            locked = TapJitterPolicy.sampleInside(buttonTapArea(button));
            HealInjuredTapLock.remember(profile.getId(), locked);
            logInfo("Heal Injured locked Heal/Help tap at "
                    + locked.getX() + "," + locked.getY());
        }
        logInfo("Heal Injured rapid tapping locked Heal/Help at "
                + locked.getX() + "," + locked.getY());
        for (int tap = 0; tap < RAPID_BURST; tap++) {
            if (speedupVisibleDuringBurst()) {
                logInfo("Heal Injured speedup opened during rapid taps — stopping the burst");
                return true;
            }
            tapNear(locked, 0, 1, RAPID_DELAY_MS);
        }
        return true;
    }

    private ImageSearchResultData locateHealOrHelp() {
        ImageSearchResultData heal = templateSearchHelper.locatePattern(
                TemplatesEnum.HEAL_INJURED_HEAL_BUTTON, HEAL_HELP_SEARCH);
        if (heal != null && heal.isFound()) {
            return heal;
        }
        ImageSearchResultData help = templateSearchHelper.locatePattern(
                TemplatesEnum.HEAL_INJURED_HELP_BUTTON, HEAL_HELP_SEARCH);
        if (help != null && help.isFound()) {
            return help;
        }
        return null;
    }

    private boolean cancelTimedHeal() {
        ImageSearchResultData minus = locateCancelMinus();
        if (minus == null) {
            sleepTask(SETTLE_MS);
            minus = locateCancelMinus();
        }
        if (minus == null) {
            logWarning("Heal Injured red minus was not found");
            return false;
        }
        tapInside(minus);
        sleepTask(AFTER_CANCEL_MS);
        if (!healingVisible()) {
            return true;
        }
        String confirm = readConfirmText();
        if (confirm != null && confirm.toLowerCase(Locale.ROOT).contains("confirm")
                && !confirm.toLowerCase(Locale.ROOT).contains("finish")) {
            logInfo("Heal Injured confirming cancel");
            tapInside(CONFIRM_TAP_AREA);
            sleepTask(AFTER_CANCEL_MS);
        }
        return !healingVisible();
    }

    private boolean reduceSelectedCounts(Duration healTime) {
        int floor = healingVisible() ? HEALING_COUNT_FLOOR_Y : IDLE_COUNT_FLOOR_Y;
        List<int[]> pages = new ArrayList<>();
        Integer previousLast = null;
        for (int scroll = 0; scroll <= MAX_SCROLLS; scroll++) {
            int[] page = readVisibleCounts(floor);
            if (page.length == 0) {
                break;
            }
            if (scroll > 0 && previousLast != null && page[0] == previousLast) {
                int[] trimmed = new int[page.length - 1];
                System.arraycopy(page, 1, trimmed, 0, trimmed.length);
                page = trimmed;
            }
            if (page.length == 0) {
                break;
            }
            pages.add(page);
            previousLast = page[page.length - 1];
            if (scroll == MAX_SCROLLS) {
                break;
            }
            swipe(new PointData(360, 640), new PointData(360, 470), 400);
            sleepTask(SETTLE_MS);
            int[] next = readVisibleCounts(floor);
            if (next.length == 0 || next[0] == page[0]) {
                break;
            }
        }
        if (pages.isEmpty()) {
            logWarning("Heal Injured found no troop counts to reduce; "
                    + diagnosticSnapshot("counts-missing"));
            return false;
        }
        int[] current = flatten(pages);
        int total = 0;
        for (int count : current) {
            total += Math.max(0, count);
        }
        long healSeconds = healTime == null ? 0 : healTime.getSeconds();
        double perTroop = secondsPerTroop(healSeconds, total);
        int[] reduced = reducedCounts(current, healSeconds, INSTANT_SECONDS);
        logInfo("Heal Injured timer " + healSeconds + "s for " + total
                + " troops, about " + String.format(Locale.ROOT, "%.2f", perTroop)
                + "s each — reducing the selection to fit " + INSTANT_SECONDS + "s");
        for (int i = 1; i < pages.size(); i++) {
            swipe(new PointData(360, 470), new PointData(360, 640), 400);
            sleepTask(SETTLE_MS);
        }
        int offset = 0;
        boolean changed = false;
        for (int pageIndex = 0; pageIndex < pages.size(); pageIndex++) {
            int[] page = pages.get(pageIndex);
            int row = pageIndex == 0 ? 0 : 1;
            for (int i = 0; i < page.length; i++) {
                int next = reduced[offset + i];
                if (next != page[i]) {
                    AreaData pill = countArea(row + i);
                    if (!writeCount(pill, next)) {
                        logWarning("Heal Injured count write failed for " + page[i]
                                + " -> " + next + "; " + diagnosticSnapshot("count-write"));
                        return false;
                    }
                    changed = true;
                    logInfo("Heal Injured reduced a troop count from " + page[i] + " to " + next);
                }
            }
            offset += page.length;
            if (pageIndex + 1 < pages.size()) {
                swipe(new PointData(360, 640), new PointData(360, 470), 400);
                sleepTask(SETTLE_MS);
            }
        }
        if (!changed) {
            logInfo("Heal Injured counts already fit the instant window");
        }
        return true;
    }

    private int[] readVisibleCounts(int floor) {
        List<Integer> counts = new ArrayList<>();
        for (int row = 0; row < VISIBLE_ROWS; row++) {
            AreaData pill = countArea(row);
            if (pill.bottomRight().getY() > floor) {
                continue;
            }
            Integer count = readNumberValue(
                    pill.topLeft(), pill.bottomRight(),
                    CommonOCRSettings.HEAL_INJURED_COUNT_SETTINGS);
            if (count != null) {
                counts.add(count);
            }
        }
        return counts.stream().mapToInt(Integer::intValue).toArray();
    }

    private static int[] flatten(List<int[]> pages) {
        int size = 0;
        for (int[] page : pages) {
            size += page.length;
        }
        int[] flat = new int[size];
        int offset = 0;
        for (int[] page : pages) {
            System.arraycopy(page, 0, flat, offset, page.length);
            offset += page.length;
        }
        return flat;
    }

    private boolean writeCount(AreaData pill, int count) {
        tapInside(pill);
        sleepTask(250L);
        emuManager.clearText(EMULATOR_NUMBER, 8);
        emuManager.writeText(EMULATOR_NUMBER, count + "\n");
        sleepTask(400L);
        Integer written = readNumberValue(
                pill.topLeft(), pill.bottomRight(),
                CommonOCRSettings.HEAL_INJURED_COUNT_SETTINGS);
        return written != null && written == count;
    }

    private static AreaData countArea(int row) {
        int top = COUNT_TOP + row * ROW_PITCH;
        return AreaData.of(COUNT_LEFT, top, COUNT_RIGHT, top + (COUNT_BOTTOM - COUNT_TOP));
    }

    private static AreaData intersect(AreaData first, AreaData second) {
        int left = Math.max(first.topLeft().getX(), second.topLeft().getX());
        int top = Math.max(first.topLeft().getY(), second.topLeft().getY());
        int right = Math.min(first.bottomRight().getX(), second.bottomRight().getX());
        int bottom = Math.min(first.bottomRight().getY(), second.bottomRight().getY());
        if (left >= right || top >= bottom) {
            return second;
        }
        return AreaData.of(left, top, right, bottom);
    }

    private boolean sessionOpen() {
        return windowOpen() || speedupVisible();
    }

    private boolean windowOpen() {
        ImageSearchResultData title = templateSearchHelper.locatePattern(
                TemplatesEnum.HEAL_INJURED_TITLE, TITLE_SEARCH);
        return title != null && title.isFound();
    }

    private boolean waitForWindow() {
        for (int attempt = 1; attempt <= 6; attempt++) {
            if (windowOpen()) {
                return true;
            }
            if (speedupVisible()) {
                return false;
            }
            sleepTask(400L);
        }
        return windowOpen();
    }

    private boolean speedupVisible() {
        ImageSearchResultData speedup = templateSearchHelper.locatePattern(
                TemplatesEnum.HEAL_INJURED_SPEEDUP, SPEEDUP_SEARCH);
        return speedup != null && speedup.isFound();
    }

    private boolean speedupVisibleDuringBurst() {
        ImageSearchResultData speedup = templateSearchHelper.locatePattern(
                TemplatesEnum.HEAL_INJURED_SPEEDUP, SPEEDUP_BURST_SEARCH);
        return speedup != null && speedup.isFound();
    }

    private ImageSearchResultData locateCancelMinus() {
        ImageSearchResultData minus = templateSearchHelper.locatePattern(
                TemplatesEnum.HEAL_INJURED_CANCEL, CANCEL_SEARCH);
        return minus != null && minus.isFound() ? minus : null;
    }

    private boolean healingVisible() {
        ImageSearchResultData healing = templateSearchHelper.locatePattern(
                TemplatesEnum.HEAL_INJURED_HEALING, HEALING_SEARCH);
        return healing != null && healing.isFound();
    }

    private Duration readHealTimer() {
        return durationHelper.attemptRecognition(
                TIMER_AREA.topLeft(),
                TIMER_AREA.bottomRight(),
                3,
                150L,
                CommonOCRSettings.MARCH_QUEUE_TIMER_SETTINGS,
                GameTimeUtils::isAcceptedFormat,
                GameTimeUtils::parseDuration);
    }

    private Duration readIdleHealTimer() {
        return durationHelper.attemptRecognition(
                IDLE_TIMER_AREA.topLeft(),
                IDLE_TIMER_AREA.bottomRight(),
                3,
                150L,
                CommonOCRSettings.MARCH_QUEUE_TIMER_SETTINGS,
                GameTimeUtils::isAcceptedFormat,
                GameTimeUtils::parseDuration);
    }

    private String readConfirmText() {
        return stringHelper.attemptRecognition(
                CONFIRM_TEXT_AREA.topLeft(),
                CONFIRM_TEXT_AREA.bottomRight(),
                2,
                120L,
                CommonOCRSettings.HEAL_INJURED_BUTTON_SETTINGS,
                text -> text != null && !text.isBlank(),
                text -> text);
    }

    private boolean enabled() {
        return dev.frostguard.api.runtime.HealOnlyMode.enabled()
                && Boolean.TRUE.equals(
                profile.getConfig(ConfigurationKeyEnum.HEAL_INJURED_BOOL, Boolean.class));
    }

    private void clearTapLock() {
        HealInjuredTapLock.clear(profile.getId());
    }

    private void interruptTapLock() {
        HealInjuredTapLock.clear(profile.getId());
        logInfo("Heal Injured interrupted — next Heal/Help tap will use a new point");
    }

    private void scheduleClosedWindowCheck() {
        setRecurring(true);
        LocalDateTime next = nextCheckAt(LocalDateTime.now());
        rescheduleExact(next);
        logInfo("Heal Injured window is closed — next check at " + next.toLocalTime());
    }

    private void scheduleNextCheck(String reason) {
        setRecurring(true);
        LocalDateTime next = nextCheckAt(LocalDateTime.now());
        rescheduleExact(next);
        logInfo("Heal Injured next check at " + next.toLocalTime() + " (" + reason + ")");
    }

    private void scheduleRetry(String reason) {
        setRecurring(true);
        LocalDateTime next = nextCheckAt(LocalDateTime.now());
        rescheduleExact(next);
        logWarning("Heal Injured retry at " + next.toLocalTime()
                + " because " + reason + "; " + RETRY_FALLBACK);
    }

    private String diagnosticSnapshot(String type) {
        return TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "healinjured", type);
    }

    private static String formatTimer(Duration remaining) {
        long seconds = remaining.getSeconds();
        return String.format(Locale.ROOT, "%02d:%02d:%02d",
                seconds / 3600, (seconds % 3600) / 60, seconds % 60);
    }
}
