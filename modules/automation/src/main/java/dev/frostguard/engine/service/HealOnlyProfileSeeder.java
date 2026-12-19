package dev.frostguard.engine.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.ConfigData;
import dev.frostguard.api.runtime.HealOnlyMode;
import dev.frostguard.api.runtime.WorkspacePaths;

/**
 * Heal-only launches copy farming emulator settings and seed heal profiles.
 * Shared-login peers may still be copied; heal-only Initialize does not
 * handshake.
 */
public final class HealOnlyProfileSeeder {
    private static final Logger LOG = LoggerFactory.getLogger(HealOnlyProfileSeeder.class);
    static final String SOURCE_PROPERTY = "frostguard.heal.source.workspace";
    static final List<ConfigurationKeyEnum> INHERITED_EMULATOR_KEYS = List.of(
            ConfigurationKeyEnum.CURRENT_EMULATOR_STRING,
            ConfigurationKeyEnum.MUMU_PATH_STRING,
            ConfigurationKeyEnum.MAX_RUNNING_EMULATORS_INT,
            ConfigurationKeyEnum.EMULATOR_LAUNCH_DELAY_MS_INT,
            ConfigurationKeyEnum.GAME_VERSION_STRING);

    private HealOnlyProfileSeeder() {
    }

    public static void prepareWorkspace() {
        if (!HealOnlyMode.enabled()) {
            return;
        }
        Path source = sourceDatabase();
        inheritFarmingEmulatorSettings(source);
        seedIfEmpty();
        relinkSharedLoginPeers(source);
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

    static void inheritFarmingEmulatorSettings(Path database) {
        if (database == null || !Files.isRegularFile(database)) {
            LOG.warn("Heal-only workspace could not inherit farming emulator settings");
            return;
        }
        Map<String, String> farming = readGlobalSettings(database, INHERITED_EMULATOR_KEYS);
        ConfigService configs = ConfigService.obtain();
        int written = 0;
        for (ConfigurationKeyEnum key : INHERITED_EMULATOR_KEYS) {
            String value = farming.get(key.name());
            if (value == null || value.isBlank()) {
                continue;
            }
            if (configs.writeGlobalSetting(key, value)) {
                written++;
            }
        }
        LOG.info("Heal-only workspace inherited {} emulator setting(s) from farming, emulator={}",
                written, farming.getOrDefault(ConfigurationKeyEnum.CURRENT_EMULATOR_STRING.name(), "unknown"));
    }

    static Map<String, String> readGlobalSettings(Path database, List<ConfigurationKeyEnum> keys) {
        Map<String, String> values = new LinkedHashMap<>();
        if (database == null || keys == null || keys.isEmpty()) {
            return values;
        }
        String placeholders = String.join(",", keys.stream().map(key -> "?").toList());
        String sql = "SELECT config_key, value FROM config WHERE profile_id IS NULL AND config_key IN ("
                + placeholders + ")";
        String url = "jdbc:sqlite:" + database.toAbsolutePath();
        try (Connection connection = DriverManager.getConnection(url);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            int index = 1;
            for (ConfigurationKeyEnum key : keys) {
                statement.setString(index++, key.name());
            }
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    values.put(rows.getString("config_key"), rows.getString("value"));
                }
            }
        } catch (Exception ex) {
            LOG.warn("Could not read farming emulator settings for the heal-only workspace: {}", ex.getMessage());
        }
        return values;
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

    static List<FarmingIdentity> readEnabledFarmingIdentities(Path database) {
        List<FarmingIdentity> identities = new ArrayList<>();
        if (database == null || !Files.isRegularFile(database)) {
            return identities;
        }
        String url = "jdbc:sqlite:" + database.toAbsolutePath();
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                     "SELECT id, profile_name, shared_login_peer_profile_id FROM profiles WHERE enabled = 1")) {
            while (rows.next()) {
                long peer = rows.getLong("shared_login_peer_profile_id");
                identities.add(new FarmingIdentity(
                        rows.getLong("id"),
                        rows.getString("profile_name"),
                        rows.wasNull() ? null : peer));
            }
        } catch (Exception ex) {
            LOG.warn("Could not read farming shared-login peers for the heal-only workspace: {}", ex.getMessage());
        }
        return identities;
    }

    static void relinkSharedLoginPeers(Path database) {
        List<FarmingIdentity> farming = readEnabledFarmingIdentities(database);
        if (farming.isEmpty()) {
            return;
        }
        ProfileService profiles = ProfileService.obtain();
        Map<String, AccountDescriptor> healByName = new HashMap<>();
        for (AccountDescriptor account : profiles.fetchAllAccounts()) {
            if (account != null && account.getName() != null) {
                healByName.put(account.getName(), account);
            }
        }
        Map<Long, String> farmingNames = new HashMap<>();
        for (FarmingIdentity identity : farming) {
            farmingNames.put(identity.id(), identity.name());
        }
        int linked = 0;
        for (FarmingIdentity identity : farming) {
            AccountDescriptor heal = healByName.get(healName(identity.name()));
            if (heal == null) {
                continue;
            }
            Long mappedPeer = mappedHealPeerId(identity.peerId(), farmingNames, healByName);
            if (Objects.equals(heal.getSharedLoginPeerProfileId(), mappedPeer)) {
                continue;
            }
            heal.setSharedLoginPeerProfileId(mappedPeer);
            if (profiles.persistAccount(heal)) {
                linked++;
            }
        }
        if (linked > 0) {
            LOG.info("Heal-only workspace linked {} shared-login peer(s) for Initialize handshake", linked);
        }
    }

    static Long mappedHealPeerId(Long farmingPeerId, Map<Long, String> farmingNames,
                                 Map<String, AccountDescriptor> healByName) {
        if (farmingPeerId == null || farmingNames == null || healByName == null) {
            return null;
        }
        String peerName = farmingNames.get(farmingPeerId);
        if (peerName == null) {
            return null;
        }
        AccountDescriptor peer = healByName.get(healName(peerName));
        return peer == null ? null : peer.getId();
    }

    static AccountDescriptor healCopy(String sourceName, String emulator, long priority, long reconnect,
                                      String characterId, String characterName, String alliance, String server) {
        String label = healName(sourceName);
        AccountDescriptor copy = new AccountDescriptor(
                -1L, label, emulator, true, priority, reconnect,
                blankToNull(characterId), blankToNull(characterName),
                blankToNull(alliance), blankToNull(server), null);
        copy.setConfigs(List.of(ConfigData.of(ConfigurationKeyEnum.HEAL_INJURED_BOOL, "true", -1L)));
        return copy;
    }

    static String healName(String sourceName) {
        String label = sourceName == null || sourceName.isBlank() ? "Heal" : "Heal " + sourceName.trim();
        if (label.length() > 80) {
            return label.substring(0, 80);
        }
        return label;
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

    record FarmingIdentity(long id, String name, Long peerId) {
    }
}
