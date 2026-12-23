package dev.frostguard.app.panel.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.PolarTerrorMode;
import dev.frostguard.app.panel.profile.ConfigAux;
import dev.frostguard.app.panel.profile.IProfileChangeObserver;
import dev.frostguard.app.panel.profile.ProfileAux;
import dev.frostguard.app.shared.JavaFxToolkit;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;

class PolarTerrorLayoutUxTest {

    @BeforeAll
    static void startJavaFx() throws Exception {
        JavaFxToolkit.start();
    }

    @Test
    void loadsTheStoredUnlimitedHuntDateWithoutChangingOperationMode() throws Exception {
        LoadedPolarView view = loadPolarView();
        view.controller.onProfileLoad(polarProfile("2026-12-23"));

        assertEquals(LocalDate.of(2026, 12, 23), view.unlimitedHuntDate.getValue());
        assertEquals(PolarTerrorMode.SPECIAL_REWARDS.getDisplayName(), view.operationMode.getValue());
    }

    @Test
    void clearingTheUnlimitedHuntDatePublishesAnEmptyOverride() throws Exception {
        LoadedPolarView view = loadPolarView();
        RecordingObserver observer = new RecordingObserver();
        view.controller.attachProfileListener(observer);
        view.controller.onProfileLoad(polarProfile("2026-12-23"));

        view.clearUnlimitedHuntDate.fire();

        assertNull(view.unlimitedHuntDate.getValue());
        assertEquals("", observer.lastValue(ConfigurationKeyEnum.POLAR_TERROR_UNLIMITED_HUNT_DATE_STRING));
        assertEquals(PolarTerrorMode.SPECIAL_REWARDS.getDisplayName(), view.operationMode.getValue());
    }

    private static ProfileAux polarProfile(String unlimitedHuntDate) {
        ProfileAux profile = new ProfileAux(1L, "Default", "0", true, 50L, "", 0L,
                "", "", "", "");
        profile.setConfigs(new ArrayList<>(List.of(
                new ConfigAux(ConfigurationKeyEnum.POLAR_TERROR_ENABLED_BOOL.name(), "true"),
                new ConfigAux(ConfigurationKeyEnum.POLAR_TERROR_MODE_STRING.name(),
                        PolarTerrorMode.SPECIAL_REWARDS.getDisplayName()),
                new ConfigAux(ConfigurationKeyEnum.POLAR_TERROR_UNLIMITED_HUNT_DATE_STRING.name(),
                        unlimitedHuntDate))));
        return profile;
    }

    @SuppressWarnings("unchecked")
    private static LoadedPolarView loadPolarView() throws Exception {
        FXMLLoader loader = new FXMLLoader(
                PolarTerrorLayoutController.class.getResource("/layout/PolarTerrorLayout.fxml"));
        PolarTerrorLayoutController controller = new PolarTerrorLayoutController();
        loader.setController(controller);
        loader.load();
        Map<String, Object> namespace = loader.getNamespace();
        return new LoadedPolarView(
                controller,
                (ComboBox<String>) namespace.get("comboBoxPolarTerrorMode"),
                (DatePicker) namespace.get("datePickerPolarUnlimitedHunt"),
                (Button) namespace.get("buttonClearPolarUnlimitedHunt"));
    }

    private record LoadedPolarView(
            PolarTerrorLayoutController controller,
            ComboBox<String> operationMode,
            DatePicker unlimitedHuntDate,
            Button clearUnlimitedHuntDate) {
    }

    private static final class RecordingObserver implements IProfileChangeObserver {
        private final List<Map.Entry<ConfigurationKeyEnum, Object>> changes = new ArrayList<>();

        @Override
        public void notifyProfileChange(ConfigurationKeyEnum key, Object value) {
            changes.add(Map.entry(key, value));
        }

        String lastValue(ConfigurationKeyEnum key) {
            for (int i = changes.size() - 1; i >= 0; i--) {
                if (changes.get(i).getKey() == key) {
                    Object value = changes.get(i).getValue();
                    return value == null ? null : value.toString();
                }
            }
            return null;
        }
    }
}
