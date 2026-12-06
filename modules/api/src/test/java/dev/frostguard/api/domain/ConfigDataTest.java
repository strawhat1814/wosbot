package dev.frostguard.api.domain;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;

class ConfigDataTest {

    @Test
    void toleratesUnknownPersistedKeyNamesWithoutThrowing() {
        ConfigData unknown = new ConfigData(1L, "BOOL_CHIEF_ORDER_DOUBLE_TIME", "false");
        assertNull(unknown.getSettingKey());
        assertFalse(unknown.hasKnownSettingKey());
    }

    @Test
    void resolvesKnownPersistedKeyNames() {
        ConfigData known = new ConfigData(
                1L, ConfigurationKeyEnum.TUNDRA_TREK_AWAITING_HUD_CLAIM_BOOL.name(), "true");
        assertTrue(known.hasKnownSettingKey());
        assertTrue(known.asBoolean());
    }
}
