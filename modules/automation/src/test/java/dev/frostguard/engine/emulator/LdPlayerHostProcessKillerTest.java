package dev.frostguard.engine.emulator;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
}
