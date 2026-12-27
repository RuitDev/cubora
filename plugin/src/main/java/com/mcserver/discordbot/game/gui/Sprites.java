package com.mcserver.discordbot.game.gui;

import org.bukkit.Bukkit;
import org.bukkit.Material;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Small pictures of items inside a text, which Minecraft can draw since 1.21.9. Older versions get the text alone. */
final class Sprites {

    private static Map<String, String> paths;

    private Sprites() { }

    /** Whether this server's version is that one or newer. */
    static boolean atLeast(int... wanted) {
        return atLeast(Bukkit.getMinecraftVersion(), wanted);
    }

    static boolean atLeast(String version, int... wanted) {
        String[] parts = version.split("[^0-9]+");
        for (int i = 0; i < wanted.length; i++) {
            int have = i < parts.length && !parts[i].isEmpty() ? Integer.parseInt(parts[i]) : 0;
            if (have != wanted[i]) return have > wanted[i];
        }
        return true;
    }

    /** The picture as a part of a text, or null when there is none for it. */
    static Map<String, Object> of(Material icon) {
        if (icon == null || !atLeast(1, 21, 9)) return null;
        String path = paths().get(icon.name().toLowerCase(Locale.ROOT));
        if (path == null) return null;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("object", "atlas");
        out.put("atlas", path.startsWith("item/") && atLeast(1, 21, 11) ? "minecraft:items" : "minecraft:blocks");
        out.put("sprite", "minecraft:" + path);
        return out;
    }

    /** The face of a player. */
    static Map<String, Object> face(String player) {
        if (player == null || !atLeast(1, 21, 9)) return null;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("object", "player");
        out.put("player", Map.of("name", player));
        return out;
    }

    static synchronized Map<String, String> paths() {
        if (paths != null) return paths;
        Map<String, String> out = new HashMap<>();
        try (InputStream in = Sprites.class.getResourceAsStream("/sprites.txt")) {
            if (in != null) {
                BufferedReader lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                    if (line.isBlank() || line.startsWith("#")) continue;
                    int space = line.indexOf(' ');
                    if (space < 0) out.put(line, "item/" + line);
                    else out.put(line.substring(0, space), line.substring(space + 1));
                }
            }
        } catch (IOException e) {
            // Buttons without pictures work as well.
        }
        paths = out;
        return out;
    }
}
