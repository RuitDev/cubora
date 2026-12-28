package com.mcserver.discordbot.game.sound;

import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The sounds that can be recorded: the launcher's own list, launcher/src/main/core/sound-list.json. */
final class SoundNames {

    /** @param events the sounds of the game it stands for; the first one exists in every version */
    record One(String id, String name, List<String> events) {
        String event() {
            return events.get(0);
        }
    }

    private final List<One> all = new ArrayList<>();
    private final Map<String, One> byEvent = new HashMap<>();

    static SoundNames load() {
        try (InputStream in = SoundNames.class.getResourceAsStream("/sound-list.json")) {
            if (in == null) throw new IOException("sound-list.json is not in the plugin");
            return new SoundNames(DataArray.fromJson(in));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private SoundNames(DataArray groups) {
        for (int i = 0; i < groups.length(); i++) {
            DataArray sounds = groups.getObject(i).getArray("sounds");
            for (int j = 0; j < sounds.length(); j++) {
                DataObject o = sounds.getObject(j);
                List<String> events = o.getArray("events").stream(DataArray::getString).toList();
                One one = new One(o.getString("id"), o.getString("name"), events);
                all.add(one);
                for (String event : events) byEvent.put(event, one);
            }
        }
    }

    /** Null for a sound nobody can record. */
    One byEvent(String event) {
        return byEvent.get(event);
    }

    List<One> all() {
        return all;
    }
}
