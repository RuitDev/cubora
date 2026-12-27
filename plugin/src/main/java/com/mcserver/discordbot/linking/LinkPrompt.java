package com.mcserver.discordbot.linking;

/** What {@code /link} was asked to do. */
public final class LinkPrompt {

    public enum Action { START, SKIP, REDEEM }

    private LinkPrompt() { }

    /** No argument = start linking, {@code skip} = stop asking, anything else is treated as a code to redeem. */
    public static Action parse(String[] args) {
        if (args == null || args.length == 0) return Action.START;
        return args[0].trim().equalsIgnoreCase("skip") ? Action.SKIP : Action.REDEEM;
    }
}
