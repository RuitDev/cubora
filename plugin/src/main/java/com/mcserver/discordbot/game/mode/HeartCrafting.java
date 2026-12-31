package com.mcserver.discordbot.game.mode;

import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.ItemPicker;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingException;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Crafting a heart, and the screens where staff choose its recipe and the rules of the hearts by clicking. The recipe
 * is the setting {@code hearts.recipe}; whoever changes it, here or elsewhere, it counts a few seconds later.
 */
final class HeartCrafting implements Listener {

    private final HeartsModule hearts;
    private final Plugin plugin;
    private final SettingsService settings;
    private final Supplier<ItemStack> heart;
    private final NamespacedKey key;
    /** The recipe the server knows now, or null. */
    private String known;
    private BukkitTask watch;

    HeartCrafting(HeartsModule hearts, Plugin plugin, SettingsService settings, Supplier<ItemStack> heart) {
        this.hearts = hearts;
        this.plugin = plugin;
        this.settings = settings;
        this.heart = heart;
        this.key = new NamespacedKey(plugin, "craft_heart");
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        watch = Bukkit.getScheduler().runTaskTimer(plugin, this::follow, 1, 100);
    }

    void stop() {
        HandlerList.unregisterAll(this);
        if (watch != null) watch.cancel();
        watch = null;
        forget();
    }

    private void forget() {
        if (known != null) Bukkit.removeRecipe(key);
        known = null;
    }

    private List<String> places() {
        return HeartRecipe.parse(settings.get("hearts.recipe"), name -> {
            Material m = Material.getMaterial(name);
            return m != null && m.isItem() && !m.isAir();
        });
    }

    /** Tells the server the recipe when it has changed. */
    private void follow() {
        List<String> places = places();
        String now = hearts.on("craft") && !HeartRecipe.empty(places) ? String.join(",", places) : null;
        if (java.util.Objects.equals(now, known)) return;
        forget();
        if (now == null) return;
        ShapedRecipe recipe = new ShapedRecipe(key, heart.get()).shape(HeartRecipe.shape(places));
        for (int i = 0; i < HeartRecipe.PLACES; i++) if (!places.get(i).isEmpty()) recipe.setIngredient((char) ('a' + i), Material.valueOf(places.get(i)));
        Bukkit.addRecipe(recipe);
        known = now;
    }

    /** Hearts are made only where they count. */
    @EventHandler
    public void onPrepare(PrepareItemCraftEvent e) {
        if (!(e.getRecipe() instanceof Keyed made) || !made.getKey().equals(key)) return;
        HumanEntity who = e.getView().getPlayer();
        if (who instanceof Player p && !hearts.counts(p)) e.getInventory().setResult(null);
    }

    // ---- screens

    /** For players: what goes where. */
    void show(Player player) {
        if (!hearts.on("craft") || HeartRecipe.empty(places())) {
            Msg.info(player, "Hearts can't be crafted on this server.");
            return;
        }
        MenuManager.openItems(player, p -> {
            MenuManager.Menu menu = new MenuManager.Menu("How to craft a heart", 5);
            List<String> places = places();
            for (int i = 0; i < HeartRecipe.PLACES; i++) {
                Material m = places.get(i).isEmpty() ? null : Material.valueOf(places.get(i));
                menu.set(slot(i), m == null ? Items.pane(Material.WHITE_STAINED_GLASS_PANE) : Items.make(m, "§f" + ItemPicker.name(m)), null);
            }
            menu.set(RESULT, heart.get(), null);
            menu.set(menu.bottomRow() + 4, Items.make(Material.SPECTRAL_ARROW, "§eBack"), e -> hearts.menu(p));
            menu.fill(Material.GRAY_STAINED_GLASS_PANE);
            return menu;
        });
    }

    private static final int RESULT = 9 * 2 + 6;

    /** Three by three, on the left, below a row of glass. */
    private static int slot(int place) {
        return 9 * (1 + place / 3) + 2 + place % 3;
    }

    /** For staff: click a place, choose its item. */
    private void edit(Player player) {
        MenuManager.openItems(player, p -> {
            MenuManager.Menu menu = new MenuManager.Menu("Recipe for a heart", 6);
            List<String> places = places();
            for (int i = 0; i < HeartRecipe.PLACES; i++) {
                int at = i;
                Material m = places.get(i).isEmpty() ? null : Material.valueOf(places.get(i));
                menu.set(slot(i), m == null ? Items.make(Material.WHITE_STAINED_GLASS_PANE, "§7Empty", "§eClick to choose an item") : Items.make(m, "§f" + ItemPicker.name(m), "§eClick to change it", "§eRight-click to empty it"), e -> {
                    if (e.isRightClick() && m != null) {
                        recipe(p, HeartRecipe.with(places, at, ""));
                        return;
                    }
                    ItemPicker.open(p, "Choose an item", (v, item) -> recipe(v, HeartRecipe.with(places(), at, item.name())), this::edit);
                });
            }
            menu.set(RESULT, heart.get(), null);
            int ready = 9 * 4;
            menu.set(ready + 2, Items.make(Material.TOTEM_OF_UNDYING, "§eFour totems and a Heart of the Sea"), e -> recipe(p, HeartRecipe.TOTEMS));
            menu.set(ready + 3, Items.make(Material.BEACON, "§eA beacon and golden apples"), e -> recipe(p, HeartRecipe.BEACON));
            menu.set(ready + 4, Items.make(Material.NETHER_STAR, "§eA nether star and diamonds"), e -> recipe(p, HeartRecipe.STAR));
            menu.set(menu.bottomRow() + 3, Items.make(Material.SPECTRAL_ARROW, "§eBack"), e -> settings(p));
            menu.set(menu.bottomRow() + 5, Items.make(Material.LAVA_BUCKET, "§eEmpty all"), e -> recipe(p, ""));
            menu.fill(Material.GRAY_STAINED_GLASS_PANE);
            return menu;
        });
    }

    private void recipe(Player p, String next) {
        if (save(p, "hearts.recipe", next)) follow();
        edit(p);
    }

    private boolean save(Player p, String setting, String value) {
        if (!p.hasPermission(HeartsModule.ADMIN)) {
            Msg.err(p, "You don't have permission.");
            return false;
        }
        try {
            settings.set(setting, value, p.getName());
            return true;
        } catch (SettingException e) {
            Msg.err(p, e.getMessage());
            return false;
        }
    }

    /** The rules people ask for most. All of them are in /settings too. */
    void settings(Player player) {
        Dialogs.Screen screen = Dialogs.screen("Lifesteal settings")
                .text("New players start with " + hearts.text(hearts.number("start")) + ". The most is " + hearts.text(hearts.number("max")) + ".").columns(2)
                .button("How many hearts", Material.GOLDEN_APPLE, this::numbers)
                .button("Recipe for a heart", Material.CRAFTING_TABLE, this::edit);
        toggle(screen, "Hearts can be crafted", "craft");
        toggle(screen, "Every death costs a heart", "natural-loss");
        toggle(screen, "Hearts can be taken out as an item", "withdraw");
        toggle(screen, "Players can revive others", "revive");
        toggle(screen, "Leaving in a fight counts as a death", "combat-log");
        toggle(screen, "No hearts left: watch only", "zero-spectate");
        screen.back(hearts::menu).open(player);
    }

    private void toggle(Dialogs.Screen screen, String label, String name) {
        boolean on = hearts.on(name);
        screen.toggle(label, on, p -> {
            if (save(p, "hearts." + name, String.valueOf(!on))) follow();
            settings(p);
        });
    }

    private void numbers(Player player) {
        Dialogs.screen("How many hearts")
                .field("start", "Hearts at the start", String.valueOf(hearts.number("start")))
                .field("max", "Most hearts", String.valueOf(hearts.number("max")))
                .field("steal", "Hearts taken by a kill", String.valueOf(hearts.number("steal")))
                .submit("Save", Material.LIME_DYE, (p, values) -> {
                    boolean good = true;
                    for (Map.Entry<String, String> one : values.entrySet()) {
                        if (!List.of("start", "max", "steal").contains(one.getKey()) || one.getValue().strip().equals(String.valueOf(hearts.number(one.getKey())))) continue;
                        good &= save(p, "hearts." + one.getKey(), one.getValue().strip());
                    }
                    if (good) Msg.ok(p, "Saved. Who has played before keeps the hearts they have.");
                    settings(p);
                }).back(this::settings).open(player);
    }
}
