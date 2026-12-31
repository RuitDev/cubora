package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Every theme file in {@code resources/themes}, with every answer {@code /setup} can get. A new theme file is tested by itself. */
class BlueprintTest {

    private static final Look CLASSIC = Look.parse("{\"id\":\"t\",\"name\":\"T\",\"emoji\":\"💬\",\"description\":\"d\",\"color\":\"#ffffff\"}");

    private static List<SetupChoices> everyAnswer(String look) {
        List<SetupChoices> all = new ArrayList<>();
        for (Blueprint.Audience a : Blueprint.Audience.values()) {
            for (Set<String> uses : List.of(a.usualUses(), Set.<String>of(), Set.copyOf(Theme.FEATURES), Set.of("tickets"))) {
                all.add(new SetupChoices(a, uses, look, Set.of(), Map.of()));
            }
        }
        return all;
    }

    private static Set<String> keys(Theme theme) {
        return new CustomThemeEditor(theme).items().stream().map(CustomThemeEditor.Item::key).collect(Collectors.toSet());
    }

    private static Theme compose(Blueprint.Audience audience, String... uses) {
        return Blueprint.compose(new SetupChoices(audience, Set.of(uses), "t", Set.of(), Map.of()), CLASSIC);
    }

    @Test
    void everyShippedThemeBuildsWithEveryAnswer() {
        List<Look> looks = ThemeLoader.bundled();
        assertTrue(looks.size() >= 5, "the themes of resources/themes are found");
        assertEquals(SetupChoices.DEFAULT_LOOK, looks.get(0).id());
        assertEquals(looks.size(), looks.stream().map(Look::id).distinct().count());
        assertEquals(looks.size(), looks.stream().map(Look::name).distinct().count());
        for (Look look : looks) {
            for (SetupChoices choices : everyAnswer(look.id())) {
                Theme theme = Blueprint.compose(choices, look); // refuses two parts with one name
                Set<String> keys = keys(theme);
                theme.bindings().forEach((setting, key) -> {
                    assertTrue(Theme.BINDING_KEYS.contains(setting), setting);
                    assertTrue(keys.contains(key), look.id() + " points " + setting + " at " + key);
                });
                theme.roles().forEach(r -> assertTrue(Theme.SAFE_PERMISSIONS.containsAll(r.permissions()), r.key()));
                assertTrue(theme.roles().stream().anyMatch(Theme.RoleDef::staff));
                assertEquals(choices.uses().contains("bridge"), theme.bindings().containsKey("bridge-channel"));
                for (Theme.CategoryDef category : theme.categories()) {
                    assertTrue(category.name().length() <= 100, category.name());
                    for (Theme.ChannelDef channel : category.channels()) {
                        assertTrue(channel.name().length() <= 100 && !channel.name().contains(" ") || channel.kind() == Theme.Kind.VOICE, channel.name());
                        ThemeRules.requireChannelAccess(channel.key(), channel.access(), category.key(), category.access());
                    }
                }
            }
        }
    }

    @Test
    void aNewServerIsSmallAndExtrasAreAddedOneByOne() {
        Theme small = Blueprint.compose(SetupChoices.usual(Blueprint.Audience.FRIENDS), CLASSIC);
        assertEquals(List.of("welcome", "rules", "announcements", "links", "chat", "suggestions", "memes", "lounge", "mining", "building", "staff-chat", "logs"),
                small.categories().stream().flatMap(c -> c.channels().stream()).map(Theme.ChannelDef::key).toList());
        Set<String> before = keys(small);
        for (Blueprint.Use use : Blueprint.USES) {
            if (use.basic() || Blueprint.Audience.FRIENDS.usualUses().contains(use.key())) continue;
            Set<String> uses = new HashSet<>(Blueprint.Audience.FRIENDS.usualUses());
            uses.add(use.key());
            Set<String> with = keys(compose(Blueprint.Audience.FRIENDS, uses.toArray(String[]::new)));
            assertTrue(with.containsAll(before) && with.size() > before.size(), use.key() + " adds nothing");
        }
        Set<String> none = keys(compose(Blueprint.Audience.COMMUNITY));
        for (String key : List.of("suggestions", "tickets", "lounge", "events", "memes")) assertFalse(none.contains(key), key);
    }

    @Test
    void everythingThatCanBeSwitchedIsAFeatureAThemeKnows() {
        for (Blueprint.Use use : Blueprint.USES) assertTrue(Theme.FEATURES.contains(use.key()), use.key());
    }

    @Test
    void onlyAdminsAndTheBotWriteInTheFirstCategory() {
        Theme.CategoryDef first = Blueprint.compose(SetupChoices.usual(Blueprint.Audience.COMMUNITY), CLASSIC).categories().get(0);
        for (Theme.ChannelDef channel : first.channels()) assertEquals(Theme.Access.NEWS, channel.access(), channel.key());
    }

    @Test
    void answersFromBeforeTheExtrasKeepWhatTheyStoodForAndGetTicketsBack() {
        SetupChoices old = SetupChoices.decode("audience=community\nsize=large\nuses=bridge,voice,events\nlook=dot\nremove=");
        assertTrue(old.uses().containsAll(Set.of("bridge", "voice", "events", "giveaways", "tickets", "suggestions", "helpers", "modlog", "morevoice", "team")));
        assertEquals(Set.of("bridge", "suggestions", "tickets"), SetupChoices.decode("audience=friends\nsize=small\nuses=bridge").uses());
        assertEquals(Set.of("bridge"), SetupChoices.decode("audience=friends\nuses=bridge").uses(), "what is switched off now stays off");
    }

    @Test
    void oneListOfTicksLeavesTheOtherAlone() {
        SetupChoices c = SetupChoices.usual(Blueprint.Audience.FRIENDS).withPart(false, List.of("memes")).withPart(true, List.of("bridge"));
        assertEquals(Set.of("bridge", "memes"), c.uses());
    }

    @Test
    void everyServerStartsWithTheSameUsefulCategory() {
        for (Blueprint.Audience audience : Blueprint.Audience.values()) {
            Theme.CategoryDef first = compose(audience).categories().get(0);
            assertEquals("info", first.key());
            assertTrue(first.channels().stream().map(Theme.ChannelDef::key).toList().containsAll(List.of("welcome", "rules", "announcements", "links")));
        }
    }

    @Test
    void theModerationLogFallsBackToTheOneLogOfASmallServer() {
        assertEquals("logs", compose(Blueprint.Audience.FRIENDS).bindings().get("log-channel"));
        assertEquals("mod-logs", compose(Blueprint.Audience.COMMUNITY, "modlog").bindings().get("log-channel"));
        assertEquals("support", compose(Blueprint.Audience.FRIENDS, "tickets").bindings().get("ticket-category"));
    }

    @Test
    void thereIsOneChatForDiscordAndMinecraft() {
        Theme theme = compose(Blueprint.Audience.COMMUNITY, "bridge");
        assertEquals("chat", theme.bindings().get("bridge-channel"));
        assertTrue(theme.categories().stream().flatMap(c -> c.channels().stream()).noneMatch(c -> c.name().contains("minecraft-chat")));
        assertEquals("💬」general", theme.categories().stream().flatMap(c -> c.channels().stream())
                .filter(c -> c.key().equals("chat")).findFirst().orElseThrow().name());
    }

    @Test
    void theDefaultIsTheOwnersOwnStyleAndEveryThemeIsShownByItsGeneralChannel() {
        List<Look> looks = ThemeLoader.bundled();
        assertEquals("⨠「💬」general", Blueprint.sample(looks.get(0)));
        assertEquals(looks.size(), looks.stream().map(Blueprint::sample).distinct().count());
        for (Look look : looks) assertTrue(Blueprint.sample(look).endsWith("general"), look.id());
    }

    @Test
    void aServerBuiltWithAThemeThatIsGoneGetsTheDefault() {
        ThemeLoader.Library library = new ThemeLoader.Library(ThemeLoader.bundled(), List.of());
        assertEquals("classic", library.look("cozy").id());
        assertEquals(null, library.look("never-was"));
    }

    private static String refused(String extra) {
        String json = "{\"id\":\"x\",\"name\":\"X\",\"emoji\":\"x\",\"description\":\"d\",\"color\":\"#000000\"" + extra + "}";
        return assertThrows(IllegalArgumentException.class, () -> Look.parse(json)).getMessage();
    }

    @Test
    void aBadThemeFileIsRefusedWithTheReason() {
        assertTrue(refused(",\"text\":\"{emoji}\"").contains("{name}"));
        assertTrue(refused(",\"text\":\"[{emoji}] {name}\"").contains("Discord removes"));
        assertTrue(refused(",\"emojis\":{\"genral\":\"x\"}").contains("no part called genral"));
        assertTrue(refused(",\"colors\":{\"chat\":\"#ffffff\"}").contains("no part called chat"));
        assertTrue(refused(",\"permissions\":[]").contains("unknown setting permissions"));
        assertThrows(IllegalArgumentException.class, () -> Look.parse("{\"id\":\"Not Ok\"}"));
    }

    // --- the saved answers ---------------------------------------------------------------------------

    @Test
    void answersSurviveBeingStored() {
        SetupChoices choices = new SetupChoices(Blueprint.Audience.FANS, Set.of("voice", "market"), "cozy",
                Set.of("afk"), Map.of("chat", "☕・a=b"));
        assertEquals(choices, SetupChoices.decode(choices.encode()));
        SetupChoices bare = new SetupChoices(Blueprint.Audience.FRIENDS, Set.of(), "clean", Set.of(), Map.of());
        assertEquals(bare, SetupChoices.decode(bare.encode()));
        assertEquals(null, SetupChoices.decode(null));
        assertEquals(null, SetupChoices.decode("garbage"));
    }

    @Test
    void anotherAudienceBringsItsUsualPartsAndTheSameOneKeepsYours() {
        SetupChoices mine = SetupChoices.usual(Blueprint.Audience.FRIENDS).withUses(Set.of("market"));
        assertEquals(Set.of("market"), mine.withAudience(Blueprint.Audience.FRIENDS).uses());
        assertEquals(Blueprint.Audience.FANS.usualUses(), mine.withAudience(Blueprint.Audience.FANS).uses());
    }

    @Test
    void editsOfPartsThisServerDoesNotHaveAreKeptForLater() {
        SetupChoices big = new SetupChoices(Blueprint.Audience.COMMUNITY, Set.of("voice", "morevoice", "helpers"), "t",
                Set.of("adventure"), Map.of("helper", "Guide", "chat", "talk"));
        SetupChoices small = big.withUses(Set.of("voice"));
        Theme base = Blueprint.compose(small, CLASSIC);
        assertEquals("t", small.apply(base).id());
        CustomThemeEditor editor = new CustomThemeEditor(base, small.editsFor(base));
        editor.rename("chat", "hello");
        SetupChoices edited = small.withEdits(base, editor.toCustomTheme());
        assertEquals(Map.of("helper", "Guide", "chat", "hello"), edited.renames());
        assertEquals(Set.of("adventure"), edited.removed());
        editor.reset();
        assertEquals(Map.of("helper", "Guide"), small.withEdits(base, editor.toCustomTheme()).renames());
        assertEquals(new HashSet<>(List.of("adventure")), edited.withUses(Set.of("voice", "morevoice")).removed());
    }
}
