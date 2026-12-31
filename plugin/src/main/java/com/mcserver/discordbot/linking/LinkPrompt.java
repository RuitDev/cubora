package com.mcserver.discordbot.linking;

/** What {@code /link} was asked to do. */
public final class LinkPrompt {

    public enum Action { START, SKIP, ASK, REDEEM }

    private LinkPrompt() { }

    /** No argument = start linking, {@code none} = has no Discord account, so stop asking, anything else is treated as a code to redeem. */
    public static Action parse(String[] args) {
        if (args == null || args.length == 0) return Action.START;
        return switch (args[0].trim().toLowerCase(java.util.Locale.ROOT)) {
            case "none" -> Action.SKIP;
            case "skip" -> Action.ASK;
            default -> Action.REDEEM;
        };
    }
}
