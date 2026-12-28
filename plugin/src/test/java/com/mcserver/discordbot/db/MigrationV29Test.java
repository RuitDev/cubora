package com.mcserver.discordbot.db;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;

/** Money and homes that all worlds shared become those of one world, and nobody loses any. */
class MigrationV29Test {

    private static Database upgraded(String... before) throws Exception {
        File file = new File(Files.createTempDirectory("cubora-v29").toFile(), "cubora.db");
        try (Connection c = new org.sqlite.JDBC().connect("jdbc:sqlite:" + file.getAbsolutePath(), new Properties());
             Statement st = c.createStatement()) {
            for (int i = 0; i < 28; i++) for (String sql : Migrations.STEPS.get(i)) st.execute(sql);
            st.execute("INSERT INTO balances(uuid, balance, updated_at) VALUES ('a', 500, 1), ('b', 70, 1)");
            st.execute("INSERT INTO mc_bank(uuid, balance, interest_day) VALUES ('a', 900, 3)");
            st.execute("INSERT INTO homes(uuid, name, world, x, y, z, created_at) VALUES ('a', 'base', 'world', 1, 2, 3, 1), ('a', 'fort', 'world_nether', 1, 2, 3, 2),"
                    + " ('a', 'sky', 'cubora_sky', 1, 2, 3, 3), ('a', 'gone', 'old_world', 1, 2, 3, 4)");
            for (String sql : before) st.execute(sql);
            st.execute("PRAGMA user_version = 28");
        }
        return Database.open(file);
    }

    private static List<String> rows(Database db, String sql) {
        return db.query(sql, r -> r.getString(1) + "/" + r.getString(2) + "/" + r.getString(3));
    }

    private static final String WORLDS = "INSERT INTO mc_worlds(id, name, kind, world, created_at, removed) VALUES"
            + " ('survival', 'Survival', 'SURVIVAL', 'world', 0, 0), ('sky', 'Sky', 'SKYBLOCK', 'cubora_sky', 5, 0), ('two', 'Two', 'SURVIVAL', 'cubora_two', 6, 0)";
    private static final String ON = "INSERT INTO module_settings(key, value, updated_at, updated_by) VALUES ('worlds.enabled', 'true', 1, 'x')";

    @Test
    void oneWorldKeepsEverything() throws Exception {
        try (Database db = upgraded()) {
            assertEquals(List.of("a/survival/500", "b/survival/70"), rows(db, "SELECT uuid, realm, balance FROM balances ORDER BY uuid"));
            assertEquals(List.of("a/survival/900"), rows(db, "SELECT uuid, realm, balance FROM mc_bank"));
            assertEquals(4, db.query("SELECT 1 FROM homes WHERE realm = 'survival'", r -> 1).size());
        }
    }

    @Test
    void homesGoToTheirWorldAndMoneyToTheMainOne() throws Exception {
        try (Database db = upgraded(WORLDS, ON)) {
            assertEquals(List.of("a/survival/500", "b/survival/70"), rows(db, "SELECT uuid, realm, balance FROM balances ORDER BY uuid"));
            assertEquals(List.of("base/survival/world", "fort/survival/world_nether", "gone/survival/old_world", "sky/sky/cubora_sky"),
                    rows(db, "SELECT name, realm, world FROM homes ORDER BY name"));
        }
    }

    @Test
    void moneyGoesWhereItCanBeUsed() throws Exception {
        try (Database db = upgraded(WORLDS, ON, "INSERT INTO mc_world_options(world_id, key, value) VALUES ('survival', 'feature:economy', 'off'), ('sky', 'feature:economy', 'off'), ('two', 'rule:round', '3')")) {
            assertEquals(List.of("a/two#3/500", "b/two#3/70"), rows(db, "SELECT uuid, realm, balance FROM balances ORDER BY uuid"));
        }
    }
}
