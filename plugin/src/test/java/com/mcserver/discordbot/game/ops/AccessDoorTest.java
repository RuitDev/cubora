package com.mcserver.discordbot.game.ops;

import com.mcserver.discordbot.game.ops.AccessDoor.Book;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccessDoorTest {

    @Test
    void theOwnerHearsOfARequestOnce() {
        Book book = new Book();
        assertTrue(book.ask("a", 0).fresh());
        assertFalse(book.ask("a", 10_000).fresh());
        assertEquals("waiting", book.ask("a", 20_000).text());
        book.answer("a", "locked", 30_000);
        assertEquals("yes locked", book.ask("a", 40_000).text());
        book.answer("a", "no", 50_000);
        assertEquals("no", book.ask("a", 60_000).text());
    }

    @Test
    void aFloodOfStrangersIsHeldBack() {
        Book book = new Book();
        assertEquals("waiting", book.ask("a", 0).text());
        assertEquals("busy", book.ask("b", 1_000).text());
        for (int i = 1; i < Book.MOST_WAITING; i++) assertTrue(book.ask("k" + i, i * Book.PAUSE).fresh());
        long later = Book.MOST_WAITING * Book.PAUSE;
        assertEquals("busy", book.ask("late", later).text());
        book.answer("k1", "no", later);
        assertTrue(book.ask("late", later).fresh());
        // Whoever stopped asking makes room by themselves.
        assertTrue(book.ask("tomorrow", later + Book.FORGOTTEN + 1).fresh());
    }
}
