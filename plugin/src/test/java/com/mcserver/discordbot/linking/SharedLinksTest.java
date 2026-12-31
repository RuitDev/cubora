package com.mcserver.discordbot.linking;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class SharedLinksTest {

    @Test
    void findsAPlayerOnlyInTheListsOfOtherServersThatStillExist(@TempDir Path dir) throws IOException {
        UUID alex = UUID.randomUUID();
        String line = new SharedLinks.Known(alex, "Alex", "700000000000000001").line();
        Files.writeString(dir.resolve("own.txt"), dir + "\n" + line);
        assertNull(SharedLinks.find(dir, "own.txt", alex, "Alex"));
        Files.writeString(dir.resolve("gone.txt"), dir.resolve("nowhere") + "\n" + line);
        assertNull(SharedLinks.find(dir, "own.txt", alex, "Alex"));
        assertFalse(Files.exists(dir.resolve("gone.txt")));
        Files.writeString(dir.resolve("other.txt"), dir + "\nnonsense\n" + line);
        assertEquals("700000000000000001", SharedLinks.find(dir, "own.txt", alex, "Renamed").discordId());
        assertEquals(alex, SharedLinks.find(dir, "own.txt", UUID.randomUUID(), "alex").uuid());
        assertNull(SharedLinks.find(dir, "own.txt", UUID.randomUUID(), "Steve"));
    }
}
