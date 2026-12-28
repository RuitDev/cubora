package com.mcserver.discordbot.game.skin;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.logging.Logger;

/** The last skin of every player, and the account they chose it from, kept in skins.yml. Safe from any thread. */
class SkinMemory {

    private final File file;
    private final Logger log;
    private final YamlConfiguration yaml;

    SkinMemory(File file, Logger log) {
        this.file = file;
        this.log = log;
        this.yaml = YamlConfiguration.loadConfiguration(file);
    }

    /** Names from Bedrock start with a dot, which would split the key. */
    private static String key(String player) {
        return player.toLowerCase(Locale.ROOT).replace('.', '-');
    }

    synchronized String account(String player) {
        return yaml.getString(key(player) + ".account", player);
    }

    synchronized SkinSource.Skin skin(String player) {
        return new SkinSource.Skin(yaml.getString(key(player) + ".value", ""), yaml.getString(key(player) + ".signature", ""));
    }

    synchronized void keep(String player, String account, SkinSource.Skin skin) {
        String key = key(player);
        if (skin.value().equals(yaml.getString(key + ".value")) && account.equals(yaml.getString(key + ".account"))) return;
        yaml.set(key + ".account", account);
        yaml.set(key + ".value", skin.value());
        yaml.set(key + ".signature", skin.signature());
        try {
            yaml.save(file);
        } catch (IOException e) {
            log.warning("skins.yml could not be saved: " + e.getMessage());
        }
    }
}
