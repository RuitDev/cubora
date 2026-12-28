package com.mcserver.discordbot.linking;

import com.mcserver.discordbot.util.SettingsStore;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;

import java.util.function.Supplier;

/**
 * Sets a linked member's server nickname to their Minecraft username in every mutual guild the bot can manage, unless
 * that Discord server switched it off. Skipped where the bot lacks MANAGE_NICKNAMES, or the target is the owner or
 * outranks the bot - Discord rejects those and there is nothing to do about it.
 */
public final class NicknameSync {

    /** Per Discord server; on unless it says false. */
    public static final String SETTING = "linked.nickname";

    private final Supplier<JDA> jda;
    private final SettingsStore settings;

    public NicknameSync(Supplier<JDA> jda, SettingsStore settings) {
        this.jda = jda;
        this.settings = settings;
    }

    public void syncAll(String discordId, String minecraftName) {
        JDA bot = jda.get();
        if (bot == null) return;
        for (Guild guild : bot.getGuilds()) {
            if (!on(guild)) continue;
            guild.retrieveMemberById(discordId).queue(member -> {
                if (!canRename(guild, member)) return;
                if (minecraftName.equals(member.getNickname())) return;
                member.modifyNickname(minecraftName).queue(ok -> { }, err -> { });
            }, err -> { /* not a member of this guild */ });
        }
    }

    /** Whether this person owns a Discord server where names follow: Discord lets no bot rename an owner. */
    boolean ownsOne(String discordId) {
        JDA bot = jda.get();
        return bot != null && bot.getGuilds().stream().anyMatch(guild -> guild.getOwnerId().equals(discordId) && on(guild));
    }

    private boolean on(Guild guild) {
        return !"false".equalsIgnoreCase(settings.get(guild.getId(), SETTING, "true"));
    }

    private static boolean canRename(Guild guild, Member member) {
        Member self = guild.getSelfMember();
        if (!self.hasPermission(Permission.NICKNAME_MANAGE)) return false;
        if (guild.getOwnerId().equals(member.getId())) return false;
        return self.canInteract(member);
    }
}
