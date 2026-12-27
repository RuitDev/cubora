package com.mcserver.discordbot.game.orders;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.progress.DeliveryStore;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OrderStoreTest {

    @Test
    void moneyIsHeldPaidOutAndRefundedOnce() {
        try (Database db = Database.openInMemory()) {
            EconomyStore economy = new EconomyStore(db);
            DeliveryStore deliveries = new DeliveryStore(db);
            OrderStore orders = new OrderStore(db, economy, deliveries);
            UUID buyer = UUID.randomUUID();
            UUID seller = UUID.randomUUID();
            economy.ensureAccount(buyer, 1000);
            economy.ensureAccount(seller, 0);

            assertEquals(OrderStore.Status.INSUFFICIENT_FUNDS, orders.create(buyer, "B", "DIAMOND", 11, 100, 5, 1).status());
            assertEquals(OrderStore.Status.OK, orders.create(buyer, "B", "DIAMOND", 10, 100, 1, 1).status());
            assertEquals(0L, economy.find(buyer));
            assertEquals(OrderStore.Status.LIMIT, orders.create(buyer, "B", "DIRT", 1, 1, 1, 1).status());
            long id = orders.open(10).get(0).id();

            assertEquals(OrderStore.Status.OWN_ORDER, orders.fill(id, buyer, 1, 2).status());
            assertEquals(4, orders.fill(id, seller, 4, 2).amount());
            assertEquals(400L, economy.find(seller));
            assertEquals(1, deliveries.count(buyer));

            assertEquals(600, orders.cancel(id, "B").money());
            assertEquals(600L, economy.find(buyer));
            assertEquals(OrderStore.Status.NOT_FOUND, orders.cancel(id, "B").status());
            assertEquals(OrderStore.Status.NOT_FOUND, orders.fill(id, seller, 1, 3).status());
        }
    }
}
