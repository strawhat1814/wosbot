package dev.frostguard.engine.emulator;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class LdPlayerHostProcessKillerTest {

    @Test
    void matchesDnplayerIndexTokenAndRejectsPrefixCollisions() {
        assertTrue(LdPlayerHostProcessKiller.commandLineOwnsIndex(
                "\"C:\\LDPlayer\\LDPlayer14\\dnplayer.exe\" index=4", "4"));
        assertTrue(LdPlayerHostProcessKiller.commandLineOwnsIndex(
                "C:\\LDPlayer\\LDPlayer14\\dnplayer.exe index=4|", "4"));
        assertFalse(LdPlayerHostProcessKiller.commandLineOwnsIndex(
                "\"C:\\LDPlayer\\LDPlayer14\\dnplayer.exe\" index=40", "4"));
        assertFalse(LdPlayerHostProcessKiller.commandLineOwnsIndex(
                "\"C:\\LDPlayer\\LDPlayer14\\dnplayer.exe\" index=4", "40"));
    }

    @Test
    void matchesHeadlessLeidianCommentAndRejectsPrefixCollisions() {
        assertTrue(LdPlayerHostProcessKiller.commandLineOwnsIndex(
                "\"C:\\Program Files\\ldplayer9box\\Ld9BoxHeadless.exe\" "
                        + "--comment leidian4 --startvm 20160302-aaaa-aaaa-3713-000000000004",
                "4"));
        assertFalse(LdPlayerHostProcessKiller.commandLineOwnsIndex(
                "\"C:\\Program Files\\ldplayer9box\\Ld9BoxHeadless.exe\" --comment leidian40",
                "4"));
        assertFalse(LdPlayerHostProcessKiller.commandLineOwnsIndex(
                "\"C:\\Program Files\\ldplayer9box\\Ld9BoxHeadless.exe\" --comment leidian4",
                "40"));
    }

    @Test
    void ignoresUnrelatedProcessesAndBlankInput() {
        assertFalse(LdPlayerHostProcessKiller.commandLineOwnsIndex(
                "C:\\LDPlayer\\LDPlayer14\\adb.exe", "4"));
        assertFalse(LdPlayerHostProcessKiller.commandLineOwnsIndex(
                "C:\\Windows\\System32\\notepad.exe", "4"));
        assertFalse(LdPlayerHostProcessKiller.commandLineOwnsIndex(null, "4"));
        assertFalse(LdPlayerHostProcessKiller.commandLineOwnsIndex("dnplayer index=4", null));
        assertFalse(LdPlayerHostProcessKiller.commandLineOwnsIndex("dnplayer index=x", "x"));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void windowsCimFallbackSeesLivingLeidianWhenPresent() {
        Set<Long> for4 = LdPlayerHostProcessKiller.findPidsViaWindowsCim("4");
        Set<Long> for6 = LdPlayerHostProcessKiller.findPidsViaWindowsCim("6");
        Set<Long> for7 = LdPlayerHostProcessKiller.findPidsViaWindowsCim("7");
        boolean anyLive = !for4.isEmpty() || !for6.isEmpty() || !for7.isEmpty();
        assumeTrue(anyLive, "No living Ld9BoxHeadless for indexes 4/6/7 on this host");
        assertTrue(anyLive);
        if (!for4.isEmpty()) {
            assertTrue(LdPlayerHostProcessKiller.anyAliveForIndex("4"));
        }
    }
}
