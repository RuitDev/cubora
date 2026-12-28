package com.mcserver.discordbot.game.economy;

import com.mcserver.discordbot.game.shop.ShopCatalog;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The prices in the config.yml that ships. */
class ShopPricesTest {

    private static final ShopCatalog.Parsed SHOP = ShopCatalog.parse(YamlConfiguration.loadConfiguration(
            new InputStreamReader(ShopPricesTest.class.getResourceAsStream("/config.yml"), StandardCharsets.UTF_8)).getList("gameplay.shop.items"), n -> Material.getMaterial(n) != null);

    @Test
    void everyLineIsFine() {
        assertEquals(List.of(), SHOP.errors());
    }

    @Test
    void buyingAndSellingAlwaysCosts() {
        for (ShopCatalog.Item i : SHOP.items()) if (i.buyable() && i.sellable()) assertTrue(i.sellCents() * 4 <= i.buyCents(), i.material());
    }

    /** What is made from other goods must not be cheaper than they are, or nobody would craft it. */
    @Test
    void gearCostsAtLeastItsDiamonds() {
        Map<String, Long> price = SHOP.items().stream().collect(Collectors.toMap(ShopCatalog.Item::material, ShopCatalog.Item::buyCents));
        long diamond = price.get("DIAMOND");
        Map.of("DIAMOND_HELMET", 5, "DIAMOND_CHESTPLATE", 8, "DIAMOND_LEGGINGS", 7, "DIAMOND_BOOTS", 4, "DIAMOND_SWORD", 2, "DIAMOND_PICKAXE", 3)
                .forEach((gear, count) -> assertTrue(price.get(gear) >= diamond * count, gear));
        assertTrue(price.get("NETHERITE_INGOT") >= 4 * price.get("NETHERITE_SCRAP"));
    }
}
