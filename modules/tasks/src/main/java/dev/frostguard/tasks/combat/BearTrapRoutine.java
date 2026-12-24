package dev.frostguard.tasks.combat;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.FormationSlots;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.stats.StatisticsCategories;
import dev.frostguard.engine.helper.BearTrapHelper;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.BearTrapParticipationSchedule;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.schedule.TaskQueue;
import dev.frostguard.engine.service.BotOcrEngine;
import dev.frostguard.engine.service.ConfigService;
import dev.frostguard.engine.service.ProfileService;
import dev.frostguard.engine.service.StatisticsService;
import dev.frostguard.engine.service.TelegramBotService;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.convert.RegexNumberParser;
import dev.frostguard.vision.ocr.ResilientOcrExecutor;
import java.awt.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.List;
import static dev.frostguard.api.configs.ConfigurationKeyEnum.*;
import static dev.frostguard.api.configs.TemplatesEnum.*;

public class BearTrapRoutine extends DelayedTask {

private final AtomicBoolean ownRallyActive = new AtomicBoolean(false);

private final AtomicBoolean telegramPrepWarned = new AtomicBoolean(false);

private final AtomicBoolean telegramEndReported = new AtomicBoolean(false);

private int ownRalliesCalled;

private int joinsAccepted;

private int joinsFailed;

private ScheduledExecutorService rallyScheduler;

private ScheduledFuture<?> rallyResetTask;

private List<Integer> joinFlags = new ArrayList<>();

private int currentJoinFlagIndex = 0;

private ResilientOcrExecutor<Duration> durationHelper;

private static final int TRAP_DURATION_MINUTES_VALUE = 30;

private static final int TRAP_ACTIVATION_OFFSET_MINUTES_VALUE = 30;

private static final int STATUS_LOG_INTERVAL_VALUE = 10;

private static final int OWN_RALLY_MIN_REMAINING_SECONDS_VALUE = 360;

private static final int RALLY_DURATION_BASE_MINUTES_VALUE = 5;

private static final int RALLY_DURATION_BUFFER_SECONDS_VALUE = 3;

private static final int RALLY_RETURN_BUFFER_MINUTES_VALUE = 5;

private static final int MAX_GATHER_RECALL_ATTEMPTS_LIMIT = 120;

private static final int MARCH_TIME_OCR_MAX_RETRIES_MS = 5;

private static final int TEMPLATE_SEARCH_RETRIES_VALUE = 3;

private static final int TEMPLATE_SEARCH_RETRIES_EXTENDED_VALUE = 5;

private static final int TEMPLATE_SEARCH_RETRIES_MAX_VALUE = 10;

private static final PointData ALLIANCE_BUTTON_TL_VALUE = new PointData(493, 1187);

private static final PointData ALLIANCE_BUTTON_BR_VALUE = new PointData(561, 1240);

private static final PointData SPECIAL_BUILDINGS_BUTTON_TL_VALUE = new PointData(460, 110);

private static final PointData SPECIAL_BUILDINGS_BUTTON_BR_VALUE = new PointData(560, 130);

private static final PointData BEAR_TRAP_1_GO_BUTTON_TL_VALUE = new PointData(570, 350);

private static final PointData BEAR_TRAP_1_GO_BUTTON_BR_VALUE = new PointData(620, 370);

private static final PointData BEAR_TRAP_2_GO_BUTTON_TL_VALUE = new PointData(570, 530);

private static final PointData BEAR_TRAP_2_GO_BUTTON_BR_VALUE = new PointData(620, 550);

private static final PointData BEAR_CENTER_POINT_VALUE = new PointData(370, 507);

private static final PointData PET_RAZORBACK_TL_VALUE = new PointData(100, 410);

private static final PointData PET_RAZORBACK_BR_VALUE = new PointData(160, 460);

private static final PointData PET_QUICK_USE_BUTTON_TL_VALUE = new PointData(120, 1070);

private static final PointData PET_QUICK_USE_BUTTON_BR_VALUE = new PointData(280, 1100);

private static final PointData PET_USE_BUTTON_TL_VALUE = new PointData(460, 800);

private static final PointData PET_USE_BUTTON_BR_VALUE = new PointData(550, 830);

private static final PointData AUTOJOIN_BUTTON_TL_VALUE = new PointData(260, 1200);

private static final PointData AUTOJOIN_BUTTON_BR_VALUE = new PointData(450, 1240);

private static final PointData AUTOJOIN_STOP_BUTTON_TL_VALUE = new PointData(120, 1070);

private static final PointData AUTOJOIN_STOP_BUTTON_BR_VALUE = new PointData(240, 1110);

private static final PointData RECALL_CONFIRM_BUTTON_TL_VALUE = new PointData(446, 780);

private static final PointData RECALL_CONFIRM_BUTTON_BR_VALUE = new PointData(578, 800);

private static final PointData MARCH_TIME_OCR_TL_MS = new PointData(504, 1134);

private static final PointData MARCH_TIME_OCR_BR_MS = new PointData(622, 1162);

private static final PointData FREE_MARCHES_OCR_TL_VALUE = new PointData(203, 200);

private static final PointData FREE_MARCHES_OCR_BR_VALUE = new PointData(246, 226);

private static final int DEFAULT_TRAP_NUMBER_VALUE = 1;

private static final int DEFAULT_PREPARATION_TIME_MINUTES_MS = 10;

private static final int DEFAULT_OWN_RALLY_FLAG_VALUE = 1;

private static final int DEFAULT_JOIN_RALLY_FLAG_VALUE = 1;

private static final boolean DEFAULT_CALL_OWN_RALLY_VALUE = false;

private static final boolean DEFAULT_JOIN_RALLY_VALUE = false;

private static final boolean DEFAULT_USE_PETS_VALUE = false;

private static final boolean DEFAULT_RECALL_TROOPS_VALUE = false;

private static final int DEFAULT_FREE_MARCHES_FALLBACK_VALUE = 1;

private boolean callOwnRally;

private boolean joinRally;

private boolean usePets;

private boolean recallTroops;

// Changed by pernerch | Date: 2026-07-02 | Why: detect shared-emulator profiles to avoid rally contention across accounts.
private boolean sharedEmulator;

private int trapNumber;

private int ownRallyFlag;

private int trapPreparationTime;

private int ownRallyStartDelaySec;

private LocalDateTime referenceTrapTime;

private LocalDateTime activePhaseActivationUtc;

private boolean isVisuallyTriggered = false;

private static final OcrSettingsData FREE_MARCHES_OCR_SETTINGS_VALUE = OcrSettingsData.assembler()
            .charWhitelist("0123456789/")
            .stripBackground(true)
            .setTextColor(new Color(253, 253, 253))
            .build();

public BearTrapRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

@Override
    protected boolean acceptsInjections() {
        return false;
    }

@Override
    protected void execute() {
        hydrateConfiguration();
        ownRalliesCalled = 0;
        joinsAccepted = 0;
        joinsFailed = 0;
        telegramPrepWarned.set(false);
        telegramEndReported.set(false);

        if (!confirmExecutionWindow()) {
            deferToNextWindow();
            return;
        }


        try {
            initializeOCRHelpersFlow();

            TrapTimingShape timing;
            if (isVisuallyTriggered) {
                logInfo(routineLogBearTrapLine("Task was Visually Triggered! Bypassing scheduled configuration and forcing 30-minute Active execution."));
                LocalDateTime now = LocalDateTime.now(ZoneId.of("UTC"));
                timing = new TrapTimingShape(now, now, now.plusMinutes(TRAP_DURATION_MINUTES_VALUE));
            } else {
                timing = computeTrapTiming();
                logTrapTimingFlow(timing);
            }

            LocalDateTime now = LocalDateTime.now(ZoneId.of("UTC"));

            if (now.isBefore(timing.activationTime)) {
                performPreparationPhase(timing.activationTime);
            } else {
                logInfo(routineLogBearTrapLine("Trap is already ACTIVE (preparation time passed)"));
                notifyBearAPrep(0);

                logInfo(routineLogBearTrapLine("Executing essential setup (pets and navigation)..."));
                if (usePets) {
                    logInfo(routineLogBearTrapLine("Activating pets..."));
                    enablePetsFlow();
                }
                logInfo(routineLogBearTrapLine("Moving camera to Bear Trap " + trapNumber));
                reachBearTrap(trapNumber);
                sleepTask(1000);

            }

            now = LocalDateTime.now(ZoneId.of("UTC"));

            if (now.isBefore(timing.endTime)) {
                performTrapActivePhase(timing.endTime);
            } else {
                logInfo(routineLogBearTrapLine("Trap already ended for this window"));
            }
            notifyBearAEnded();
        } catch (Exception e) {
            logError(routineLogBearTrapLine("Issue while Bear Trap execution: " + e.getMessage()), e);
            notifyBearAEnded();
        } finally {


            cleanupFlow();
            deferToNextWindow();
        }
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

private static class TrapTimingShape {
        final LocalDateTime windowStart;
        final LocalDateTime activationTime;
        final LocalDateTime endTime;

        TrapTimingShape(LocalDateTime windowStart, LocalDateTime activationTime, LocalDateTime endTime) {
            this.windowStart = windowStart;
            this.activationTime = activationTime;
            this.endTime = endTime;
        }
    }

private static class MarchStatusShape {
        final boolean hasRecallButton;
        final boolean hasViewButton;
        final boolean hasSpeedupButton;

        MarchStatusShape(boolean hasRecallButton, boolean hasViewButton, boolean hasSpeedupButton) {
            this.hasRecallButton = hasRecallButton;
            this.hasViewButton = hasViewButton;
            this.hasSpeedupButton = hasSpeedupButton;
        }

        boolean noMarchesFound() {
            return !hasRecallButton && !hasViewButton && !hasSpeedupButton;
        }
    }

private void refreshNextWindowDateTime() {
        BearTrapHelper.WindowResult result = resolveWindowState();

        LocalDateTime nextWindowStart = LocalDateTime.ofInstant(
                result.getNextWindowStart(),
                ZoneId.of("UTC"));

        LocalDateTime nextTrapActivation = nextWindowStart.plusMinutes(trapPreparationTime);

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");
        String formattedDateTime = nextTrapActivation.format(formatter);

        logInfo(routineLogBearTrapLine("Updating next trap activation time to: " + formattedDateTime + " UTC"));

        ConfigService.obtain().writeAccountSetting(
                profile,
                selectedTrapScheduleKey(),
                formattedDateTime);
    }

private void requeueDisabledTasksFlow() {
        logInfo(routineLogBearTrapLine("Re-queueing tasks after Bear Trap event..."));

        TaskQueue queue = dev.frostguard.engine.service.ScheduleService.obtain().getCoordinator().getQueue(profile.getId());

        if (queue == null) {
            logError(routineLogBearTrapLine("Could not access task queue for profile " + profile.getName()));
            return;
        }

        requeueGatherTaskFlow(queue);
        requeueAutojoinTaskFlow(queue);

        sleepTask(1000);

    }

private void initializeOCRHelpersFlow() {
        BotOcrEngine provider = new BotOcrEngine(emuManager, EMULATOR_NUMBER);
        this.durationHelper = new ResilientOcrExecutor<>(provider);
    }

private void requeueAutojoinTaskFlow(TaskQueue queue) {
        logInfo(routineLogBearTrapLine("Inspecting autojoin task..."));

        Boolean autojoinEnabled = profile.getConfig(
                ConfigurationKeyEnum.ALLIANCE_AUTOJOIN_BOOL,
                Boolean.class);

        if (Boolean.TRUE.equals(autojoinEnabled)) {
            queue.runNow(TpDailyTaskEnum.ALLIANCE_AUTOJOIN, true);
            logInfo(routineLogBearTrapLine("Re-queued Alliance Autojoin task"));
        }
    }

private void performPreparationPhase(LocalDateTime activationTime) {
        LocalDateTime now = LocalDateTime.now(ZoneId.of("UTC"));
        long secondsUntilActivation = ChronoUnit.SECONDS.between(now, activationTime);

        logInfo(routineLogBearTrapLine("PREPARATION PHASE: " + secondsUntilActivation + " seconds until trap auto-activates"));
        notifyBearAPrep(secondsUntilActivation);

        prepareForTrapFlow();

        now = LocalDateTime.now(ZoneId.of("UTC"));
        secondsUntilActivation = ChronoUnit.SECONDS.between(now, activationTime);

        if (secondsUntilActivation > 0) {
            logInfo(routineLogBearTrapLine("Waiting for trap auto-activation in " + secondsUntilActivation + " seconds..."));
            sleepTask((secondsUntilActivation * 1000) + 2000);

        }

        logInfo(routineLogBearTrapLine("Trap has been ACTIVATED automatically!"));
    }

private String routineLogBearTrapLine(String note) {
        return "BearTrapRoutine | " + note;
    }

private void notifyBearAPrep(long secondsUntilActivation) {
        if (!telegramPrepWarned.compareAndSet(false, true)) {
            return;
        }
        long minutes = Math.max(0, (secondsUntilActivation + 59) / 60);
        notifyTelegram("Bear A prep — " + profile.getName()
                + ": trap " + trapNumber
                + ", activates in " + minutes + "m");
    }

private void notifyBearAEnded() {
        if (!telegramEndReported.compareAndSet(false, true)) {
            return;
        }
        if (!telegramPrepWarned.get()) {
            return;
        }
        notifyTelegram("Bear A ended — " + profile.getName()
                + ": own " + ownRalliesCalled
                + ", joined " + joinsAccepted
                + ", failed joins " + joinsFailed);
    }

private void notifyTelegram(String text) {
        try {
            TelegramBotService.getInstance().notifyAllowedChat(text);
        } catch (Exception e) {
            logDebug(routineLogBearTrapLine("Telegram notify skipped: " + e.getMessage()));
        }
    }

private void recallGatherTroopsFlow() {
        // pernerch/2026-07-02: record recall timestamp in profile config BEFORE recalling.
        // GatherRoutine reads GATHER_LAST_RECALL_TIME_STRING on startup and uses it to wait
        // for troops to return home before re-deploying (checkTroopReturnPending).
        writeProfileSetting(
            dev.frostguard.api.configs.ConfigurationKeyEnum.GATHER_LAST_RECALL_TIME_STRING,
            java.time.LocalDateTime.now().toString());
        logInfo(routineLogBearTrapLine("Gather recall timestamp stored for troop-return tracking."));

        int attempt = 0;

        while (attempt < MAX_GATHER_RECALL_ATTEMPTS_LIMIT) {
            attempt++;

            MarchStatusShape status = inspectMarchStatus();

            logDebug(routineLogBearTrapLine(String.format(
                    "recallGatherTroopsFlow status => returning:%b view:%b speedup:%b (attempt %d)",
                    status.hasRecallButton, status.hasViewButton, status.hasSpeedupButton, attempt)));

            if (status.noMarchesFound()) {
                logInfo(routineLogBearTrapLine("Zero march indicators detected. All gather troops are recalled or none present."));
                return;
            }

            if (status.hasRecallButton) {
                recallMarchFlow();
            }

            if (status.hasViewButton || status.hasSpeedupButton) {
                logInfo(routineLogBearTrapLine("Troops are still marching - waiting for them to return"));
                sleepTask(1000);

            }

            sleepTask(200);

        }

        logError(routineLogBearTrapLine("recallGatherTroopsFlow exceeded max attempts (" + MAX_GATHER_RECALL_ATTEMPTS_LIMIT +
                "), exiting to avoid deadlock"));
    }

private void performTrapActivePhase(LocalDateTime trapEndTime) {
        logInfo(routineLogBearTrapLine("=== TRAP IS NOW ACTIVE - Starting strategy execution ==="));

        this.activePhaseActivationUtc = trapEndTime.minusMinutes(TRAP_DURATION_MINUTES_VALUE);
        LocalDateTime now = LocalDateTime.now(ZoneId.of("UTC"));
        long iterationCount = 0;

        while (now.isBefore(trapEndTime)) {
            checkPreemption();

            iterationCount++;
            long secondsRemaining = ChronoUnit.SECONDS.between(now, trapEndTime);

            tryStartOwnRallyFlow(secondsRemaining);
            handleJoinRallies2();

            logPeriodicStatusFlow(iterationCount, secondsRemaining);

            now = LocalDateTime.now(ZoneId.of("UTC"));
            sleepTask(1000);

        }

        logInfo(routineLogBearTrapLine("=== TRAP ENDED - Strategy execution completed ==="));
    }

private boolean confirmExecutionWindow() {


        isVisuallyTriggered = false;


        try {
            ImageSearchResultData result = emuManager.locatePattern(
                    profile.getEmulatorNumber(),
                    TemplatesEnum.BEAR_HUNT_IS_RUNNING,
                    90);
            if (result.isFound()) {
                logInfo(routineLogBearTrapLine("Confirmed: Bear Hunt is VISUALLY ACTIVE. Overriding time window check."));
                isVisuallyTriggered = true;
                return true;
            }
        } catch (Exception e) {
            logWarning(routineLogBearTrapLine("Visual check did not complete in confirmExecutionWindow: " + e.getMessage()));
        }

        if (!hasInsideWindow()) {
            logWarning(routineLogBearTrapLine("Execute called OUTSIDE valid window. Planning next run..."));
            return false;
        }

        logInfo(routineLogBearTrapLine("Confirmed: We are INSIDE a valid execution window"));
        return true;
    }

private boolean touchBearTrapGoButton(int trapNumber) {
        switch (trapNumber) {
            case 1:
                tapInside(BEAR_TRAP_1_GO_BUTTON_TL_VALUE, BEAR_TRAP_1_GO_BUTTON_BR_VALUE, 1, 300);
                return true;
            case 2:
                tapInside(BEAR_TRAP_2_GO_BUTTON_TL_VALUE, BEAR_TRAP_2_GO_BUTTON_BR_VALUE, 1, 300);
                return true;
            default:
                logError(routineLogBearTrapLine("Invalid trap number: " + trapNumber));
                return false;
        }
    }

private LocalDateTime resolveConfigDateTime(ConfigurationKeyEnum key) {
        LocalDateTime value = profile.getConfig(key, LocalDateTime.class);
        if (value == null) {
            logWarning(routineLogBearTrapLine("Reference trap time not configured, using default: now + 1 hour"));
            return LocalDateTime.now(ZoneId.of("UTC")).plusHours(1);
        }
        return value;
    }

private void requeueGatherTaskFlow(TaskQueue queue) {
        logInfo(routineLogBearTrapLine("Inspecting Gather Resources task..."));

        Boolean gatherEnabled = profile.getConfig(
                ConfigurationKeyEnum.GATHER_TASK_BOOL,
                Boolean.class);

        if (Boolean.TRUE.equals(gatherEnabled)) {
            queue.runNow(TpDailyTaskEnum.GATHER_RESOURCES, true);
            logInfo(routineLogBearTrapLine("Re-queued Gather Resources task"));
        }
    }

private void logPeriodicStatusFlow(long iterationCount, long secondsRemaining) {
        if (iterationCount % STATUS_LOG_INTERVAL_VALUE == 0) {
            long minutesRemaining = secondsRemaining / 60;
            logInfo(routineLogBearTrapLine("Trap active - " + minutesRemaining + " minutes " +
                    (secondsRemaining % 60) + " seconds remaining"));
        }
    }

private void tryStartOwnRallyFlow(long secondsRemaining) {
        if (!callOwnRally || ownRallyActive.get() || secondsRemaining <= OWN_RALLY_MIN_REMAINING_SECONDS_VALUE) {
            return;
        }
        if (ownRallyStartDelaySec > 0 && activePhaseActivationUtc != null) {
            long sinceActivation = ChronoUnit.SECONDS.between(
                    activePhaseActivationUtc, LocalDateTime.now(ZoneId.of("UTC")));
            if (sinceActivation < ownRallyStartDelaySec) {
                return;
            }
        }

        try {
            long marchDurationSeconds = beginOwnRally();

            if (marchDurationSeconds > 0) {
                LocalDateTime now = LocalDateTime.now(ZoneId.of("UTC"));
                LocalDateTime returnTime = now.plusSeconds(marchDurationSeconds * 2 + 3)
                        .plusMinutes(RALLY_RETURN_BUFFER_MINUTES_VALUE);

                logInfo(routineLogBearTrapLine("Own rally started finished cleanly, returning in: " + returnTime.format(TIME_FORMATTER)));
                ownRalliesCalled++;
                StatisticsService.obtain().addToCounter(
                        profile, StatisticsCategories.BEAR_TRAP_OWN_RALLIES, 1);
                ownRallyActive.set(true);
                queueRallyFlagReset(marchDurationSeconds);
                sleepTask(500);

            } else {
                logWarning(routineLogBearTrapLine("Could not start rally (may already be active)"));
            }
        } catch (dev.frostguard.engine.error.ADBConnectionException e) {
            logWarning(routineLogBearTrapLine("ADB connection error during rally startup (emulator may be lagging): " + e.getMessage()));
            logDebug(routineLogBearTrapLine("Skipping this rally startup attempt, will retry on next cycle"));
            ownRallyActive.set(false);


        } catch (Exception e) {
            logError(routineLogBearTrapLine("Unexpected error during rally startup: " + e.getMessage()), e);
            ownRallyActive.set(false);


        }
    }

private boolean resolveConfigBoolean(ConfigurationKeyEnum key, boolean defaultValue) {
        Boolean value = profile.getConfig(key, Boolean.class);
        return (value != null) ? value : defaultValue;
    }

private void hydrateConfiguration() {
        this.trapNumber = resolveConfigInt(BEAR_TRAP_NUMBER_INT, DEFAULT_TRAP_NUMBER_VALUE);
        this.referenceTrapTime = resolveConfigDateTime(selectedTrapScheduleKey());
        this.trapPreparationTime = resolveConfigInt(BEAR_TRAP_PREPARATION_TIME_INT, DEFAULT_PREPARATION_TIME_MINUTES_MS);
        this.ownRallyStartDelaySec = Math.max(0, resolveConfigInt(BEAR_TRAP_OWN_RALLY_START_DELAY_SEC, 0));
        this.callOwnRally = resolveConfigBoolean(BEAR_TRAP_CALL_RALLY_BOOL, DEFAULT_CALL_OWN_RALLY_VALUE);
        this.joinRally = resolveConfigBoolean(BEAR_TRAP_JOIN_RALLY_BOOL, DEFAULT_JOIN_RALLY_VALUE);
        this.usePets = resolveConfigBoolean(BEAR_TRAP_ACTIVE_PETS_BOOL, DEFAULT_USE_PETS_VALUE);
        this.recallTroops = resolveConfigBoolean(BEAR_TRAP_RECALL_TROOPS_BOOL, DEFAULT_RECALL_TROOPS_VALUE);
        this.ownRallyFlag = resolveConfigInt(BEAR_TRAP_RALLY_FLAG_INT, DEFAULT_OWN_RALLY_FLAG_VALUE);


        this.joinFlags = decodeJoinFlags();
        this.currentJoinFlagIndex = 0;
        // Changed by pernerch | Date: 2026-07-02 | Why: resolve shared-emulator state at hydration for deterministic active-phase behavior.
        this.sharedEmulator = isSharedEmulatorProfile();


        logDebug(routineLogBearTrapLine(String.format(
                "Configuration loaded - Trap: %d, PrepTime: %dmin, OwnRally: %s (flag:%d), JoinRally: %s (flags:%s), Pets: %s, Recall: %s, SharedEmulator: %s",
                trapNumber, trapPreparationTime, callOwnRally, ownRallyFlag, joinRally, joinFlags, usePets,
                recallTroops, sharedEmulator)));
    }

private ConfigurationKeyEnum selectedTrapScheduleKey() {
        return BearTrapParticipationSchedule.scheduleKey(trapNumber);
    }

private int resolveNextJoinFlag() {
        if (joinFlags.isEmpty()) {
            return DEFAULT_JOIN_RALLY_FLAG_VALUE;
        }

        int flag = joinFlags.get(currentJoinFlagIndex);
        currentJoinFlagIndex = (currentJoinFlagIndex + 1) % joinFlags.size();

        return flag;
    }

private void queueRallyFlagReset(long marchSeconds) {
        long durationSeconds = RALLY_DURATION_BASE_MINUTES_VALUE * 60 +
                marchSeconds * 2 -
                RALLY_DURATION_BUFFER_SECONDS_VALUE;

        if (rallyScheduler == null || rallyScheduler.isShutdown() || rallyScheduler.isTerminated()) {
            rallyScheduler = Executors.newSingleThreadScheduledExecutor();
        }
        rallyResetTask = rallyScheduler.schedule(
                () -> {
                    ownRallyActive.set(false);
                    logInfo(routineLogBearTrapLine("Rally active flag automatically reset after duration"));
                },
                durationSeconds,
                TimeUnit.SECONDS);

        logDebug(routineLogBearTrapLine("Scheduled rally flag reset in " + durationSeconds + " seconds"));
    }

private void disableAutojoinFlow() {
        tapInside(ALLIANCE_BUTTON_TL_VALUE, ALLIANCE_BUTTON_BR_VALUE);
        sleepTask(3000);


        ImageSearchResultData warButton = templateSearchHelper.locatePattern(
                ALLIANCE_WAR_BUTTON,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_EXTENDED_VALUE)
                        .build());

        if (!warButton.isFound()) {
            logError(routineLogBearTrapLine("Alliance War button not detected to disable autojoin"));
            return;
        }

        tapInside(warButton.getPoint(), warButton.getPoint(), 1, 1000);
        sleepTask(1000);


        tapInside(AUTOJOIN_BUTTON_TL_VALUE, AUTOJOIN_BUTTON_BR_VALUE, 1, 1500);
        sleepTask(500);


        tapInside(AUTOJOIN_STOP_BUTTON_TL_VALUE, AUTOJOIN_STOP_BUTTON_BR_VALUE, 1, 500);
        sleepTask(500);


        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.ANY);
    }

private BearTrapHelper.WindowResult resolveWindowState() {
        Instant referenceUTC = referenceTrapTime.atZone(ZoneId.of("UTC")).toInstant();
        return BearTrapHelper.calculateWindow(referenceUTC, trapPreparationTime);
    }

private void prepareForTrapFlow() {
        logInfo(routineLogBearTrapLine("Preparing for Bear Trap event..."));

        logInfo(routineLogBearTrapLine("Disabling autojoin..."));
        disableAutojoinFlow();

        if (recallTroops) {
            logInfo(routineLogBearTrapLine("Recalling all gather troops to the city..."));
            recallGatherTroopsFlow();
        }

        if (usePets) {
            logInfo(routineLogBearTrapLine("Activating pets..."));
            enablePetsFlow();
        }

        logInfo(routineLogBearTrapLine("Moving camera to Bear Trap " + trapNumber));
        reachBearTrap(trapNumber);
        sleepTask(1000);

    }

private MarchStatusShape inspectMarchStatus() {
        ImageSearchResultData returningArrow = templateSearchHelper.locatePattern(
                MARCHES_AREA_RECALL_BUTTON,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_VALUE)
                        .build());

        ImageSearchResultData marchView = templateSearchHelper.locatePattern(
                MARCHES_AREA_VIEW_BUTTON,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_VALUE)
                        .build());

        ImageSearchResultData marchSpeedup = templateSearchHelper.locatePattern(
                MARCHES_AREA_SPEEDUP_BUTTON,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_VALUE)
                        .build());

        return new MarchStatusShape(
                returningArrow != null && returningArrow.isFound(),
                marchView != null && marchView.isFound(),
                marchSpeedup != null && marchSpeedup.isFound());
    }

private int inspectFreeMarches() {
        checkPreemption();

        emuManager.captureScreen(EMULATOR_NUMBER);
        ResilientOcrExecutor<Integer> frameReader =
                new ResilientOcrExecutor<>(provider.reusingLastFrame());

        Integer used = frameReader.attemptRecognition(
                FREE_MARCHES_OCR_TL_VALUE,
                FREE_MARCHES_OCR_BR_VALUE,
                5,
                10L,
                FREE_MARCHES_OCR_SETTINGS_VALUE,
                RegexNumberParser::hasFractionSyntax,
                RegexNumberParser::numerator);

        checkPreemption();


        Integer total = frameReader.attemptRecognition(
                FREE_MARCHES_OCR_TL_VALUE,
                FREE_MARCHES_OCR_BR_VALUE,
                5,
                10L,
                FREE_MARCHES_OCR_SETTINGS_VALUE,
                RegexNumberParser::hasFractionSyntax,
                RegexNumberParser::denominator);

        int freeMarches;

        if (used != null && total != null) {
            freeMarches = total - used;
            logInfo(routineLogBearTrapLine("Free marches: " + freeMarches));
        } else {


            freeMarches = DEFAULT_FREE_MARCHES_FALLBACK_VALUE;
            logInfo(routineLogBearTrapLine("Could not read marches (counter may not be visible yet), using default value: " + freeMarches));
        }

        return freeMarches;
    }

private void handleJoinRallies2() {
		// Changed by pernerch | Date: 2026-07-02 | Why: skip rally joining on shared emulators while keeping other Bear Trap actions active.
        if (!joinRally || sharedEmulator) {
            if (sharedEmulator) {
                logInfo(routineLogBearTrapLine("Skipping rally joining because this profile shares an emulator with another account."));
            } else {
                logDebug(routineLogBearTrapLine("Skipping rally joining because joining is disabled."));
            }
            return;
        }

        try {
            int freeMarches = inspectFreeMarches();

            if (freeMarches > 0) {
                ImageSearchResultData warButton = templateSearchHelper.locatePattern(
                        GAME_HOME_WAR,
                        SearchConfig.builder()
                                .withThreshold(90)
                                .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_VALUE)
                                .build());

                if (warButton.isFound()) {
                    logInfo(routineLogBearTrapLine("Entering war section to check for rallies"));
                    tapInside(warButton);
                    manageJoinRallies(freeMarches);
                }
            }
        } catch (dev.frostguard.engine.error.ADBConnectionException e) {
            logWarning(routineLogBearTrapLine("ADB connection error during rally joining (emulator may be lagging): " + e.getMessage()));
            logDebug(routineLogBearTrapLine("Skipping this rally join iteration, will retry on next cycle"));


        } catch (Exception e) {
            logError(routineLogBearTrapLine("Unexpected error during rally joining: " + e.getMessage()), e);


        }
    }

private void manageJoinRallies(int freeMarches) {
        int joinsWanted = Math.max(1, freeMarches);
        int joinsSucceeded = 0;
        // Cap attempts so a list of full rallies cannot spin the active phase forever.
        int maxAttempts = Math.max(joinsWanted * 3, joinsWanted);
        for (int attempt = 1; attempt <= maxAttempts && joinsSucceeded < joinsWanted; attempt++) {
            Boolean outcome = attemptJoinOneRally();
            if (outcome == null) {
                break; // no plus icon left
            }
            if (Boolean.TRUE.equals(outcome)) {
                joinsSucceeded++;
                joinsAccepted++;
                StatisticsService.obtain().addToCounter(
                        profile, StatisticsCategories.BEAR_TRAP_RALLIES_JOINED, 1);
            } else {
                joinsFailed++;
            }
            // false = this rally filled/blocked; try the next plus icon
        }
        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.ANY);
    }

    /**
     * Opens one joinable rally, deploys, and aborts cleanly when the rally filled before Deploy.
     * @return {@code true} joined, {@code false} aborted this rally (try another),
     *         {@code null} no joinable plus icon
     */
    private Boolean attemptJoinOneRally() {
        ImageSearchResultData plusIcon = findJoinableGreenPlus();
        if (plusIcon == null) {
            logWarning(routineLogBearTrapLine("Zero joinable rallies detected (plus icon not present)"));
            return null;
        }

        int selectedFlag = resolveNextJoinFlag();
        logInfo(routineLogBearTrapLine("Joining rally with flag #" + selectedFlag + " (rotation: " + joinFlags + ")"));

        tapInside(plusIcon.getPoint(), plusIcon.getPoint(), 1, 100);
        pollJoinFormationFrame();

        if (!marchHelper.selectFlag(selectedFlag)) {
            logWarning(routineLogBearTrapLine(
                    "Configured join formation #" + selectedFlag + " is unavailable; cancelling this join"));
            pressBack();
            return false;
        }

        return continueJoinAfterPlusTap();
    }

    private ImageSearchResultData findJoinableGreenPlus() {
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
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
            return null;
        }
        java.awt.image.BufferedImage colour = ImageConverter.toBufferedImage(frame);
        return matches.stream()
                .filter(match -> match != null && match.isFound() && match.hasMatchedArea()
                        && BearJoinPlusGate.isJoinableGreen(colour, match.getMatchedArea()))
                .min(Comparator.comparingInt(match -> match.getPoint().row()))
                .orElse(null);
    }

    private Boolean continueJoinAfterPlusTap() {
        RawImageData formation = pollJoinFormationFrame();
        if (deploymentHelper.hasNoDeployableTroops(formation)) {
            logWarning(routineLogBearTrapLine("No deployable troops on join formation; aborting"));
            abortJoinFormationScreen();
            return false;
        }

        ImageSearchResultData deploy = locateJoinDeploy(formation);
        if (deploy == null || !deploy.isFound()) {
            logWarning(routineLogBearTrapLine("Deploy button not detected after selecting flag."));
            abortJoinFormationScreen();
            return false;
        }

        tapInside(deploy);
        // Stay fast: do not wait for the rally to "prove" capacity. Watch for failure
        // signals and abort to the next plus-icon immediately.
        if (pollJoinConfirmed()) {
            logInfo(routineLogBearTrapLine("Rally join confirmed by War title after Deploy"));
            return true;
        }
        if (deploymentHelper.isMarchQueueFull()) {
            logWarning(routineLogBearTrapLine(
                    "March queue full popup after Deploy; aborting join and leaving the rally UI"));
            abortJoinFormationScreen();
            return false;
        }
        if (deploymentHelper.isSameTargetDialog()) {
            logWarning(routineLogBearTrapLine(
                    "Same-target / already-marching dialog after Deploy; aborting join"));
            abortJoinFormationScreen();
            return false;
        }

        // Fast-filling alliance rallies: Deploy tap lands after capacity is gone and the
        // formation screen stays up. Leaving it parked until that rally ends blocks further joins.
        ImageSearchResultData stillDeploy = locateJoinDeploy(emuManager.captureScreen(EMULATOR_NUMBER));
        if (stillDeploy != null && stillDeploy.isFound()) {
            logWarning(routineLogBearTrapLine(
                    "Deploy still present after tap — rally likely filled; aborting to try another"));
            abortJoinFormationScreen();
            return false;
        }

        logWarning(routineLogBearTrapLine(
                "Deploy left the formation screen, but War title was not confirmed"));
        return false;
    }

    private boolean isAllianceWarUiOpen() {
        ImageSearchResultData title = templateSearchHelper.locatePattern(
                ALLIANCE_WAR_TITLE,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(2)
                        .build());
        return title.isFound();
    }

    private boolean isAllianceWarUiOpen(RawImageData frame) {
        ImageSearchResultData title = emuManager.locatePattern(
                EMULATOR_NUMBER,
                frame,
                ALLIANCE_WAR_TITLE,
                CommonGameAreas.ALLIANCE_WAR_TITLE_AREA.topLeft(),
                CommonGameAreas.ALLIANCE_WAR_TITLE_AREA.bottomRight(),
                90);
        return title != null && title.isFound();
    }

    private RawImageData pollJoinFormationFrame() {
        long deadline = System.currentTimeMillis() + 900L;
        RawImageData last = null;
        while (true) {
            checkPreemption();
            last = emuManager.captureScreen(EMULATOR_NUMBER);
            if (isJoinFormationReady(last) || System.currentTimeMillis() >= deadline) {
                return last;
            }
            sleepTask(50);
        }
    }

    private boolean pollJoinConfirmed() {
        long deadline = System.currentTimeMillis() + 800L;
        while (true) {
            checkPreemption();
            RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
            if (isAllianceWarUiOpen(frame)) {
                return true;
            }
            if (System.currentTimeMillis() >= deadline) {
                return false;
            }
            sleepTask(50);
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
                85);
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
                90);
    }

    private void abortJoinFormationScreen() {
        pressBack();
        sleepTask(300);
        pressBack();
        sleepTask(300);
    }

private void logTrapTimingFlow(TrapTimingShape timing) {
        logInfo(routineLogBearTrapLine("Preparation window: " + timing.windowStart.format(DATETIME_FORMATTER) + " to " +
                timing.activationTime.format(DATETIME_FORMATTER)));
        logInfo(routineLogBearTrapLine("Trap will auto-activate at: " + timing.activationTime.format(DATETIME_FORMATTER)));
        logInfo(routineLogBearTrapLine("Trap will end at: " + timing.endTime.format(DATETIME_FORMATTER)));
    }

private void deferToNextWindow() {
        BearTrapHelper.WindowResult result = resolveWindowState();

        LocalDateTime nextWindowStart = LocalDateTime.ofInstant(
                result.getNextWindowStart(),
                ZoneId.systemDefault());

        LocalDateTime nextWindowStartUtc = LocalDateTime.ofInstant(
                result.getNextWindowStart(),
                ZoneId.of("UTC"));

        logInfo(routineLogBearTrapLine("Planning next run Bear Trap for (UTC): " + nextWindowStartUtc.format(DATETIME_FORMATTER)));
        logInfo(routineLogBearTrapLine("Planning next run Bear Trap for (Local): " + nextWindowStart.format(DATETIME_FORMATTER)));

        rescheduleExact(nextWindowStart);
        refreshNextWindowDateTime();
    }

private TrapTimingShape computeTrapTiming() {
        BearTrapHelper.WindowResult window = resolveWindowState();

        LocalDateTime windowStart = LocalDateTime.ofInstant(
                window.getCurrentWindowStart(),
                ZoneId.of("UTC"));
        LocalDateTime windowEnd = LocalDateTime.ofInstant(
                window.getCurrentWindowEnd(),
                ZoneId.of("UTC"));

        LocalDateTime activationTime = windowEnd.minusMinutes(TRAP_ACTIVATION_OFFSET_MINUTES_VALUE);
        LocalDateTime endTime = activationTime.plusMinutes(TRAP_DURATION_MINUTES_VALUE);

        return new TrapTimingShape(windowStart, activationTime, endTime);
    }

private int resolveConfigInt(ConfigurationKeyEnum key, int defaultValue) {
        Integer value = profile.getConfig(key, Integer.class);
        return (value != null) ? value : defaultValue;
    }

private boolean isSharedEmulatorProfile() {
        if (profile == null || profile.getEmulatorNumber() == null || profile.getEmulatorNumber().isBlank()) {
            return false;
        }
        return ProfileService.obtain().fetchAllAccounts().stream()
                .filter(other -> other != null && other.getId() != null && !other.getId().equals(profile.getId()))
                .filter(other -> profile.getEmulatorNumber().equals(other.getEmulatorNumber()))
                .anyMatch(other -> Boolean.TRUE.equals(other.getEnabled()));
    }

private void recallMarchFlow() {
        logInfo(routineLogBearTrapLine("Returning arrow detected - attempting to tap recall button"));

        ImageSearchResultData recallButton = templateSearchHelper.locatePattern(
                MARCHES_AREA_RECALL_BUTTON,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_VALUE)
                        .build());

        if (recallButton.isFound()) {
            tapInside(recallButton.getPoint(), recallButton.getPoint(), 1, 300);
            sleepTask(300);


            tapInside(RECALL_CONFIRM_BUTTON_TL_VALUE, RECALL_CONFIRM_BUTTON_BR_VALUE, 1, 200);
            sleepTask(500);

        }
    }

private boolean hasInsideWindow() {
        Instant referenceUTC = referenceTrapTime.atZone(ZoneId.of("UTC")).toInstant();
        BearTrapHelper.WindowResult result = BearTrapHelper.calculateWindow(referenceUTC, trapPreparationTime);
        return result.getState() == BearTrapHelper.WindowState.INSIDE;
    }

private List<Integer> decodeJoinFlags() {
        String flagConfig = profile.getConfig(BEAR_TRAP_JOIN_FLAG_INT, String.class);
        List<Integer> flags = new ArrayList<>();

        if (flagConfig != null && !flagConfig.trim().isEmpty()) {
            String[] parts = flagConfig.split(",");
            for (String part : parts) {
                try {
                    int flag = Integer.parseInt(part.trim());
                    if (FormationSlots.supports(flag)) {
                        flags.add(flag);
                    }
                } catch (NumberFormatException e) {
                    logWarning(routineLogBearTrapLine("Invalid join flag value: " + part));
                }
            }
        }


        if (flags.isEmpty()) {
            flags.add(DEFAULT_JOIN_RALLY_FLAG_VALUE);
        }


        flags.sort(Integer::compareTo);

        return flags;
    }

private void enablePetsFlow() {
        ImageSearchResultData petsButton = templateSearchHelper.locatePattern(
                GAME_HOME_PETS,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_EXTENDED_VALUE)
                        .build());

        if (!petsButton.isFound()) {
            logError(routineLogBearTrapLine("Pets button not detected to enable pets"));
            return;
        }

        tapInside(petsButton.getPoint(), petsButton.getPoint(), 1, 500);
        sleepTask(1000);


        tapInside(PET_RAZORBACK_TL_VALUE, PET_RAZORBACK_BR_VALUE, 1, 500);
        sleepTask(300);


        tapInside(PET_QUICK_USE_BUTTON_TL_VALUE, PET_QUICK_USE_BUTTON_BR_VALUE, 1, 500);
        sleepTask(300);


        tapInside(PET_USE_BUTTON_TL_VALUE, PET_USE_BUTTON_BR_VALUE, 1, 100);
        sleepTask(500);


        pressBack();
        sleepTask(300);


        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.ANY);
    }

private long scanMarchTime() {
        Duration marchingTime = durationHelper.attemptRecognition(
                MARCH_TIME_OCR_TL_MS,
                MARCH_TIME_OCR_BR_MS,
                MARCH_TIME_OCR_MAX_RETRIES_MS,
                200L,
                null,
                GameTimeUtils::isAcceptedFormat,
                GameTimeUtils::parseDuration);

        if (marchingTime != null) {
            return marchingTime.getSeconds();
        }

        return 0;
    }

private boolean reachBearTrap(int trapNumber) {
        tapInside(ALLIANCE_BUTTON_TL_VALUE, ALLIANCE_BUTTON_BR_VALUE);
        sleepTask(3000);


        ImageSearchResultData territoryButton = templateSearchHelper.locatePattern(
                ALLIANCE_TERRITORY_BUTTON,
                SearchConfig.builder()
                        .withMaxAttempts(1)
                        .build());

        if (!territoryButton.isFound()) {
            logError(routineLogBearTrapLine("Territory button not detected to go to bear trap"));
            return false;
        }

        tapInside(territoryButton.getPoint(), territoryButton.getPoint(), 1, 2000);
        sleepTask(1000);


        tapInside(SPECIAL_BUILDINGS_BUTTON_TL_VALUE, SPECIAL_BUILDINGS_BUTTON_BR_VALUE, 1, 300);
        sleepTask(500);


        boolean success = touchBearTrapGoButton(trapNumber);

        if (success) {
            sleepTask(2000);

        }

        return success;
    }

private long beginOwnRally() {
        if (!ownRallyActive.compareAndSet(false, true)) {
            return 0;

        }

        logInfo(routineLogBearTrapLine("Calling own rally..."));

        tapInside(BEAR_CENTER_POINT_VALUE, BEAR_CENTER_POINT_VALUE, 1, 200);
        sleepTask(500);


        ImageSearchResultData rallyButton = templateSearchHelper.locatePattern(
                BEAR_RALLY_BUTTON,
                SearchConfig.builder()
                        .withThreshold(80)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_MAX_VALUE)
                        .build());

        if (!rallyButton.isFound()) {
            logError(routineLogBearTrapLine("Rally button not detected!"));
            ownRallyActive.set(false);
            return 0;
        }

        logInfo(routineLogBearTrapLine("Entering rally menu..."));
        tapInside(rallyButton.getPoint(), rallyButton.getPoint(), 1, 200);
        sleepTask(500);


        ImageSearchResultData holdRallyButton = templateSearchHelper.locatePattern(
                RALLY_HOLD_BUTTON,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_MAX_VALUE)
                        .build());

        if (!holdRallyButton.isFound()) {
            logError(routineLogBearTrapLine("Hold Rally button not detected!"));
            ownRallyActive.set(false);
            return 0;
        }

        tapInside(holdRallyButton.getPoint(), holdRallyButton.getPoint(), 1, 200);
        sleepTask(300);


        if (!marchHelper.selectFlag(ownRallyFlag)) {
            logWarning(routineLogBearTrapLine(
                    "Configured rally formation #" + ownRallyFlag + " is unavailable; cancelling own rally"));
            pressBack();
            ownRallyActive.set(false);
            return 0;
        }


        long marchSeconds = scanMarchTime();

        if (marchSeconds == 0) {
            logError(routineLogBearTrapLine("Could not read march time from screen, defaulting to 30 seconds"));
            marchSeconds = 30;

        }

        ImageSearchResultData deploy = templateSearchHelper.locatePattern(
                BEAR_DEPLOY_BUTTON,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_MAX_VALUE)
                        .build());

        if (!deploy.isFound()) {
            logWarning(routineLogBearTrapLine("Deploy button not detected after selecting flag."));
            ownRallyActive.set(false);
            return 0;
        }

        tapInside(deploy);
        sleepTask(500);


        logInfo(routineLogBearTrapLine("Rally deployed finished cleanly. March time: " + marchSeconds + " seconds"));
        return marchSeconds;
    }

private void cleanupFlow() {
        logInfo(routineLogBearTrapLine("Cleaning up Bear Trap state"));

        ownRallyActive.set(false);

        if (rallyResetTask != null && !rallyResetTask.isDone()) {
            rallyResetTask.cancel(false);
            logDebug(routineLogBearTrapLine("Cancelled pending rally reset task"));
        }

        if (rallyScheduler != null && !rallyScheduler.isShutdown()) {
            rallyScheduler.shutdown();
            try {
                if (!rallyScheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                    rallyScheduler.shutdownNow();
                }
                logDebug(routineLogBearTrapLine("Rally scheduler shutdown finished cleanly"));
            } catch (InterruptedException e) {
                rallyScheduler.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }

        requeueDisabledTasksFlow();
    }
}
