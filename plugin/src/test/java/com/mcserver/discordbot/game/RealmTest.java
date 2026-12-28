package com.mcserver.discordbot.game;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.home.HomeStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RealmTest {

    private final UUID alex = UUID.randomUUID();
    private final UUID steve = UUID.randomUUID();
    private Database db;
    private EconomyStore money;

    @BeforeEach
    void worlds() {
        db = Database.openInMemory();
        money = new EconomyStore(db);
        Map<String, String> names = new LinkedHashMap<>();
        names.put("survival", "Survival");
        names.put("crystal", "Crystal SMP");
        Realm.set(Map.of("world", "survival", "world_nether", "survival", "cubora_crystal", "crystal"), names, "survival");
    }

    @AfterEach
    void close() {
        Realm.forget();
        db.close();
    }

    @Test
    void moneyStaysInItsWorld() {
        Realm.move(alex, "world");
        money.ensureAccount(alex, 1000);
        Realm.move(alex, "cubora_crystal");
        assertNull(money.find(alex), "nothing comes along");
        money.ensureAccount(alex, 50);
        assertTrue(!money.withdraw(alex, 60, "T", "t", "").ok(), "the other world's money can't be spent here");
        Realm.move(alex, "world_nether");
        assertEquals(1000, money.find(alex));
        assertEquals(Map.of("survival", 1000L, "crystal", 50L), money.all(alex));
    }

    @Test
    void whoIsNowhereCountsForTheMainWorld() {
        assertEquals("survival", Realm.of(alex));
        Realm.move(alex, "cubora_hub");
        assertEquals("survival", Realm.of(alex));
        Realm.move(alex, "cubora_crystal");
        assertEquals("crystal", Realm.of(alex));
        assertEquals("survival", Realm.in("survival", () -> Realm.of(alex)));
        Realm.leave(alex);
        assertEquals("survival", Realm.of(alex));
    }

    @Test
    void workHandedInBeforeAPortalBelongsToTheWorldBefore() throws Exception {
        List<Runnable> queue = new ArrayList<>();
        Realm.via(queue::add);
        Realm.move(alex, "cubora_crystal");
        List<String> seen = new ArrayList<>();
        queue.add(() -> seen.add(Realm.of(alex)));
        Realm.move(alex, "world");
        queue.add(() -> seen.add(Realm.of(alex)));
        // The database has a thread of its own.
        Thread worker = new Thread(() -> queue.forEach(Runnable::run));
        worker.start();
        worker.join();
        assertEquals(List.of("crystal", "survival"), seen);
    }

    @Test
    void listenersHearOnlyOfAnotherWorld() {
        List<UUID> heard = new ArrayList<>();
        Realm.onMove(heard::add);
        Realm.move(alex, "world");
        Realm.move(alex, "world_nether");
        assertEquals(List.of(), heard);
        Realm.move(alex, "cubora_crystal");
        assertEquals(List.of(alex), heard);
    }

    @Test
    void namesAreOnlyShownWithSeveralWorlds() {
        assertEquals(" in Crystal SMP", Realm.label("crystal"));
        assertEquals("crystal", Realm.find("crystal smp"));
        Realm.set(Map.of(), Map.of("survival", "Survival"), "survival");
        assertEquals("", Realm.label("survival"));
    }
}
