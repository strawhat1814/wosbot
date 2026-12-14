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

    /** SOLO / human-switcher: hold Connect confirm while bot arms (no character re-ask). */
    public static String humanSwitcherArm(String humanCharacter, long armSeconds) {
        return "Phone: stay on Switch → *Connect* to *" + safe(humanCharacter)
                + "* — do *not* press yet.\n"
                + "Arming " + armSeconds + "s, then *NOW* (you Connect; bot Reconnects "
                + "after a short delay).";
    }

    /**
     * Sync gun: NOW is sent first; bot waits {@code reconnectInSeconds} so Telegram
     * can arrive and the human can tap Connect before emu Reconnect.
     */
    public static String humanSwitcherNow(String humanCharacter, long reconnectInSeconds) {
        return "*NOW* — on your *phone* tap *Connect* to *" + safe(humanCharacter)
                + "* immediately.\n"
                + "Bot taps *Reconnect* in *" + reconnectInSeconds
                + "s* — do not tap Reconnect on the phone.";
    }

    public static String alreadyReady(String botCharacter) {
        return "Bot already on *" + safe(botCharacter) + "*. No Connect/Reconnect needed.";
    }

    public static String nowPrompt(String humanCharacter, String botCharacter) {
        return "🤝 *Assisted shared login*\n"
                + "You play *" + safe(humanCharacter) + "* · Bot farms *" + safe(botCharacter) + "*\n\n"
                + "Pick the sync style:\n"
                + "• *Phone Connect sync* — you are on Connect confirm; bot sends NOW then "
                + "Reconnects.\n"
                + "• *Bot Connects* — you are already in-game on "
                + safe(humanCharacter) + "; bot Switch→Connects and kicks you.\n";
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "?" : value.trim();
    }
}
