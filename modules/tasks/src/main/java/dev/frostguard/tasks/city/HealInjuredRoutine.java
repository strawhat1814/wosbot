package dev.frostguard.tasks.city;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Locale;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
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
 * Heal and Help share the right dialog button. One random pixel inside that
 * button is locked and reused until the dialog closes or the bot stops.
 * Healing is finished with alliance Help. After one opening screenshot, the
 * locked pixel is tapped in a burst with no screenshot between those taps.
 * Troop Healing Speedup spends speedups, so that window is left with one ESC.
 * A second ESC would close Heal Injured. After Help is used up, the timed heal
 * is cancelled and the routine waits for the operator to lower the troop
 * counts. Finish, Use, and Quick Use are never tapped.
 */
public class HealInjuredRoutine extends DelayedTask {

    static final int POLL_MINUTES = 1;
    static final int INSTANT_SECONDS = 5;
    static final int RAPID_BURST = 24;
    static final int RAPID_DELAY_MS = 40;
    static final Duration DIALOG_WATCH_LIMIT = Duration.ofHours(2);
    static final Duration OPERATOR_WAIT_LIMIT = Duration.ofMinutes(15);
    static final String RETRY_FALLBACK =
            "fallback retry; outcome is a fallback, not a completed heal";

    private static final long SETTLE_MS = 400L;
    private static final long AFTER_CANCEL_MS = 900L;
    private static final int MISSING_BUTTON_FRAMES = 3;

    /** Title measured on a 720x1280 Heal Injured frame. */
    private static final AreaData TITLE_AREA = AreaData.of(180, 200, 540, 310);
    private static final AreaData HEALING_AREA = AreaData.of(100, 730, 280, 810);
    private static final AreaData CANCEL_AREA = AreaData.of(540, 720, 640, 810);
    private static final AreaData TIMER_AREA = AreaData.of(390, 746, 548, 782);
    /** Idle Heal button estimated timer on a 720x1280 frame. */
    private static final AreaData IDLE_TIMER_AREA = AreaData.of(534, 846, 666, 886);
    /**
     * Shared Heal/Help interior measured on idle and healing 720x1280 frames.
     * Help sits slightly inset from Heal, so the locked pixel stays in the overlap.
     */
    static final AreaData HEAL_HELP_BUTTON_AREA = AreaData.of(554, 826, 608, 854);
    private static final AreaData HEAL_HELP_SEARCH_AREA = AreaData.of(490, 800, 685, 905);
    private static final AreaData CONFIRM_TEXT_AREA = AreaData.of(120, 400, 600, 780);
    private static final AreaData CONFIRM_TAP_AREA = AreaData.of(250, 680, 470, 770);
    /** Troop Healing Speedup title measured on a live 720x1280 frame. */
    private static final AreaData SPEEDUP_AREA = AreaData.of(60, 200, 520, 360);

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

    private static final SearchConfig SPEEDUP_SEARCH = SearchConfig.builder()
            .withMaxAttempts(2)
            .withDelay(80L)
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
        Instant deadline = Instant.now().plus(DIALOG_WATCH_LIMIT);
        int missingButtons = 0;
        boolean waitingForOperator = false;
        try {
            while (Instant.now().isBefore(deadline)) {
                checkPreemption();
                RawImageData frame = captureFrame();
                if (frame == null) {
                    logWarning("Heal Injured capture failed; " + diagnosticSnapshot("capture-failed"));
                    scheduleRetry("dialog capture failed");
                    retryScheduled = true;
                    return;
                }
                if (speedupOn(frame)) {
                    if (!handleSpeedupWindow()) {
                        retryScheduled = sessionOpen();
                        return;
                    }
                    waitingForOperator = true;
                    missingButtons = 0;
                    continue;
                }
                if (!titleOn(frame)) {
                    clearTapLock();
                    logInfo("Heal Injured closed — stopping");
                    return;
                }
                if (waitingForOperator) {
                    if (operatorCountsReady()) {
                        waitingForOperator = false;
                        logInfo("Heal Injured troop counts now fit the instant window — tapping Heal");
                    } else {
                        sleepTask(SETTLE_MS);
                        continue;
                    }
                }
                ImageSearchResultData button = healOrHelpOn(frame);
                if (button == null) {
                    missingButtons++;
                    if (missingButtons >= MISSING_BUTTON_FRAMES && healingOn(frame)) {
                        logInfo("Heal Injured Help is gone — cancel and wait for lower troop counts");
                        if (!cancelAndWaitForOperator()) {
                            retryScheduled = sessionOpen();
                            return;
                        }
                        waitingForOperator = true;
                        missingButtons = 0;
                        continue;
                    }
                    sleepTask(SETTLE_MS);
                    continue;
                }
                missingButtons = 0;
                tapLockedHealHelpBurst();
            }
            logWarning("Heal Injured still open after " + DIALOG_WATCH_LIMIT.toHours()
                    + " hours; " + diagnosticSnapshot("watch-limit"));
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
        if (match == null || !match.isFound()) {
            return HEAL_HELP_BUTTON_AREA;
        }
        return HEAL_HELP_BUTTON_AREA;
    }

    static PointData randomButtonPoint() {
        return TapJitterPolicy.sampleInsideUniform(HEAL_HELP_BUTTON_AREA);
    }

    static boolean instantTimer(Duration remaining) {
        return remaining != null && remaining.getSeconds() <= INSTANT_SECONDS;
    }

    private boolean handleSpeedupWindow() {
        logInfo("Heal Injured speedup window — ESC once, cancel, and wait for lower troop counts");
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
        return cancelAndWaitForOperator();
    }

    private boolean cancelAndWaitForOperator() {
        if (healingVisible() || locateCancelMinus() != null) {
            if (!cancelTimedHeal()) {
                logWarning("Heal Injured cancel did not clear the timer; "
                        + diagnosticSnapshot("cancel-failed"));
                scheduleRetry("cancel did not clear the healing timer");
                return false;
            }
            if (!waitForWindow()) {
                logWarning("Heal Injured dialog did not return after cancel; "
                        + diagnosticSnapshot("cancel-dialog"));
                scheduleRetry("dialog missing after cancel");
                return false;
            }
        }
        logInfo("Heal Injured waiting for troop counts to be reduced");
        Instant deadline = Instant.now().plus(OPERATOR_WAIT_LIMIT);
        while (Instant.now().isBefore(deadline)) {
            checkPreemption();
            if (!windowOpen()) {
                return true;
            }
            if (operatorCountsReady()) {
                return true;
            }
            sleepTask(SETTLE_MS);
        }
        logWarning("Heal Injured troop counts were still too high after waiting; "
                + diagnosticSnapshot("counts-wait"));
        scheduleRetry("troop counts still too high");
        return false;
    }

    private boolean operatorCountsReady() {
        if (healingVisible()) {
            return instantTimer(readHealTimer());
        }
        return instantTimer(readIdleHealTimer());
    }

    private void tapLockedHealHelpBurst() {
        PointData locked = HealInjuredTapLock.current(profile.getId());
        if (locked == null || !insideHealHelpButton(locked)) {
            locked = randomButtonPoint();
            HealInjuredTapLock.remember(profile.getId(), locked);
            logInfo("Heal Injured locked Heal/Help tap at "
                    + locked.getX() + "," + locked.getY());
        }
        // One screenshot already confirmed Heal or Help. The burst itself does
        // not capture again, so the same pixel can be tapped quickly.
        tapNear(locked, 0, RAPID_BURST, RAPID_DELAY_MS);
    }

    private RawImageData captureFrame() {
        checkPreemption();
        try {
            return emuManager.captureScreen(EMULATOR_NUMBER);
        } catch (RuntimeException ex) {
            logWarning("Heal Injured screencap failed: " + ex.getMessage());
            return null;
        }
    }

    private boolean titleOn(RawImageData frame) {
        return found(frame, TemplatesEnum.HEAL_INJURED_TITLE, TITLE_AREA, 85);
    }

    private boolean speedupOn(RawImageData frame) {
        return found(frame, TemplatesEnum.HEAL_INJURED_SPEEDUP, SPEEDUP_AREA, 85);
    }

    private boolean healingOn(RawImageData frame) {
        return found(frame, TemplatesEnum.HEAL_INJURED_HEALING, HEALING_AREA, 80);
    }

    private ImageSearchResultData healOrHelpOn(RawImageData frame) {
        ImageSearchResultData heal = match(frame, TemplatesEnum.HEAL_INJURED_HEAL_BUTTON,
                HEAL_HELP_SEARCH_AREA, 85);
        if (heal != null && heal.isFound()) {
            return heal;
        }
        ImageSearchResultData help = match(frame, TemplatesEnum.HEAL_INJURED_HELP_BUTTON,
                HEAL_HELP_SEARCH_AREA, 85);
        if (help != null && help.isFound()) {
            return help;
        }
        return null;
    }

    private boolean found(RawImageData frame, TemplatesEnum template, AreaData area, double threshold) {
        ImageSearchResultData match = match(frame, template, area, threshold);
        return match != null && match.isFound();
    }

    private ImageSearchResultData match(RawImageData frame, TemplatesEnum template,
                                       AreaData area, double threshold) {
        return emuManager.locatePattern(
                EMULATOR_NUMBER, frame, template,
                area.topLeft(), area.bottomRight(), threshold);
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
}
