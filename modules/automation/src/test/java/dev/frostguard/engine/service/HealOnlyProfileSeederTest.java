package dev.frostguard.engine.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;

class HealOnlyProfileSeederTest {

    @TempDir
    Path tempDir;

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

    @Test
    void farmingSharedLoginPeersMapOntoHealProfiles() {
        AccountDescriptor healA = new AccountDescriptor(2L);
        healA.setDisplayName("Heal Main Profile A");
        AccountDescriptor healB = new AccountDescriptor(3L);
        healB.setDisplayName("Heal Main Profile B");

        Long mapped = HealOnlyProfileSeeder.mappedHealPeerId(
                9L,
                Map.of(8L, "Main Profile A", 9L, "Main Profile B"),
                Map.of("Heal Main Profile A", healA, "Heal Main Profile B", healB));

        assertEquals(3L, mapped);
        assertNull(HealOnlyProfileSeeder.mappedHealPeerId(
                null,
                Map.of(8L, "Main Profile A"),
                Map.of("Heal Main Profile A", healA)));
    }

    @Test
    void farmingMuMuSettingsAreReadForTheHealWorkspace() throws Exception {
        Path database = tempDir.resolve("farming.db");
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE config (id INTEGER PRIMARY KEY, value varchar(255), "
                    + "config_key varchar(255), tp_config_id INTEGER, profile_id bigint)");
            statement.execute("INSERT INTO config (value, config_key, tp_config_id, profile_id) VALUES "
                    + "('MUMU', 'CURRENT_EMULATOR_STRING', 1, NULL)");
            statement.execute("INSERT INTO config (value, config_key, tp_config_id, profile_id) VALUES "
                    + "('F:\\Program Files\\Netease\\MuMuPlayer\\nx_main', 'MUMU_PATH_STRING', 1, NULL)");
            statement.execute("INSERT INTO config (value, config_key, tp_config_id, profile_id) VALUES "
                    + "('4', 'MAX_RUNNING_EMULATORS_INT', 1, NULL)");
        }

        Map<String, String> settings = HealOnlyProfileSeeder.readGlobalSettings(
                database, HealOnlyProfileSeeder.INHERITED_EMULATOR_KEYS);

        assertEquals("MUMU", settings.get("CURRENT_EMULATOR_STRING"));
        assertEquals("F:\\Program Files\\Netease\\MuMuPlayer\\nx_main", settings.get("MUMU_PATH_STRING"));
        assertEquals("4", settings.get("MAX_RUNNING_EMULATORS_INT"));
    }
}
