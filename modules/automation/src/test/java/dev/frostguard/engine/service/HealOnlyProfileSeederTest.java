package dev.frostguard.engine.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;

class HealOnlyProfileSeederTest {

    @Test
    void copiedProfileOnlyEnablesHealInjured() {
        AccountDescriptor copy = HealOnlyProfileSeeder.healCopy(
                "Main Profile A", "0", 89, 0, "", "Hero", "ABC", "1");

        assertEquals("Heal Main Profile A", copy.getName());
        assertEquals("0", copy.getEmulatorNumber());
        assertTrue(copy.getEnabled());
        assertNull(copy.getSharedLoginPeerProfileId());
        assertEquals("true", copy.getConfigs().get(0).getRawValue());
        assertEquals(ConfigurationKeyEnum.HEAL_INJURED_BOOL, copy.getConfigs().get(0).getSettingKey());
        assertEquals(1, copy.getConfigs().size());
        assertTrue(HealOnlyProfileSeeder.isHealProfile(copy));
    }
}
