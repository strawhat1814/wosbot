package dev.frostguard.tasks.events;

import java.time.LocalDateTime;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.schedule.preempt.FeastEventPreemptionRule;
import dev.frostguard.engine.service.TelegramBotService;

/**
 * Feast wave collector.
 * <p>
 * Keep tapping HUD until yellow Extra Course ({@code FEAST_END}); Eat when
 * available. Dot disappearing is not done. After Extra Course: back out and
 * poll again every minute for the red-dot HUD.
 */
public class FeastEventRoutine extends DelayedTask {

    private static final int MAX_ROUNDS = 30;
    private static final int POLL_MINUTES = 1;
    private static final long AFTER_HUD_MS = 400L;
    private static final long AFTER_EAT_MS = 400L;
    private static final long SETTLE_MS = 250L;

    /** City/world icon strip — same idea as Tundra Trek HUD search. */
    private static final AreaData HUD_AREA = AreaData.of(0, 80, 720, 1180);

    /** Trek HUD uses @70; @80 was missing Feast under live scale variance. */
    private static final SearchConfig HUD_DOT_MS = SearchConfig.builder()
            .withMaxAttempts(3)
            .withDelay(100L)
            .withThreshold(70)
            .withArea(HUD_AREA)
            .build();

    private static final SearchConfig HUD_DOT_LOOSE = SearchConfig.builder()
            .withMaxAttempts(2)
            .withDelay(80L)
            .withThreshold(65)
            .build();

    private static final SearchConfig HUD_MS = SearchConfig.builder()
            .withMaxAttempts(2)
            .withDelay(100L)
            .withThreshold(70)
            .withArea(HUD_AREA)
            .build();

    private static final SearchConfig EAT_SEARCH = SearchConfig.builder()
            .withMaxAttempts(2)
            .withDelay(80L)
            .withThreshold(72)
            .build();

    private static final SearchConfig END_SEARCH = SearchConfig.builder()
            .withMaxAttempts(2)
            .withDelay(80L)
            .withThreshold(70)
            .build();

    public FeastEventRoutine(AccountDescriptor profile, TpDailyTaskEnum tpDailyTask) {
        super(profile, tpDailyTask);
    }

    @Override
    public LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.ANY;
    }

    @Override
    protected void execute() {
        FeastEventPreemptionRule.clearWaveCooldown(profile.getId());

        ImageSearchResultData ready = findDottedHud();
        if (ready == null || !ready.isFound()) {
            logInfo("Feast: no red-dot HUD @70 — next check in " + POLL_MINUTES + " min");
            scheduleNextPoll();
            return;
        }

        logInfo("Feast wave — tap HUD until Extra Course (match @70 multi-scale)");
        int eats = 0;
        boolean waveEnded = false;

        try {
            for (int round = 1; round <= MAX_ROUNDS; round++) {
                if (isEndButtonVisible()) {
                    waveEnded = true;
                    logInfo("Feast Extra Course after " + eats + " eat(s) — wave over");
                    pressBack();
                    sleepTask(SETTLE_MS);
                    break;
                }

                ImageSearchResultData eat = findEat();
                if (eat != null && eat.isFound()) {
                    logDebug("Feast round " + round + ": tap Eat");
                    tapInside(eat);
                    eats++;
                    notifyEat(eats);
                    sleepTask(AFTER_EAT_MS);
                    continue;
                }

                ImageSearchResultData hud = findHudToTap();
                if (hud != null && hud.isFound()) {
                    logDebug("Feast round " + round + ": tap HUD");
                    tapInside(hud);
                    sleepTask(AFTER_HUD_MS);
                    continue;
                }

                logDebug("Feast round " + round + ": settle (no HUD/Eat/Extra Course yet)");
                sleepTask(SETTLE_MS);
            }

            if (!waveEnded) {
                if (isEndButtonVisible()) {
                    logInfo("Feast Extra Course after " + eats + " eat(s) — wave over");
                    pressBack();
                    sleepTask(SETTLE_MS);
                } else {
                    logWarning("Feast: Extra Course not seen after " + MAX_ROUNDS
                            + " rounds / " + eats + " eat(s)");
                }
            }
        } finally {
            FeastEventPreemptionRule.markWaveFinished(profile.getId());
            scheduleNextPoll();
        }
    }

    private ImageSearchResultData findDottedHud() {
        ImageSearchResultData hit = templateSearchHelper.locatePatternMultiScale(
                TemplatesEnum.FEAST_HUD_DOT, HUD_DOT_MS);
        if (hit != null && hit.isFound()) {
            return hit;
        }
        hit = templateSearchHelper.locatePatternMono(TemplatesEnum.FEAST_HUD_DOT, HUD_DOT_MS);
        if (hit != null && hit.isFound()) {
            return hit;
        }
        return templateSearchHelper.locatePatternMultiScale(
                TemplatesEnum.FEAST_HUD_DOT, HUD_DOT_LOOSE);
    }

    private ImageSearchResultData findHudToTap() {
        ImageSearchResultData dotted = findDottedHud();
        if (dotted != null && dotted.isFound()) {
            return dotted;
        }
        ImageSearchResultData plain = templateSearchHelper.locatePatternMultiScale(
                TemplatesEnum.FEAST_HUD, HUD_MS);
        if (plain != null && plain.isFound()) {
            return plain;
        }
        return templateSearchHelper.locatePatternMono(TemplatesEnum.FEAST_HUD, HUD_MS);
    }

    private ImageSearchResultData findEat() {
        ImageSearchResultData eat = templateSearchHelper.locatePatternMultiScale(
                TemplatesEnum.FEAST_EAT, EAT_SEARCH);
        if (eat != null && eat.isFound()) {
            return eat;
        }
        return templateSearchHelper.locatePattern(TemplatesEnum.FEAST_EAT, EAT_SEARCH);
    }

    private boolean isEndButtonVisible() {
        try {
            ImageSearchResultData end = templateSearchHelper.locatePatternMultiScale(
                    TemplatesEnum.FEAST_END, END_SEARCH);
            if (end != null && end.isFound()) {
                return true;
            }
            end = templateSearchHelper.locatePattern(TemplatesEnum.FEAST_END, END_SEARCH);
            return end != null && end.isFound();
        } catch (Exception ex) {
            logDebug("Feast end-button search error: " + ex.getMessage());
            return false;
        }
    }

    private void scheduleNextPoll() {
        if (!Boolean.TRUE.equals(profile.getConfig(ConfigurationKeyEnum.FEAST_EVENT_BOOL, Boolean.class))) {
            setRecurring(false);
            logInfo("Feast disabled — not polling");
            return;
        }
        setRecurring(true);
        LocalDateTime next = LocalDateTime.now().plusMinutes(POLL_MINUTES);
        rescheduleExact(next);
        logInfo("Feast next red-dot check at " + next.toLocalTime() + " (+" + POLL_MINUTES + " min)");
    }

    /** Telegram: {@code ProfileName:eat n} after each successful Eat tap. */
    private void notifyEat(int eatCount) {
        String line = profile.getName() + ":eat " + eatCount;
        try {
            TelegramBotService.getInstance().notifyAllowedChat(line);
        } catch (Exception e) {
            logDebug("Telegram feast notify skipped: " + e.getMessage());
        }
    }
}
