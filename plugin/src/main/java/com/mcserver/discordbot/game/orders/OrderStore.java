package com.mcserver.discordbot.game.orders;

import com.mcserver.discordbot.game.Realm;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.progress.DeliveryStore;
import com.mcserver.discordbot.game.util.Money;

import java.util.List;
import java.util.UUID;

/**
 * Buy orders. The buyer's money is taken when the order is made and held by it. Filling an order pays the seller and
 * puts the items in the buyer's delivery box in one transaction; cancelling gives back what is still held.
 * Blocking: database thread only.
 */
public class OrderStore {

    public enum Status { OK, NOT_FOUND, OWN_ORDER, INSUFFICIENT_FUNDS, RECEIVER_FULL, LIMIT, INVALID }

    /** {@code amount} is how many items were filled; {@code money} what moved. */
    public record Result(Status status, int amount, long money) {
        public boolean ok() { return status == Status.OK; }
    }

    public record Order(long id, UUID owner, String ownerName, String material, int wanted, int filled, long price, String realm) {
        public int left() { return wanted - filled; }
    }

    private static final String COLUMNS = "id, owner_uuid, owner_name, material, wanted, filled, price_cents, realm";

    private final Database db;
    private final EconomyStore economy;
    private final DeliveryStore deliveries;

    public OrderStore(Database db, EconomyStore economy, DeliveryStore deliveries) {
        this.db = db;
        this.economy = economy;
        this.deliveries = deliveries;
    }

    private static Order map(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Order(r.getLong(1), UUID.fromString(r.getString(2)), r.getString(3), r.getString(4), r.getInt(5), r.getInt(6), r.getLong(7), r.getString(8));
    }

    /** Open orders of the world this is asked for, the best paying first. */
    public List<Order> open(int limit) {
        return db.query("SELECT " + COLUMNS + " FROM mc_orders WHERE status = 'OPEN' AND realm = ? ORDER BY price_cents DESC, id LIMIT ?",
                OrderStore::map, Realm.here(), limit);
    }

    public Order find(long id) {
        return db.queryOne("SELECT " + COLUMNS + " FROM mc_orders WHERE id = ? AND status = 'OPEN'", OrderStore::map, id);
    }

    public Result create(UUID owner, String ownerName, String material, int wanted, long price, int maxOpen, long now) {
        if (wanted <= 0 || price <= 0 || price > Money.MAX_CENTS / wanted) return new Result(Status.INVALID, 0, 0);
        long total = price * wanted;
        Result[] out = new Result[1];
        db.transaction(() -> {
            Integer open = db.queryOne("SELECT COUNT(*) FROM mc_orders WHERE owner_uuid = ? AND realm = ? AND status = 'OPEN'", r -> r.getInt(1), owner.toString(), Realm.of(owner));
            if (open != null && open >= maxOpen) {
                out[0] = new Result(Status.LIMIT, 0, 0);
                return;
            }
            if (!economy.withdrawWithin(owner, total, "ORDER_HOLD", owner.toString(), wanted + "x " + material).ok()) {
                out[0] = new Result(Status.INSUFFICIENT_FUNDS, 0, total);
                return;
            }
            db.update("INSERT INTO mc_orders(owner_uuid, owner_name, material, wanted, filled, price_cents, status, created_at, realm)"
                    + " VALUES (?,?,?,?,0,?,'OPEN',?,?)", owner.toString(), ownerName, material, wanted, price, now, Realm.of(owner));
            out[0] = new Result(Status.OK, wanted, total);
        });
        return out[0];
    }

    /** Takes up to {@code offered} items into the order. The caller took them from the seller already. */
    public Result fill(long id, UUID seller, int offered, long now) {
        Result[] out = {new Result(Status.NOT_FOUND, 0, 0)};
        db.transaction(() -> {
            Order order = find(id);
            if (order == null || offered <= 0 || !order.realm().equals(Realm.of(seller))) return;
            if (order.owner().equals(seller)) {
                out[0] = new Result(Status.OWN_ORDER, 0, 0);
                return;
            }
            int n = Math.min(offered, order.left());
            long pay = order.price() * n;
            if (!economy.depositWithin(seller, pay, "ORDER_SALE", order.owner().toString(), n + "x " + order.material()).ok()) {
                out[0] = new Result(Status.RECEIVER_FULL, 0, 0);
                return;
            }
            Realm.run(order.realm(), () -> deliveries.add(order.owner(), DeliveryStore.plain(order.material(), n), "order #" + id, now));
            db.update("UPDATE mc_orders SET filled = filled + ?, status = CASE WHEN filled + ? >= wanted THEN 'DONE' ELSE status END WHERE id = ?",
                    n, n, id);
            out[0] = new Result(Status.OK, n, pay);
        });
        return out[0];
    }

    /** Closes an open order and gives the owner back what it still holds. */
    public Result cancel(long id, String actor) {
        Result[] out = {new Result(Status.NOT_FOUND, 0, 0)};
        db.transaction(() -> {
            Order order = find(id);
            if (order == null) return;
            long back = order.price() * order.left();
            if (back > 0 && !Realm.in(order.realm(), () -> economy.depositWithin(order.owner(), back, "ORDER_REFUND", actor, "order #" + id)).ok()) {
                out[0] = new Result(Status.RECEIVER_FULL, 0, 0);
                return;
            }
            db.update("UPDATE mc_orders SET status = 'CANCELLED' WHERE id = ?", id);
            out[0] = new Result(Status.OK, order.left(), back);
        });
        return out[0];
    }
}
