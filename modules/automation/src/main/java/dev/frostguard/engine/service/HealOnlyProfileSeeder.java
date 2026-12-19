package dev.frostguard.engine.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.ConfigData;
import dev.frostguard.api.runtime.HealOnlyMode;
import dev.frostguard.api.runtime.WorkspacePaths;

/**
 * First heal-only launch copies enabled farming profiles into this workspace
 * with every routine off except Heal Injured.
 */
public final class HealOnlyProfileSeeder {
    private static final Logger LOG = LoggerFactory.getLogger(HealOnlyProfileSeeder.class);
    static final String SOURCE_PROPERTY = "frostguard.heal.source.workspace";

    private HealOnlyProfileSeeder() {
    }

    public static void seedIfEmpty() {
        if (!HealOnlyMode.enabled()) {
            return;
        }
        ProfileService profiles = ProfileService.obtain();
        List<AccountDescriptor> existing = profiles.fetchAllAccounts();
        if (existing.stream().anyMatch(HealOnlyProfileSeeder::isHealProfile)) {
            return;
        }
        Path source = sourceDatabase();
        if (source == null || !Files.isRegularFile(source)) {
            LOG.warn("Heal-only workspace has no profiles and the farming database was not found");
            return;
        }
        List<AccountDescriptor> copies = readEnabledFarmingProfiles(source);
        int created = 0;
        for (AccountDescriptor copy : copies) {
            if (profiles.createAccount(copy)) {
                created++;
            }
        }
        if (created > 0) {
            for (AccountDescriptor account : existing) {
                if (isAutoDefault(account)) {
                    profiles.removeAccount(account);
                }
            }
        }
        LOG.info("Heal-only workspace seeded {} profile(s) that only heal", created);
    }

    static Path sourceDatabase() {
        String configured = System.getProperty(SOURCE_PROPERTY);
        Path root;
        if (configured != null && !configured.isBlank()) {
            root = Path.of(configured.trim());
        } else {
            Path current = WorkspacePaths.current().root();
            Path parent = current.getParent();
            root = parent == null ? null : parent.resolve("default-repaired");
        }
        return root == null ? null : root.resolve("frostguard.db");
    }

    static List<AccountDescriptor> readEnabledFarmingProfiles(Path database) {
        List<AccountDescriptor> copies = new ArrayList<>();
        String url = "jdbc:sqlite:" + database.toAbsolutePath();
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                     "SELECT profile_name, emulator_number, priority, reconnection_time, "
                             + "character_id, character_name, character_alliance_code, character_server "
                             + "FROM profiles WHERE enabled = 1")) {
            while (rows.next()) {
                copies.add(healCopy(
                        rows.getString("profile_name"),
                        rows.getString("emulator_number"),
                        rows.getLong("priority"),
                        rows.getLong("reconnection_time"),
                        rows.getString("character_id"),
                        rows.getString("character_name"),
                        rows.getString("character_alliance_code"),
                        rows.getString("character_server")));
            }
        } catch (Exception ex) {
            LOG.warn("Could not read farming profiles for the heal-only workspace: {}", ex.getMessage());
        }
        return copies;
    }

    static AccountDescriptor healCopy(String sourceName, String emulator, long priority, long reconnect,
                                      String characterId, String characterName, String alliance, String server) {
        String label = sourceName == null || sourceName.isBlank() ? "Heal" : "Heal " + sourceName.trim();
        if (label.length() > 80) {
            label = label.substring(0, 80);
        }
        AccountDescriptor copy = new AccountDescriptor(
                -1L, label, emulator, true, priority, reconnect,
                blankToNull(characterId), blankToNull(characterName),
                blankToNull(alliance), blankToNull(server), null);
        copy.setConfigs(List.of(ConfigData.of(ConfigurationKeyEnum.HEAL_INJURED_BOOL, "true", -1L)));
        return copy;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    static boolean isHealProfile(AccountDescriptor account) {
        return account != null && account.getName() != null && account.getName().startsWith("Heal ");
    }

    static boolean isAutoDefault(AccountDescriptor account) {
        return account != null && "Default".equals(account.getName());
    }
}
