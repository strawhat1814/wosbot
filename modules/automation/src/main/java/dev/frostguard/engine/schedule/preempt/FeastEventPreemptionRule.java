package dev.frostguard.engine.schedule.preempt;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.emulator.EmulatorController;

/**
 * Preempts when the Feast red-dot HUD appears (tables ready).
 * Uses Trek-HUD-like tolerance (multi-scale @70, then looser fallbacks) —
 * @80 was missing the icon under live city/world scale variance.
 */
public class FeastEventPreemptionRule implements PreemptionRule {

    /** Same ballpark as Tundra Trek HUD icon search. */
    private static final double MATCH_THRESHOLD = 70.0;
    private static final double LOOSE_THRESHOLD = 65.0;
    private static final PointData SEARCH_TL = new PointData(0, 80);
    private static final PointData SEARCH_BR = new PointData(720, 1180);
    /** Short cool-down while the event window is tight; routine also polls every 1 min. */
    private static final long POST_WAVE_COOLDOWN_MS = TimeUnit.MINUTES.toMillis(1);

    private static final Map<Long, Long> waveCooldownUntilMs = new ConcurrentHashMap<>();

    static boolean isEnabled(AccountDescriptor profile) {
        return Boolean.TRUE.equals(
                profile.getConfig(ConfigurationKeyEnum.FEAST_EVENT_BOOL, Boolean.class));
    }

    public static void markWaveFinished(long profileId) {
        waveCooldownUntilMs.put(profileId, System.currentTimeMillis() + POST_WAVE_COOLDOWN_MS);
    }

    public static void clearWaveCooldown(long profileId) {
        waveCooldownUntilMs.remove(profileId);
    }

    static boolean isInPostWaveCooldown(long profileId) {
        Long until = waveCooldownUntilMs.get(profileId);
        if (until == null) {
            return false;
        }
        if (System.currentTimeMillis() >= until) {
            waveCooldownUntilMs.remove(profileId, until);
            return false;
        }
        return true;
    }

    @Override
    public boolean shouldPreempt(EmulatorController controller,
                                 AccountDescriptor profile,
                                 RawImageData screenshot) {
        if (!isEnabled(profile) || profile.getEmulatorNumber() == null) {
            return false;
        }
        if (profile.getId() != null && isInPostWaveCooldown(profile.getId())) {
            return false;
        }
        try {
            return findDottedHud(controller, profile.getEmulatorNumber(), screenshot);
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean findDottedHud(EmulatorController controller,
                                         String device,
                                         RawImageData screenshot) {
        ImageSearchResultData match = controller.locatePatternMultiScale(
                device, screenshot, TemplatesEnum.FEAST_HUD_DOT,
                SEARCH_TL, SEARCH_BR, MATCH_THRESHOLD);
        if (match != null && match.isFound()) {
            return true;
        }
        match = controller.locatePattern(
                device, screenshot, TemplatesEnum.FEAST_HUD_DOT,
                SEARCH_TL, SEARCH_BR, MATCH_THRESHOLD);
        if (match != null && match.isFound()) {
            return true;
        }
        match = controller.locatePatternMultiScale(
                device, screenshot, TemplatesEnum.FEAST_HUD_DOT, LOOSE_THRESHOLD);
        return match != null && match.isFound();
    }

    @Override
    public TpDailyTaskEnum getTaskToExecute() {
        return TpDailyTaskEnum.EVENT_FEAST;
    }

    @Override
    public String getRuleName() {
        return "FeastEventActive";
    }
}
