package dev.frostguard.engine.sharedlogin;

/**
 * Human-facing Telegram cue text for assisted shared-login handshakes.
 * Sync NOW cues stay plain text (no Markdown) so delivery cannot fail on parse.
 */
public final class SharedLoginAssistedCues {

    private SharedLoginAssistedCues() {
    }

    public static String botIsSwitcher(String botCharacter, String humanCharacter) {
        return "Bot will Switch → Connect to " + safe(botCharacter)
                + " and kick you.\n"
                + "Stay in the game. When kicked, tap Reconnect so you return to "
                + safe(humanCharacter) + ".";
    }

    /** SOLO / human-switcher: hold Connect confirm while bot arms (plain text). */
    public static String humanSwitcherArm(String humanCharacter, long armSeconds) {
        return "Phone: stay on Switch → Connect to " + safe(humanCharacter)
                + " — do NOT press yet.\n"
                + "Arming " + armSeconds + "s, then NOW (you Connect; bot Reconnects after a short delay).";
    }

    /**
     * Sync gun — plain text only. Bot waits {@code reconnectInSeconds} after this
     * is confirmed delivered before tapping Reconnect.
     */
    public static String humanSwitcherNow(String humanCharacter, long reconnectInSeconds) {
        return "NOW — on your PHONE tap CONNECT to " + safe(humanCharacter)
                + " immediately.\n"
                + "Bot taps Reconnect in " + reconnectInSeconds
                + "s. Do NOT tap Reconnect on the phone.";
    }

    public static String alreadyReady(String botCharacter) {
        return "Bot already on " + safe(botCharacter) + ". No Connect/Reconnect needed.";
    }

    public static String nowPrompt(String humanCharacter, String botCharacter) {
        return "Assisted shared login\n"
                + "You play " + safe(humanCharacter) + " · Bot farms " + safe(botCharacter) + "\n\n"
                + "Pick the sync style:\n"
                + "• Phone Connect sync — you are on Connect confirm; bot sends NOW then Reconnects.\n"
                + "• Bot Connects — you are already in-game on "
                + safe(humanCharacter) + "; bot Switch→Connects and kicks you.\n";
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "?" : value.trim();
    }
}
