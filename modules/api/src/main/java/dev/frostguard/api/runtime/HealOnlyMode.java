package dev.frostguard.api.runtime;

import dev.frostguard.api.configs.TpDailyTaskEnum;

/**
 * Heal-only launches watch and run Heal Injured, and nothing else.
 * Farming launches leave Heal Injured out of the scheduler and the Events page.
 * Heal-only Initialize starts the game and leaves an open Heal Injured dialog
 * in place. It does not run shared-login handshake.
 */
public final class HealOnlyMode {
    public static final String PROPERTY = "frostguard.heal.only";
    public static final String ENVIRONMENT = "FROSTGUARD_HEAL_ONLY";

    private HealOnlyMode() {
    }

    public static boolean enabled() {
        return enabled(System.getProperty(PROPERTY), System.getenv(ENVIRONMENT));
    }

    static boolean enabled(String property, String environment) {
        if (property != null && !property.isBlank()) {
            return Boolean.parseBoolean(property.trim());
        }
        return environment != null && Boolean.parseBoolean(environment.trim());
    }

    public static boolean allows(TpDailyTaskEnum task) {
        if (task == null || task == TpDailyTaskEnum.CUSTOM_TASK) {
            return !enabled();
        }
        if (enabled()) {
            return task == TpDailyTaskEnum.INITIALIZE
                    || task == TpDailyTaskEnum.HEAL_INJURED;
        }
        return task != TpDailyTaskEnum.HEAL_INJURED;
    }

    public static boolean showsSidebarModule(String fxmlName) {
        if (!enabled()) {
            return true;
        }
        return "EventsLayout".equals(fxmlName) || "CharacterLayout".equals(fxmlName);
    }
}
