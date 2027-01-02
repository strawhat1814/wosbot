package dev.frostguard.tasks.combat;

import static dev.frostguard.api.configs.ConfigurationKeyEnum.BEAR_TRAP_ACTIVE_PETS_BOOL;
import static dev.frostguard.api.configs.ConfigurationKeyEnum.BEAR_TRAP_CALL_RALLY_BOOL;
import static dev.frostguard.api.configs.ConfigurationKeyEnum.BEAR_TRAP_JOIN_FLAG_INT;
import static dev.frostguard.api.configs.ConfigurationKeyEnum.BEAR_TRAP_JOIN_RALLY_BOOL;
import static dev.frostguard.api.configs.ConfigurationKeyEnum.BEAR_TRAP_NUMBER_INT;
import static dev.frostguard.api.configs.ConfigurationKeyEnum.BEAR_TRAP_OWN_RALLY_START_DELAY_SEC;
import static dev.frostguard.api.configs.ConfigurationKeyEnum.BEAR_TRAP_PREPARATION_TIME_INT;
import static dev.frostguard.api.configs.ConfigurationKeyEnum.BEAR_TRAP_RALLY_FLAG_INT;
import static dev.frostguard.api.configs.ConfigurationKeyEnum.BEAR_TRAP_RECALL_TROOPS_BOOL;
import static dev.frostguard.api.configs.TemplatesEnum.ALLIANCE_TERRITORY_BUTTON;
import static dev.frostguard.api.configs.TemplatesEnum.ALLIANCE_WAR_BUTTON;
import static dev.frostguard.api.configs.TemplatesEnum.ALLIANCE_WAR_TITLE;
import static dev.frostguard.api.configs.TemplatesEnum.BEAR_DEPLOY_BUTTON;
import static dev.frostguard.api.configs.TemplatesEnum.BEAR_HUNT_IS_RUNNING;
import static dev.frostguard.api.configs.TemplatesEnum.BEAR_JOIN_PLUS_ICON;
import static dev.frostguard.api.configs.TemplatesEnum.BEAR_RALLY_BUTTON;
import static dev.frostguard.api.configs.TemplatesEnum.GAME_HOME_PETS;
import static dev.frostguard.api.configs.TemplatesEnum.GAME_HOME_WAR;
import static dev.frostguard.api.configs.TemplatesEnum.MARCHES_AREA_RECALL_BUTTON;
import static dev.frostguard.api.configs.TemplatesEnum.MARCHES_AREA_SPEEDUP_BUTTON;
import static dev.frostguard.api.configs.TemplatesEnum.MARCHES_AREA_VIEW_BUTTON;
import static dev.frostguard.api.configs.TemplatesEnum.RALLY_HOLD_BUTTON;
import static dev.frostguard.api.configs.TemplatesEnum.RALLY_TROOP_TRAINING_BUTTON;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.ThreadLocalRandom;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.FormationSlots;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.api.stats.StatisticsCategories;
import dev.frostguard.engine.helper.BearTrapHelper;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.schedule.BearBSession;
import dev.frostguard.engine.schedule.BearBSessionStore;
import dev.frostguard.engine.schedule.BearBTiming;
import dev.frostguard.engine.schedule.BearTrapParticipationSchedule;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.schedule.TaskQueue;
import dev.frostguard.engine.service.BotOcrEngine;
import dev.frostguard.engine.service.ConfigService;
import dev.frostguard.engine.service.ScheduleService;
import dev.frostguard.engine.service.StatisticsService;
import dev.frostguard.engine.service.TelegramBotService;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.convert.RegexNumberParser;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;
import dev.frostguard.vision.ocr.ResilientOcrExecutor;

/**
 * Shared Bear B mechanics for Own Rally and Join short tasks.
 */
abstract class AbstractBearBRoutine extends DelayedTask {

    private static final int TRAP_DURATION_MINUTES = 30;
    private static final int TEMPLATE_RETRIES = 3;
    private static final int TEMPLATE_RETRIES_EXTENDED = 5;
    private static final int TEMPLATE_RETRIES_MAX = 10;
    private static final int MAX_GATHER_RECALL_ATTEMPTS = 120;
    private static final int INSIDE_RETRY_SECONDS = 20;
    private static final int WAR_TITLE_THRESHOLD = 90;
    private static final int WAR_TITLE_RETRIES = 2;
    private static final int JOIN_TRAINING_THRESHOLD = 85;
    private static final int JOIN_DEPLOY_THRESHOLD = 90;
    private static final long JOIN_POLL_INTERVAL_MS = 50L;
    private static final long JOIN_FORMATION_POLL_TIMEOUT_MS = 900L;
    private static final long JOIN_CONFIRM_POLL_TIMEOUT_MS = 800L;
    // After Solo→Rally the first capture can still be the old list; one extra
    // frame is enough for the Rally tab to paint without a timed wait.
    private static final int POST_REFRESH_SCAN_FRAMES = 2;
    // A slower drag limits fling so the list moves about one card and stops.
    private static final int WAR_SCROLL_DRAG_MS = 400;
    private static final long WAR_SCROLL_SETTLE_MS = 250L;
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");

    private static final PointData ALLIANCE_BUTTON_TL = new PointData(493, 1187);
    private static final PointData ALLIANCE_BUTTON_BR = new PointData(561, 1240);
    private static final PointData SPECIAL_BUILDINGS_TL = new PointData(460, 110);
    private static final PointData SPECIAL_BUILDINGS_BR = new PointData(560, 130);
    private static final PointData BEAR_TRAP_1_GO_TL = new PointData(570, 350);
    private static final PointData BEAR_TRAP_1_GO_BR = new PointData(620, 370);
    private static final PointData BEAR_TRAP_2_GO_TL = new PointData(570, 530);
    private static final PointData BEAR_TRAP_2_GO_BR = new PointData(620, 550);
    private static final PointData BEAR_CENTER = new PointData(370, 507);
    private static final PointData PET_RAZORBACK_TL = new PointData(100, 410);
    private static final PointData PET_RAZORBACK_BR = new PointData(160, 460);
    private static final PointData PET_QUICK_USE_TL = new PointData(120, 1070);
    private static final PointData PET_QUICK_USE_BR = new PointData(280, 1100);
    private static final PointData PET_USE_TL = new PointData(460, 800);
    private static final PointData PET_USE_BR = new PointData(550, 830);
    private static final PointData AUTOJOIN_TL = new PointData(260, 1200);
    private static final PointData AUTOJOIN_BR = new PointData(450, 1240);
    private static final PointData AUTOJOIN_STOP_TL = new PointData(120, 1070);
    private static final PointData AUTOJOIN_STOP_BR = new PointData(240, 1110);
    private static final PointData RECALL_CONFIRM_TL = new PointData(446, 780);
    private static final PointData RECALL_CONFIRM_BR = new PointData(578, 800);
    private static final PointData MARCH_TIME_TL = new PointData(504, 1134);
    private static final PointData MARCH_TIME_BR = new PointData(622, 1162);

    private static final OcrSettingsData FREE_MARCHES_OCR = OcrSettingsData.assembler()
            .charWhitelist("0123456789/")
            .stripBackground(true)
            .setTextColor(new Color(253, 253, 253))
            .build();

    protected int trapNumber = 1;
    protected int trapPreparationTime = 10;
    protected int ownRallyFlag = 1;
    protected int ownStartDelaySec = 0;
    protected boolean callOwnRally;
    protected boolean joinRally;
    protected boolean usePets;
    protected boolean recallTroops;
    protected LocalDateTime referenceTrapTime;
    protected List<Integer> joinFlags = new ArrayList<>();
    protected int currentJoinFlagIndex;
    protected ResilientOcrExecutor<Duration> durationHelper;
    protected BearBSession session;

    protected AbstractBearBRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

    @Override
    protected boolean acceptsInjections() {
        return false;
    }

    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.WORLD;
    }

    @Override
    public boolean consumesStamina() {
        return false;
    }

    @Override
    public boolean provideDailyMissionProgress() {
        return false;
    }

    protected void hydrateConfiguration() {
        this.trapNumber = resolveConfigInt(BEAR_TRAP_NUMBER_INT, 1);
        if (trapNumber != 2) {
            trapNumber = 1;
        }
        this.referenceTrapTime = resolveConfigDateTime(BearTrapParticipationSchedule.scheduleKey(trapNumber));
        this.trapPreparationTime = resolveConfigInt(BEAR_TRAP_PREPARATION_TIME_INT, 10);
        this.callOwnRally = resolveConfigBoolean(BEAR_TRAP_CALL_RALLY_BOOL, false);
        this.joinRally = resolveConfigBoolean(BEAR_TRAP_JOIN_RALLY_BOOL, false);
        this.usePets = resolveConfigBoolean(BEAR_TRAP_ACTIVE_PETS_BOOL, false);
        this.recallTroops = resolveConfigBoolean(BEAR_TRAP_RECALL_TROOPS_BOOL, false);
        this.ownRallyFlag = resolveConfigInt(BEAR_TRAP_RALLY_FLAG_INT, 1);
        this.ownStartDelaySec = Math.max(0, resolveConfigInt(BEAR_TRAP_OWN_RALLY_START_DELAY_SEC, 0));
        this.joinFlags = decodeJoinFlags();
        this.currentJoinFlagIndex = 0;
    }

    protected boolean ensureWindowSession() {
        if (referenceTrapTime == null) {
            logWarning(logLine("Reference trap time not configured"));
            return false;
        }
        BearTrapHelper.WindowResult window = resolveWindowState();
        if (window.getState() != BearTrapHelper.WindowState.INSIDE) {
            return false;
        }
        LocalDateTime windowEnd = LocalDateTime.ofInstant(window.getCurrentWindowEnd(), ZoneOffset.UTC);
        LocalDateTime activation = windowEnd.minusMinutes(TRAP_DURATION_MINUTES);
        LocalDateTime end = activation.plusMinutes(TRAP_DURATION_MINUTES);
        session = BearBSessionStore.require(
                profile.getId(),
                trapNumber,
                activation,
                end,
                end.toInstant(ZoneOffset.UTC));
        return true;
    }

    protected boolean windowStillOpen() {
        return session != null && Instant.now().isBefore(session.windowEndInstant());
    }

    protected long secondsRemaining() {
        if (session == null) {
            return 0;
        }
        return Math.max(0, ChronoUnit.SECONDS.between(Instant.now(), session.windowEndInstant()));
    }

    protected void rescheduleInsideWindow(int delaySeconds) {
        LocalDateTime wake = LocalDateTime.now().plusSeconds(Math.max(1, delaySeconds));
        if (session != null) {
            LocalDateTime endLocal = LocalDateTime.ofInstant(session.windowEndInstant(), ZoneId.systemDefault());
            if (wake.isAfter(endLocal)) {
                wake = endLocal;
            }
        }
        reschedule(wake);
    }

    protected void finishWindowAndParkNext() {
        if (session != null && session.markEndReported()) {
            notifyTelegram("Bear B ended — " + profile.getName()
                    + ": own " + session.ownCalled()
                    + ", joined " + session.joinsOk()
                    + ", failed joins " + session.joinsFailed());
            requeueDisabledTasks();
        }
        if (session != null) {
            BearBSessionStore.clear(profile.getId());
            session = null;
        }
        deferToNextWindow();
    }

    protected void deferToNextWindow() {
        if (referenceTrapTime == null) {
            reschedule(LocalDateTime.now().plusHours(48));
            return;
        }
        BearTrapHelper.WindowResult result = resolveWindowState();
        LocalDateTime nextWindowStart = LocalDateTime.ofInstant(
                result.getNextWindowStart(), ZoneId.systemDefault());
        LocalDateTime nextWindowStartUtc = LocalDateTime.ofInstant(
                result.getNextWindowStart(), ZoneOffset.UTC);
        logInfo(logLine("Planning next Bear B for (UTC): " + nextWindowStartUtc.format(DISPLAY)));
        rescheduleExact(nextWindowStart);
        LocalDateTime nextActivation = nextWindowStartUtc.plusMinutes(trapPreparationTime);
        ConfigService.obtain().writeAccountSetting(
                profile,
                BearTrapParticipationSchedule.scheduleKey(trapNumber),
                nextActivation.format(DISPLAY));
    }

    protected void maybeWarnPrep(long secondsUntilActivation) {
        if (session == null || !session.markPrepWarned()) {
            return;
        }
        long minutes = Math.max(0, (secondsUntilActivation + 59) / 60);
        notifyTelegram("Bear B prep — " + profile.getName()
                + ": trap " + trapNumber
                + ", activates in " + minutes + "m");
    }

    protected void runPreparationIfNeeded() {
        if (session == null || session.isPrepDone()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        long secondsUntilActivation = ChronoUnit.SECONDS.between(now, session.activationUtc());
        maybeWarnPrep(Math.max(0, secondsUntilActivation));
        logInfo(logLine("Preparing for Bear Trap event..."));
        disableAutojoin();
        if (recallTroops) {
            logInfo(logLine("Recalling gather troops..."));
            recallGatherTroops();
        }
        if (usePets) {
            logInfo(logLine("Activating pets..."));
            enablePets();
        }
        logInfo(logLine("Moving camera to Bear Trap " + trapNumber));
        reachBearTrap(trapNumber);
        sleepTask(1000);
        session.markPrepDone();
        now = LocalDateTime.now(ZoneOffset.UTC);
        secondsUntilActivation = ChronoUnit.SECONDS.between(now, session.activationUtc());
        if (secondsUntilActivation > 0) {
            logInfo(logLine("Waiting for trap auto-activation in " + secondsUntilActivation + "s"));
            sleepTask(secondsUntilActivation * 1000L + 2000L);
        }
    }

    protected boolean ownStartDelayElapsed() {
        if (session == null || ownStartDelaySec <= 0) {
            return true;
        }
        long sinceActivation = ChronoUnit.SECONDS.between(session.activationUtc(), LocalDateTime.now(ZoneOffset.UTC));
        return sinceActivation >= ownStartDelaySec;
    }

    protected int secondsUntilOwnStartDelay() {
        if (session == null || ownStartDelaySec <= 0) {
            return 0;
        }
        long sinceActivation = ChronoUnit.SECONDS.between(session.activationUtc(), LocalDateTime.now(ZoneOffset.UTC));
        return (int) Math.max(0, ownStartDelaySec - sinceActivation);
    }

    protected boolean shouldLaunchOwnNow() {
        if (!callOwnRally || session == null || session.isOwnStoppedForCutoff()) {
            return false;
        }
        OptionalLong march = session.lockedMarchSeconds();
        if (BearBTiming.shouldStopOwn(secondsRemaining(), march)) {
            session.markOwnStoppedForCutoff();
            logInfo(logLine("Own rally cutoff reached; join continues until window end"));
            return false;
        }
        Instant now = Instant.now();
        if (now.isBefore(session.nextOwnAt()) || now.isBefore(session.ownBusyUntil())) {
            return false;
        }
        return ownStartDelayElapsed();
    }

    protected void initializeOcr() {
        BotOcrEngine provider = new BotOcrEngine(emuManager, EMULATOR_NUMBER);
        this.durationHelper = new ResilientOcrExecutor<>(provider);
    }

    /**
     * @return march seconds when deploy succeeded; empty when failed; empty+indefinite when read failed but deploy ok uses unlocked
     */
    protected OptionalLong deployOwnRally() {
        logInfo(logLine("Calling own rally..."));
        if (!navigateToBearForOwn()) {
            logError(logLine("Could not reach Bear Trap for own rally"));
            return OptionalLong.empty();
        }
        tapInside(BEAR_CENTER, BEAR_CENTER, 1, 200);
        sleepTask(500);

        ImageSearchResultData rallyButton = templateSearchHelper.locatePattern(
                BEAR_RALLY_BUTTON,
                SearchConfig.builder().withThreshold(80).withMaxAttempts(TEMPLATE_RETRIES_MAX).build());
        if (!rallyButton.isFound()) {
            logError(logLine("Rally button not detected"));
            return OptionalLong.empty();
        }
        logInfo(logLine("Entering rally menu..."));
        tapInside(rallyButton.getPoint(), rallyButton.getPoint(), 1, 200);
        sleepTask(500);

        ImageSearchResultData hold = templateSearchHelper.locatePattern(
                RALLY_HOLD_BUTTON,
                SearchConfig.builder().withThreshold(90).withMaxAttempts(TEMPLATE_RETRIES_MAX).build());
        if (!hold.isFound()) {
            logError(logLine("Hold Rally button not detected"));
            return OptionalLong.empty();
        }
        tapInside(hold.getPoint(), hold.getPoint(), 1, 200);
        sleepTask(300);

        if (!marchHelper.selectFlag(ownRallyFlag)) {
            logWarning(logLine("Configured rally formation #" + ownRallyFlag + " unavailable; cancelling own"));
            pressBack();
            return OptionalLong.empty();
        }

        long marchSeconds = scanMarchTime();
        boolean definite = marchSeconds > 0;
        if (!definite) {
            logWarning(logLine("Could not read definite march time; will re-read on next own"));
            marchSeconds = BearBTiming.UNKNOWN_MARCH_FALLBACK_SECONDS;
        }

        ImageSearchResultData deploy = templateSearchHelper.locatePattern(
                BEAR_DEPLOY_BUTTON,
                SearchConfig.builder().withThreshold(90).withMaxAttempts(TEMPLATE_RETRIES_MAX).build());
        if (!deploy.isFound()) {
            logWarning(logLine("Deploy button not detected after selecting flag"));
            pressBack();
            return OptionalLong.empty();
        }
        tapInside(deploy);
        sleepTask(500);
        logInfo(logLine("Own rally deployed. March time: " + marchSeconds + "s definite=" + definite));
        if (definite && session != null) {
            session.lockMarchSeconds(marchSeconds);
        }
        return OptionalLong.of(marchSeconds);
    }

    /**
     * Prefer the running-Bear HUD icon; fall back to today's Alliance→Trap path when missing.
     */
    protected boolean navigateToBearForOwn() {
        ImageSearchResultData hud = templateSearchHelper.locatePattern(
                BEAR_HUNT_IS_RUNNING,
                SearchConfig.builder().withThreshold(85).withMaxAttempts(TEMPLATE_RETRIES).build());
        if (hud.isFound()) {
            logInfo(logLine("Bear HUD icon found; tapping to center trap"));
            tapInside(hud);
            sleepTask(1200);
            return true;
        }
        logInfo(logLine("Bear HUD missing; falling back to Alliance→Trap"));
        return reachBearTrap(trapNumber);
    }

    protected void markOwnSuccess(long marchSeconds) {
        StatisticsService.obtain().addToCounter(
                profile, StatisticsCategories.BEAR_TRAP_OWN_RALLIES, 1);
        if (session == null) {
            return;
        }
        session.incrementOwnCalled();
        Instant now = Instant.now();
        OptionalLong locked = session.lockedMarchSeconds();
        OptionalLong forCycle = locked.isPresent() ? locked : OptionalLong.of(marchSeconds);
        int cycle = BearBTiming.ownCycleSeconds(forCycle);
        session.setOwnBusyUntil(now.plusSeconds(cycle));
        session.setNextOwnAt(now.plusSeconds(cycle));
    }

    private JoinAttemptResult attemptJoinOneRally(ImageSearchResultData plusIcon) {
        if (plusIcon == null) {
            logWarning(logLine("Zero joinable rallies detected (plus icon not present)"));
            return JoinAttemptResult.SOFT_FAIL;
        }

        int selectedFlag = resolveNextJoinFlag();
        logInfo(logLine("Joining rally with flag #" + selectedFlag + " (rotation: " + joinFlags + ")"));
        tapInside(plusIcon.getPoint(), plusIcon.getPoint(), 1, 100);
        pollJoinFormationFrame();

        if (!marchHelper.selectFlag(selectedFlag)) {
            // Leave the formation sheet only; Solo→Rally will try the next list row.
            // Do not treat this as end-of-visit — often means no usable slot/row yet.
            logWarning(logLine("Configured join formation #" + selectedFlag
                    + " unavailable; dismissing sheet and continuing Solo→Rally"));
            pressBack();
            sleepTask(300);
            return JoinAttemptResult.SOFT_FAIL;
        }

        RawImageData formation = pollJoinFormationFrame();
        if (formation == null) {
            formation = emuManager.captureScreen(EMULATOR_NUMBER);
        }
        if (deploymentHelper.hasNoDeployableTroops(formation)) {
            logWarning(logLine("No deployable troops on join formation; aborting"));
            abortJoinFormationScreen();
            return JoinAttemptResult.SOFT_FAIL;
        }

        ImageSearchResultData deploy = locateJoinDeploy(formation);
        if (deploy == null || !deploy.isFound()) {
            logWarning(logLine("Deploy button not detected after selecting flag."));
            abortJoinFormationScreen();
            return JoinAttemptResult.SOFT_FAIL;
        }
        tapInside(deploy);

        // A successful join returns to the War list. Deploy disappearing alone is
        // not enough: that also happens when War is closed onto World.
        if (pollJoinConfirmed()) {
            logInfo(logLine("Rally join confirmed by War title after Deploy"));
            return JoinAttemptResult.JOINED;
        }
        if (deploymentHelper.isMarchQueueFull()) {
            logWarning(logLine("March queue full after Deploy; aborting join"));
            abortJoinFormationScreen();
            return JoinAttemptResult.MARCH_QUEUE_FULL;
        }
        if (deploymentHelper.isSameTargetDialog()) {
            logWarning(logLine("Same-target dialog after Deploy; aborting join"));
            abortJoinFormationScreen();
            return JoinAttemptResult.SOFT_FAIL;
        }
        ImageSearchResultData stillDeploy = locateJoinDeploy(emuManager.captureScreen(EMULATOR_NUMBER));
        if (stillDeploy != null && stillDeploy.isFound()) {
            logWarning(logLine("Deploy still present after tap — rally likely filled; aborting to try another"));
            abortJoinFormationScreen();
            return JoinAttemptResult.SOFT_FAIL;
        }
        logWarning(logLine("Deploy left the formation screen, but War title was not confirmed"));
        return JoinAttemptResult.SOFT_FAIL;
    }

    private enum JoinAttemptResult {
        JOINED,
        SOFT_FAIL,
        MARCH_QUEUE_FULL
    }

    /** Mode A-style: one join attempt this visit; Join's 5s reschedule retries OCR. */
    private static final int UNREAD_FREE_MARCHES_FALLBACK = 1;

    /**
     * Reads free marches from the World HUD fraction.
     * Unreadable → {@link #UNREAD_FREE_MARCHES_FALLBACK} so Join is not starved.
     */
    protected int inspectFreeMarches() {
        checkPreemption();
        emuManager.captureScreen(EMULATOR_NUMBER);
        AreaData marches = CommonGameAreas.WORLD_FREE_MARCHES_OCR;
        PointData tl = marches.topLeft();
        PointData br = marches.bottomRight();
        ResilientOcrExecutor<Integer> frameReader = new ResilientOcrExecutor<>(provider.reusingLastFrame());
        Integer used = frameReader.attemptRecognition(
                tl, br, 5, 10L, FREE_MARCHES_OCR,
                RegexNumberParser::hasFractionSyntax, RegexNumberParser::numerator);
        checkPreemption();
        Integer total = frameReader.attemptRecognition(
                tl, br, 5, 10L, FREE_MARCHES_OCR,
                RegexNumberParser::hasFractionSyntax, RegexNumberParser::denominator);
        if (used != null && total != null && total >= used) {
            int free = total - used;
            logInfo(logLine("Free marches: " + free + " (" + used + "/" + total + ")"));
            return Math.max(0, free);
        }
        logWarning(logLine("Could not read marches; using default free=" + UNREAD_FREE_MARCHES_FALLBACK));
        return UNREAD_FREE_MARCHES_FALLBACK;
    }

    /**
     * Leave the join formation / fail dialog without exiting Alliance War.
     * A blind second Back dumps War onto World, and the following Solo→Rally
     * taps then hit the map instead of the War tabs.
     */
    protected void abortJoinFormationScreen() {
        pressBack();
        sleepTask(300);
        // Dialog-on-formation: first Back closed the dialog only. One more Back
        // still lands on the War list. Never press a third / unconditional second.
        ImageSearchResultData stillDeploy = locateJoinDeploy(emuManager.captureScreen(EMULATOR_NUMBER));
        if (stillDeploy != null && stillDeploy.isFound()) {
            pressBack();
            sleepTask(300);
        }
    }

    protected abstract String logPrefix();

    protected String logLine(String note) {
        return logPrefix() + " | " + note;
    }

    protected int insideRetrySeconds() {
        return INSIDE_RETRY_SECONDS;
    }

    private void notifyTelegram(String text) {
        try {
            TelegramBotService.getInstance().notifyAllowedChat(text);
        } catch (Exception e) {
            logDebug(logLine("Telegram notify skipped: " + e.getMessage()));
        }
    }

    private void requeueDisabledTasks() {
        TaskQueue queue = ScheduleService.obtain().getCoordinator().getQueue(profile.getId());
        if (queue == null) {
            return;
        }
        Boolean gather = profile.getConfig(ConfigurationKeyEnum.GATHER_TASK_BOOL, Boolean.class);
        if (Boolean.TRUE.equals(gather)) {
            queue.runNow(TpDailyTaskEnum.GATHER_RESOURCES, true);
        }
        Boolean autojoin = profile.getConfig(ConfigurationKeyEnum.ALLIANCE_AUTOJOIN_BOOL, Boolean.class);
        if (Boolean.TRUE.equals(autojoin)) {
            queue.runNow(TpDailyTaskEnum.ALLIANCE_AUTOJOIN, true);
        }
    }

    private BearTrapHelper.WindowResult resolveWindowState() {
        Instant referenceUtc = referenceTrapTime.atZone(ZoneOffset.UTC).toInstant();
        return BearTrapHelper.calculateWindow(referenceUtc, trapPreparationTime);
    }

    private void disableAutojoin() {
        tapInside(ALLIANCE_BUTTON_TL, ALLIANCE_BUTTON_BR);
        sleepTask(3000);
        ImageSearchResultData warButton = templateSearchHelper.locatePattern(
                ALLIANCE_WAR_BUTTON,
                SearchConfig.builder().withThreshold(90).withMaxAttempts(TEMPLATE_RETRIES_EXTENDED).build());
        if (!warButton.isFound()) {
            logError(logLine("Alliance War button not detected to disable autojoin"));
            return;
        }
        tapInside(warButton.getPoint(), warButton.getPoint(), 1, 1000);
        sleepTask(1000);
        tapInside(AUTOJOIN_TL, AUTOJOIN_BR, 1, 1500);
        sleepTask(500);
        tapInside(AUTOJOIN_STOP_TL, AUTOJOIN_STOP_BR, 1, 500);
        sleepTask(500);
        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.ANY);
    }

    private void enablePets() {
        ImageSearchResultData petsButton = templateSearchHelper.locatePattern(
                GAME_HOME_PETS,
                SearchConfig.builder().withThreshold(90).withMaxAttempts(TEMPLATE_RETRIES_EXTENDED).build());
        if (!petsButton.isFound()) {
            logError(logLine("Pets button not detected"));
            return;
        }
        tapInside(petsButton.getPoint(), petsButton.getPoint(), 1, 500);
        sleepTask(1000);
        tapInside(PET_RAZORBACK_TL, PET_RAZORBACK_BR, 1, 500);
        sleepTask(300);
        tapInside(PET_QUICK_USE_TL, PET_QUICK_USE_BR, 1, 500);
        sleepTask(300);
        tapInside(PET_USE_TL, PET_USE_BR, 1, 100);
        sleepTask(500);
        pressBack();
        sleepTask(300);
        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.ANY);
    }

    private void recallGatherTroops() {
        writeProfileSetting(ConfigurationKeyEnum.GATHER_LAST_RECALL_TIME_STRING, LocalDateTime.now().toString());
        for (int attempt = 1; attempt <= MAX_GATHER_RECALL_ATTEMPTS; attempt++) {
            boolean recall = templateSearchHelper.locatePattern(
                    MARCHES_AREA_RECALL_BUTTON,
                    SearchConfig.builder().withThreshold(90).withMaxAttempts(TEMPLATE_RETRIES).build()).isFound();
            boolean view = templateSearchHelper.locatePattern(
                    MARCHES_AREA_VIEW_BUTTON,
                    SearchConfig.builder().withThreshold(90).withMaxAttempts(TEMPLATE_RETRIES).build()).isFound();
            boolean speedup = templateSearchHelper.locatePattern(
                    MARCHES_AREA_SPEEDUP_BUTTON,
                    SearchConfig.builder().withThreshold(90).withMaxAttempts(TEMPLATE_RETRIES).build()).isFound();
            if (!recall && !view && !speedup) {
                logInfo(logLine("Gather troops recalled or none present"));
                return;
            }
            if (recall) {
                ImageSearchResultData recallButton = templateSearchHelper.locatePattern(
                        MARCHES_AREA_RECALL_BUTTON,
                        SearchConfig.builder().withThreshold(90).withMaxAttempts(TEMPLATE_RETRIES).build());
                if (recallButton.isFound()) {
                    tapInside(recallButton.getPoint(), recallButton.getPoint(), 1, 300);
                    sleepTask(300);
                    tapInside(RECALL_CONFIRM_TL, RECALL_CONFIRM_BR, 1, 200);
                    sleepTask(500);
                }
            }
            if (view || speedup) {
                sleepTask(1000);
            }
            sleepTask(200);
        }
        logError(logLine("Gather recall exceeded max attempts"));
    }

    protected boolean reachBearTrap(int number) {
        tapInside(ALLIANCE_BUTTON_TL, ALLIANCE_BUTTON_BR);
        sleepTask(3000);
        ImageSearchResultData territory = templateSearchHelper.locatePattern(
                ALLIANCE_TERRITORY_BUTTON, SearchConfig.builder().withMaxAttempts(1).build());
        if (!territory.isFound()) {
            logError(logLine("Territory button not detected"));
            return false;
        }
        tapInside(territory.getPoint(), territory.getPoint(), 1, 2000);
        sleepTask(1000);
        tapInside(SPECIAL_BUILDINGS_TL, SPECIAL_BUILDINGS_BR, 1, 300);
        sleepTask(500);
        if (number == 1) {
            tapInside(BEAR_TRAP_1_GO_TL, BEAR_TRAP_1_GO_BR, 1, 300);
        } else if (number == 2) {
            tapInside(BEAR_TRAP_2_GO_TL, BEAR_TRAP_2_GO_BR, 1, 300);
        } else {
            return false;
        }
        sleepTask(2000);
        return true;
    }

    protected boolean isAllianceWarUiOpen() {
        ImageSearchResultData title = templateSearchHelper.locatePattern(
                ALLIANCE_WAR_TITLE,
                SearchConfig.builder()
                        .withThreshold(WAR_TITLE_THRESHOLD)
                        .withMaxAttempts(WAR_TITLE_RETRIES)
                        .withArea(CommonGameAreas.ALLIANCE_WAR_TITLE_AREA)
                        .build());
        return title.isFound();
    }

    /**
     * Prove Alliance War is open before any Solo/Rally tap. The home War icon
     * also appears on World, so a missing icon is not treated as War UI.
     */
    protected boolean ensureAllianceWarOpen() {
        boolean titleFound = isAllianceWarUiOpen();
        ImageSearchResultData warButton = ImageSearchResultData.miss();
        if (!titleFound) {
            warButton = templateSearchHelper.locatePattern(
                    GAME_HOME_WAR,
                    SearchConfig.builder().withThreshold(90).withMaxAttempts(1).build());
        }
        AllianceWarUiGuard.State state = AllianceWarUiGuard.decide(titleFound, warButton.isFound());
        if (state == AllianceWarUiGuard.State.OPEN) {
            return true;
        }
        if (state == AllianceWarUiGuard.State.REOPEN) {
            logInfo(logLine("War title missing; re-opening from home War button"));
            tapInside(warButton);
            sleepTask(800);
            if (isAllianceWarUiOpen()) {
                return true;
            }
            logWarning(logLine("War title still missing after re-opening; skipping War tab taps"));
            return false;
        }
        logWarning(logLine("War title and home War button both missing; skipping War tab taps"));
        return false;
    }

    /**
     * Leave Rally (Solo) then return (Rally) so the list rebuilds with the next
     * joinable row on top. Re-tapping Rally alone does not refresh.
     * Solo/Rally taps run only after the War title is confirmed.
     */
    protected boolean refreshWarRallyListViaSoloTab() {
        return refreshWarRallyListViaSoloTab(false);
    }

    protected boolean refreshWarRallyListViaSoloTab(boolean warAlreadyProven) {
        if (!warAlreadyProven && !ensureAllianceWarOpen()) {
            return false;
        }
        logInfo(logLine("Refreshing War list via Solo→Rally tabs"));
        tapInside(CommonGameAreas.ALLIANCE_WAR_SOLO_TAB);
        sleepTask(BearJoinIdleBackoff.soloToRallyDelayMs(ThreadLocalRandom.current().nextDouble()));
        tapInside(CommonGameAreas.ALLIANCE_WAR_RALLY_TAB);
        return true;
    }

    /**
     * Prove War and choose a green {@code +} on the same captured frame.
     * After Solo→Rally, recapture immediately if the Rally list has not painted.
     */
    private WarJoinScan scanWarJoin(boolean afterRefresh, boolean scrolled) {
        int frames = afterRefresh ? POST_REFRESH_SCAN_FRAMES : 1;
        WarJoinScan last = WarJoinScan.closed();
        for (int i = 0; i < frames; i++) {
            last = scanWarJoinFrame(scrolled);
            if (last.plus() != null || last.selection().allTight()) {
                return last;
            }
            // A normal scan can stop when War is gone. After Solo→Rally the first
            // frame can still be mid-switch, so keep the remaining paint capture.
            if (!afterRefresh && !last.warOpen()) {
                return last;
            }
        }
        return last;
    }

    private WarJoinScan scanWarJoinFrame(boolean scrolled) {
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        if (!isAllianceWarUiOpen(frame)) {
            return WarJoinScan.closed();
        }
        return new WarJoinScan(true, findJoinableGreenPlus(frame, scrolled));
    }

    private WarJoinScan scrollWarListAndScan(WarJoinScan before) {
        if (before.selection().allTight()) {
            logInfo(logLine("Every visible rally lacks room for the join march (top has "
                    + before.selection().skipped().fill().get().remaining()
                    + "); scrolling down once"));
        } else {
            logDebug(logLine("No green + visible; scrolling down once"));
        }
        swipe(CommonGameAreas.ALLIANCE_WAR_SCROLL_FROM, CommonGameAreas.ALLIANCE_WAR_SCROLL_TO,
                WAR_SCROLL_DRAG_MS);
        sleepTask(WAR_SCROLL_SETTLE_MS);
        WarJoinScan after = scanWarJoin(false, true);
        if (after.plus() != null) {
            logInfo(logLine("Found joinable rally after scrolling at y=" + after.plus().getPoint().row()));
        } else if (before.selection().allTight() || after.selection().allTight()) {
            logInfo(logLine("No rally with room after scrolling; refreshing instead"));
        }
        return after;
    }

    private boolean isAllianceWarUiOpen(RawImageData frame) {
        ImageSearchResultData title = emuManager.locatePattern(
                EMULATOR_NUMBER,
                frame,
                ALLIANCE_WAR_TITLE,
                CommonGameAreas.ALLIANCE_WAR_TITLE_AREA.topLeft(),
                CommonGameAreas.ALLIANCE_WAR_TITLE_AREA.bottomRight(),
                WAR_TITLE_THRESHOLD);
        return title != null && title.isFound();
    }

    /**
     * Wait until Troop Training or Deploy paints. A timeout still continues:
     * flag selection has its own empty-strip retry.
     */
    private RawImageData pollJoinFormationFrame() {
        long deadline = System.currentTimeMillis() + JOIN_FORMATION_POLL_TIMEOUT_MS;
        RawImageData last = null;
        while (true) {
            checkPreemption();
            last = emuManager.captureScreen(EMULATOR_NUMBER);
            if (isJoinFormationReady(last) || System.currentTimeMillis() >= deadline) {
                return last;
            }
            sleepTask(JOIN_POLL_INTERVAL_MS);
        }
    }

    private boolean pollJoinConfirmed() {
        long deadline = System.currentTimeMillis() + JOIN_CONFIRM_POLL_TIMEOUT_MS;
        while (true) {
            checkPreemption();
            RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
            if (isAllianceWarUiOpen(frame)) {
                return true;
            }
            if (System.currentTimeMillis() >= deadline) {
                return false;
            }
            sleepTask(JOIN_POLL_INTERVAL_MS);
        }
    }

    private boolean isJoinFormationReady(RawImageData frame) {
        if (frame == null) {
            return false;
        }
        ImageSearchResultData training = emuManager.locatePattern(
                EMULATOR_NUMBER,
                frame,
                RALLY_TROOP_TRAINING_BUTTON,
                CommonGameAreas.RALLY_TROOP_TRAINING_AREA.topLeft(),
                CommonGameAreas.RALLY_TROOP_TRAINING_AREA.bottomRight(),
                JOIN_TRAINING_THRESHOLD);
        if (training != null && training.isFound()) {
            return true;
        }
        ImageSearchResultData deploy = locateJoinDeploy(frame);
        return deploy != null && deploy.isFound();
    }

    private ImageSearchResultData locateJoinDeploy(RawImageData frame) {
        if (frame == null) {
            return ImageSearchResultData.miss();
        }
        return emuManager.locatePattern(
                EMULATOR_NUMBER,
                frame,
                BEAR_DEPLOY_BUTTON,
                CommonGameAreas.BEAR_JOIN_DEPLOY_AREA.topLeft(),
                CommonGameAreas.BEAR_JOIN_DEPLOY_AREA.bottomRight(),
                JOIN_DEPLOY_THRESHOLD);
    }

    /**
     * Keep only green {@code +} rows, then skip a top rally that cannot hold
     * the 120,000-troop join when a lower green {@code +} is visible.
     */
    private BearJoinCandidateSelector.Selection findJoinableGreenPlus(RawImageData frame, boolean scrolled) {
        AreaData plusArea = CommonGameAreas.ALLIANCE_WAR_JOIN_PLUS_AREA;
        List<ImageSearchResultData> matches = emuManager.locateAllPatterns(
                EMULATOR_NUMBER,
                frame,
                BEAR_JOIN_PLUS_ICON,
                plusArea.topLeft(),
                plusArea.bottomRight(),
                90,
                8);
        if (matches == null || matches.isEmpty()) {
            return WarJoinScan.NONE;
        }
        BufferedImage colour = ImageConverter.toBufferedImage(frame);
        List<ImageSearchResultData> greens = new ArrayList<>();
        for (ImageSearchResultData match : matches) {
            if (match != null && match.isFound() && match.hasMatchedArea()
                    && BearJoinPlusGate.isJoinableGreen(colour, match.getMatchedArea())) {
                greens.add(match);
            }
        }
        BearJoinCandidateSelector.Selection selection = BearJoinCandidateSelector.select(
                greens, scrolled, plus -> readTroopFill(frame, plus));
        if (selection.plus() != null && selection.skipped() != null) {
            BearRallyTroopFill.Fill top = selection.skipped().fill().get();
            logInfo(logLine("Skipping top rally with "
                    + top.remaining() + " room ("
                    + top.current() + "/" + top.max()
                    + "); joining lower green +"));
        }
        return selection;
    }

    private record WarJoinScan(boolean warOpen, BearJoinCandidateSelector.Selection selection) {
        static final BearJoinCandidateSelector.Selection NONE =
                new BearJoinCandidateSelector.Selection(null, null, false);

        static WarJoinScan closed() {
            return new WarJoinScan(false, NONE);
        }

        ImageSearchResultData plus() {
            return selection.plus();
        }
    }

    private Optional<BearRallyTroopFill.Fill> readTroopFill(RawImageData frame, ImageSearchResultData plus) {
        AreaData area = BearRallyTroopFill.troopsArea(plus);
        try {
            String text = OcrEngine.recognizeText(
                    frame,
                    area.topLeft(),
                    area.bottomRight(),
                    CommonOCRSettings.BEAR_RALLY_TROOP_FILL_SETTINGS);
            return BearRallyTroopFill.parse(text);
        } catch (OcrException e) {
            logDebug(logLine("Troop fill OCR failed: " + e.getMessage()));
            return Optional.empty();
        }
    }

    private long scanMarchTime() {
        Duration marchingTime = durationHelper.attemptRecognition(
                MARCH_TIME_TL, MARCH_TIME_BR, 5, 200L, null,
                GameTimeUtils::isAcceptedFormat, GameTimeUtils::parseDuration);
        return marchingTime != null ? marchingTime.getSeconds() : 0;
    }

    private int resolveNextJoinFlag() {
        if (joinFlags.isEmpty()) {
            return 1;
        }
        int flag = joinFlags.get(currentJoinFlagIndex);
        currentJoinFlagIndex = (currentJoinFlagIndex + 1) % joinFlags.size();
        return flag;
    }

    private List<Integer> decodeJoinFlags() {
        String flagConfig = profile.getConfig(BEAR_TRAP_JOIN_FLAG_INT, String.class);
        List<Integer> flags = new ArrayList<>();
        if (flagConfig != null && !flagConfig.isBlank()) {
            for (String part : flagConfig.split(",")) {
                try {
                    int flag = Integer.parseInt(part.trim());
                    if (FormationSlots.supports(flag)) {
                        flags.add(flag);
                    }
                } catch (NumberFormatException ignored) {
                    logWarning(logLine("Invalid join flag value: " + part));
                }
            }
        }
        if (flags.isEmpty()) {
            flags.add(1);
        }
        flags.sort(Integer::compareTo);
        return flags;
    }

    private boolean resolveConfigBoolean(ConfigurationKeyEnum key, boolean defaultValue) {
        Boolean value = profile.getConfig(key, Boolean.class);
        return value != null ? value : defaultValue;
    }

    private int resolveConfigInt(ConfigurationKeyEnum key, int defaultValue) {
        Integer value = profile.getConfig(key, Integer.class);
        return value != null ? value : defaultValue;
    }

    private LocalDateTime resolveConfigDateTime(ConfigurationKeyEnum key) {
        return profile.getConfig(key, LocalDateTime.class);
    }

    /**
     * Stay on Alliance War: join when +, else Solo→Rally refresh, until Own is due
     * or the trap window ends. Free-march OCR is not used to leave early.
     */
    protected void openWarAndJoinUntilOwnOrWindowEnd() {
        if (!ensureAllianceWarOpen()) {
            logWarning(logLine("War UI not confirmed; skipping join pass"));
            return;
        }
        logInfo(logLine("War title confirmed; joining visible + until Own or window end"));

        boolean afterRefresh = false;
        boolean scrolled = false;
        int consecutiveEmptyRefreshes = 0;
        while (windowStillOpen()) {
            checkPreemption();
            if (callOwnRally && shouldLaunchOwnNow() && session != null && session.shouldJoinYieldToOwn()) {
                logInfo(logLine("Own rally due; leaving War to yield"));
                break;
            }

            WarJoinScan scan = scanWarJoin(afterRefresh, scrolled);
            afterRefresh = false;
            if (!scan.warOpen()) {
                if (!ensureAllianceWarOpen()) {
                    logWarning(logLine("War UI lost during join pass; stopping Solo→Rally"));
                    break;
                }
                scan = scanWarJoin(false, scrolled);
                if (!scan.warOpen()) {
                    logWarning(logLine("War UI lost during join pass; stopping Solo→Rally"));
                    break;
                }
            }

            if (BearJoinCandidateSelector.shouldScroll(scan.selection(), scrolled)) {
                scan = scrollWarListAndScan(scan);
                scrolled = true;
                if (!scan.warOpen()) {
                    // The next pass through the loop runs the normal War recovery.
                    continue;
                }
            }

            if (scan.plus() == null) {
                if (!scan.selection().allTight()) {
                    logWarning(logLine("Zero joinable rallies detected (plus icon not present)"));
                }
                scrolled = false;
                if (!refreshWarRallyListViaSoloTab(true)) {
                    logWarning(logLine("War UI lost during join pass; stopping Solo→Rally"));
                    break;
                }
                consecutiveEmptyRefreshes++;
                sleepJoinPacing(BearJoinIdleBackoff.emptyRefreshDelayMs(
                        consecutiveEmptyRefreshes, ThreadLocalRandom.current().nextDouble()));
                afterRefresh = true;
                continue;
            }

            consecutiveEmptyRefreshes = 0;
            JoinAttemptResult outcome = attemptJoinOneRally(scan.plus());
            if (outcome == JoinAttemptResult.JOINED) {
                StatisticsService.obtain().addToCounter(
                        profile, StatisticsCategories.BEAR_TRAP_RALLIES_JOINED, 1);
                if (session != null) {
                    session.incrementJoinsOk();
                }
                // Stay on War and take the next visible + instead of refreshing.
                continue;
            }
            if (session != null) {
                session.incrementJoinsFailed();
            }
            // Soft fail: refresh so a filled or blocked row does not stay on top.
            scrolled = false;
            if (!refreshWarRallyListViaSoloTab()) {
                logWarning(logLine("War UI lost during join pass; stopping Solo→Rally"));
                break;
            }
            if (outcome == JoinAttemptResult.MARCH_QUEUE_FULL) {
                long delayMs = BearJoinIdleBackoff.marchQueueFullDelayMs(
                        ThreadLocalRandom.current().nextDouble());
                logInfo(logLine("March queue full; waiting " + delayMs + " ms before the next join scan"));
                sleepJoinPacing(delayMs);
            } else {
                consecutiveEmptyRefreshes++;
                sleepJoinPacing(BearJoinIdleBackoff.emptyRefreshDelayMs(
                        consecutiveEmptyRefreshes, ThreadLocalRandom.current().nextDouble()));
            }
            afterRefresh = true;
        }
        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.ANY);
    }

    /**
     * Pace empty refreshes without pinning Own behind a long uninterruptible wait.
     */
    private void sleepJoinPacing(long millis) {
        long deadline = System.currentTimeMillis() + Math.max(0L, millis);
        while (System.currentTimeMillis() < deadline) {
            checkPreemption();
            if (!windowStillOpen()) {
                return;
            }
            if (callOwnRally && shouldLaunchOwnNow() && session != null && session.shouldJoinYieldToOwn()) {
                return;
            }
            long left = deadline - System.currentTimeMillis();
            if (left <= 0L) {
                return;
            }
            sleepTask(Math.min(200L, left));
        }
    }
}
