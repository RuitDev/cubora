package com.mcserver.discordbot.game.sound;

import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * {@code /sounds} in the game: pick a sound, record it on a page in the browser, play on. Nothing stops for anyone. The
 * launcher gives the page (core/sound-turns.js), and answers with the same commands as in the challenge, for numbers from
 * {@link #FIRST} on. Main thread only.
 */
final class SoundWishes {

    /** Higher than the challenge ever counts. */
    static final int FIRST = 100_000_000;
    private static final int LAST = 999_999_999;
    private static final int RECORD_SECONDS = 300;
    /** The launcher's way in may have to be fetched first. */
    private static final long PAGE_MS = 75_000;

    private static final class Wish {
        final int number;
        final SoundNames.One sound;
        final long since = System.currentTimeMillis();
        String link;

        Wish(int number, SoundNames.One sound) {
            this.number = number;
            this.sound = sound;
        }
    }

    private final Plugin plugin;
    private final SettingsService settings;
    private final SoundNames names = SoundNames.load();
    private final Supplier<Set<String>> recorded;
    private final BiConsumer<Player, SoundNames.One> made;
    private final Map<UUID, Wish> wishes = new HashMap<>();
    private int next = FIRST;

    /**
     * @param recorded the sounds of the game that were replaced already
     * @param made     the recording of this player is in the pack
     */
    SoundWishes(Plugin plugin, SettingsService settings, Supplier<Set<String>> recorded, BiConsumer<Player, SoundNames.One> made) {
        this.plugin = plugin;
        this.settings = settings;
        this.recorded = recorded;
        this.made = made;
    }

    static boolean is(int number) {
        return number >= FIRST;
    }

    boolean may(Player p) {
        return p.hasPermission(SoundsModule.MANAGE) || settings.getBoolean("sounds.anyone");
    }

    SoundNames names() {
        return names;
    }

    // ---- choosing

    void menu(Player p) {
        Dialogs.Screen screen = Dialogs.screen("Sounds").text(may(p) ? "Pick a sound of the game and make it yourself. Everyone here hears it." : "Pick a sound to hear it.").columns(2);
        for (SoundNames.Group group : names.groups()) {
            screen.button(group.name(), Material.NOTE_BLOCK, v -> group(v, group));
        }
        screen.open(p);
    }

    private void group(Player p, SoundNames.Group group) {
        Set<String> have = recorded.get();
        Dialogs.Screen screen = Dialogs.screen(group.name()).columns(2);
        for (SoundNames.One one : group.sounds()) {
            boolean done = have.contains(one.event());
            screen.button(one.name(), done ? "Somebody recorded this one." : "", done ? Material.LIME_DYE : Material.JUKEBOX, v -> one(v, group, one));
        }
        screen.back(this::menu).open(p);
    }

    private void one(Player p, SoundNames.Group group, SoundNames.One one) {
        Dialogs.Screen screen = Dialogs.screen(one.name())
                .button("Hear the sound", Material.NOTE_BLOCK, v -> {
                    v.playSound(v.getLocation(), one.event(), SoundCategory.MASTER, 1f, 1f);
                    Dialogs.keep(v);
                });
        if (may(p)) screen.button("Record it", Material.JUKEBOX, v -> begin(v, one));
        screen.back(v -> group(v, group)).open(p);
    }

    // ---- recording

    void begin(Player p, SoundNames.One one) {
        if (!may(p)) {
            Msg.err(p, "You don't have permission.");
            return;
        }
        if (SoundTurns.isBedrock(p.getUniqueId())) {
            Msg.err(p, "Recording needs Minecraft Java on a computer.");
            return;
        }
        cancel(p);
        Wish wish = new Wish(next, one);
        next = next == LAST ? FIRST : next + 1;
        wishes.put(p.getUniqueId(), wish);
        say("wish: " + wish.number + " " + p.getName() + " " + one.id() + " " + RECORD_SECONDS);
        Dialogs.screen(one.name()).text("Your recording page is being opened. The first time this can take a minute.")
                .button("Never mind", Material.BARRIER, this::cancel).open(p);
    }

    private void say(String what) {
        plugin.getLogger().info("Cubora sounds " + what); // the launcher reads these lines
    }

    private UUID whose(int number) {
        for (Map.Entry<UUID, Wish> e : wishes.entrySet()) if (e.getValue().number == number) return e.getKey();
        return null;
    }

    /** The page is there. */
    void linked(int number, String url) {
        UUID id = whose(number);
        Player p = id == null ? null : Bukkit.getPlayer(id);
        if (p == null || !url.startsWith("https://")) return;
        Wish wish = wishes.get(id);
        wish.link = url;
        p.sendMessage(LegacyComponentSerializer.legacySection().deserialize("§b§l" + Msg.tr(p, "Click here to record: " + wish.sound.name())).clickEvent(ClickEvent.openUrl(url)));
        open(p);
    }

    /** Shows the screen with the link again. False when there is none. */
    boolean open(Player p) {
        Wish wish = wishes.get(p.getUniqueId());
        if (wish == null || wish.link == null) return false;
        Dialogs.screen("Record: " + wish.sound.name())
                .text("Your browser opens a page where you record it. Allow the microphone there, then come back.")
                .link("Open the recording page", wish.link, Material.JUKEBOX)
                .button("Hear the sound", Material.NOTE_BLOCK, v -> {
                    v.playSound(v.getLocation(), wish.sound.event(), SoundCategory.MASTER, 1f, 1f);
                    Dialogs.keep(v);
                })
                .button("Never mind", Material.BARRIER, this::cancel)
                .open(p);
        return true;
    }

    void made(int number) {
        UUID id = whose(number);
        if (id == null) return;
        Wish wish = wishes.remove(id);
        Player p = Bukkit.getPlayer(id);
        if (p != null) Dialogs.close(p);
        made.accept(p, wish.sound);
    }

    /** The launcher can't open the page, or the player pressed "skip" there. {@code off}: friends may not record. */
    void passed(int number, boolean off) {
        UUID id = whose(number);
        if (id == null) return;
        Wish wish = wishes.remove(id);
        Player p = Bukkit.getPlayer(id);
        if (p == null) return;
        Dialogs.close(p);
        if (wish.link != null) return;
        if (SoundTurns.atHome(p) && p.hasPermission(SoundsModule.MANAGE)) { // the launcher is right there
            say("record: " + p.getName() + " " + wish.sound.id());
            Msg.info(p, "The recording window opens in the Cubora launcher on this computer.");
        } else Msg.err(p, off ? "Recording in the browser is switched off on the Sounds page of the launcher." : "The recording page can not be opened right now. Try again in a minute.");
    }

    /** False when this player records nothing. */
    boolean cancel(Player p) {
        Wish wish = wishes.remove(p.getUniqueId());
        if (wish == null) return false;
        say("over: " + wish.number);
        return true;
    }

    /** Once a second. */
    void tick() {
        long now = System.currentTimeMillis();
        for (Iterator<Map.Entry<UUID, Wish>> all = wishes.entrySet().iterator(); all.hasNext(); ) {
            Map.Entry<UUID, Wish> e = all.next();
            Wish wish = e.getValue();
            boolean silent = wish.link == null && now - wish.since > PAGE_MS;
            if (!silent && now - wish.since < PAGE_MS + RECORD_SECONDS * 1000L) continue;
            all.remove();
            say("over: " + wish.number);
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) continue;
            Dialogs.close(p);
            Msg.err(p, silent ? "Recording needs the Cubora launcher, open on the computer that runs the server." : "The time to record is over. Type /sounds to try again.");
        }
    }

    void stop() {
        for (Wish wish : wishes.values()) say("over: " + wish.number);
        wishes.clear();
    }

    /** A line in the chat that loads the new sounds. */
    static Component hearNow(Player p, String text) {
        return LegacyComponentSerializer.legacySection().deserialize("§b" + Msg.tr(p, text)).clickEvent(ClickEvent.runCommand("/sounds load"));
    }
}
