package dev.frostguard.engine.sharedlogin;

/**
 * Human-facing Telegram cue text for assisted shared-login handshakes.
 * NOW is always tapped first; these cues tell the operator what to do in-game next.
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

    public static String botIsWaiter(String humanCharacter) {
        return "On *your* device now: Switch Character → Connect to *"
                + safe(humanCharacter) + "*.\n"
                + "Do it in the game (Telegram is done). Bot will tap Reconnect on its side.";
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
                + "• *I will switch to " + safe(humanCharacter) + "* — open Switch on your device, "
                + "finger on Connect; after the next cue, Connect; bot taps Reconnect.\n\n"
                + "Do not hunt Telegram mid-Connect.";
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "?" : value.trim();
    }
}
