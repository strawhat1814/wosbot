package dev.frostguard.engine.sharedlogin;

/**
 * Human-facing Telegram cue text for assisted shared-login handshakes.
 * Prep may be long; the Connect/Reconnect race stays short after the in-game NOW.
 */
public final class SharedLoginAssistedCues {

    private SharedLoginAssistedCues() {
    }

    public static String botIsSwitcher(String botCharacter, String humanCharacter) {
        return "Bot will Switch → Connect to *" + safe(botCharacter)
                + "* and kick you.\n"
                + "Stay in the game. When kicked, tap *Reconnect* so you return to *"
                + safe(humanCharacter) + "*.";
    }

    /** Sent right after "I will switch" — human holds Connect confirm, waits for NOW. */
    public static String humanSwitcherArm(String humanCharacter, long armSeconds) {
        return "Stay on Switch → *Connect* to *" + safe(humanCharacter)
                + "* (do not press yet).\n"
                + "Bot arms for " + armSeconds + "s, then sends *NOW*.";
    }

    /** In-game sync gun: human Connects; bot Reconnects on the disconnected emu. */
    public static String humanSwitcherNow(String humanCharacter) {
        return "NOW — tap *Connect* to *" + safe(humanCharacter)
                + "*!\n"
                + "Bot taps *Reconnect* on the disconnected emulator.";
    }

    public static String alreadyReady(String botCharacter) {
        return "Bot already on *" + safe(botCharacter) + "*. No Connect/Reconnect needed.";
    }

    public static String nowPrompt(String humanCharacter, String botCharacter) {
        return "🤝 *Assisted shared login*\n"
                + "You play *" + safe(humanCharacter) + "* · Bot farms *" + safe(botCharacter) + "*\n\n"
                + "Get ready in-game, then pick one:\n"
                + "• *NOW (I am on " + safe(humanCharacter) + ")* — bot will Connect to "
                + safe(botCharacter) + " and kick you; then tap Reconnect.\n"
                + "• *I will switch to " + safe(humanCharacter) + "* — open Switch, stop on "
                + "*Connect* confirm; bot counts ~5s then says NOW; you Connect; bot Reconnects.\n\n"
                + "Do not hunt Telegram mid-Connect.";
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "?" : value.trim();
    }
}
