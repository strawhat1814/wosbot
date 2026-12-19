package dev.frostguard.engine.schedule.preempt;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.emulator.EmulatorController;

/**
 * Starts Heal Injured when that dialog title is already open.
 * The routine stops as soon as the title is gone and does not reopen it.
 */
public class HealInjuredPreemptionRule implements PreemptionRule {

    static final double MATCH_THRESHOLD = 85.0;
    static final PointData TITLE_TL = new PointData(180, 200);
    static final PointData TITLE_BR = new PointData(540, 310);

    static boolean isEnabled(AccountDescriptor profile) {
        return dev.frostguard.api.runtime.HealOnlyMode.enabled()
                && Boolean.TRUE.equals(
                profile.getConfig(ConfigurationKeyEnum.HEAL_INJURED_BOOL, Boolean.class));
    }

    @Override
    public boolean shouldPreempt(EmulatorController controller,
                                 AccountDescriptor profile,
                                 RawImageData screenshot) {
        if (!isEnabled(profile) || profile.getEmulatorNumber() == null || screenshot == null) {
            return false;
        }
        try {
            ImageSearchResultData match = controller.locatePattern(
                    profile.getEmulatorNumber(), screenshot, TemplatesEnum.HEAL_INJURED_TITLE,
                    TITLE_TL, TITLE_BR, MATCH_THRESHOLD);
            return match != null && match.isFound();
        } catch (Exception ignored) {
            return false;
        }
    }

    @Override
    public TpDailyTaskEnum getTaskToExecute() {
        return TpDailyTaskEnum.HEAL_INJURED;
    }

    @Override
    public String getRuleName() {
        return "HealInjuredOpen";
    }
}
