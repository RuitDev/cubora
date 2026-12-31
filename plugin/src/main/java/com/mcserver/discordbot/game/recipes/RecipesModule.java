package com.mcserver.discordbot.game.recipes;

import com.mcserver.discordbot.game.gui.ItemPicker;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The {@code recipes} module: staff make crafting recipes of their own by clicking ({@code /recipes}), and everyone can
 * look them up there. A result may be any item, also a renamed or enchanted one. Kept in {@code recipes.yml}.
 */
public final class RecipesModule implements CommandExecutor, Listener {

    public static final String ADMIN = "cubora.recipes.admin";
    private static final int PLACES = 9;
    private static final int RESULT = 9 * 2 + 6;

    /** @param places nine item names, an empty one for an empty place */
    private record Recipe(List<String> places, ItemStack result) { }

    private static final class Draft {
        String id; // null for a new one
        final List<String> places = new ArrayList<>(Collections.nCopies(PLACES, ""));
        ItemStack result;
    }

    private final Plugin plugin;
    private final File file;
    private final Map<String, Recipe> recipes = new LinkedHashMap<>(); // main thread
    private final Map<UUID, Draft> drafts = new HashMap<>();

    public RecipesModule(Plugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "recipes.yml");
    }

    public void start() {
        recipes.clear();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection all = yaml.getConfigurationSection("recipes");
        if (all == null) return;
        for (String id : all.getKeys(false)) {
            List<String> places = all.getStringList(id + ".places");
            ItemStack result = all.getItemStack(id + ".result");
            if (places.size() != PLACES || result == null || !known(places)) {
                plugin.getLogger().warning("The recipe " + id + " in recipes.yml can't be read on this version of Minecraft, so it is left out.");
                continue;
            }
            Recipe recipe = new Recipe(List.copyOf(places), result);
            recipes.put(id, recipe);
            register(id, recipe);
        }
    }

    public void stop() {
        for (String id : recipes.keySet()) Bukkit.removeRecipe(key(id));
        recipes.clear();
        drafts.clear();
    }

    private static boolean known(List<String> places) {
        boolean any = false;
        for (String name : places) {
            if (name.isEmpty()) continue;
            Material m = Material.getMaterial(name);
            if (m == null || !m.isItem() || m.isAir()) return false;
            any = true;
        }
        return any;
    }

    private NamespacedKey key(String id) {
        return new NamespacedKey(plugin, "custom_" + id);
    }

    private void register(String id, Recipe recipe) {
        // Empty rows and columns at the edges are cut off, so a small recipe fits anywhere on the table.
        int top = 3, bottom = -1, left = 3, right = -1;
        for (int i = 0; i < PLACES; i++) {
            if (recipe.places().get(i).isEmpty()) continue;
            top = Math.min(top, i / 3);
            bottom = Math.max(bottom, i / 3);
            left = Math.min(left, i % 3);
            right = Math.max(right, i % 3);
        }
        String[] rows = new String[bottom - top + 1];
        for (int y = top; y <= bottom; y++) {
            StringBuilder row = new StringBuilder();
            for (int x = left; x <= right; x++) row.append(recipe.places().get(y * 3 + x).isEmpty() ? ' ' : (char) ('a' + y * 3 + x));
            rows[y - top] = row.toString();
        }
        ShapedRecipe shaped = new ShapedRecipe(key(id), recipe.result().clone()).shape(rows);
        for (int i = 0; i < PLACES; i++) if (!recipe.places().get(i).isEmpty()) shaped.setIngredient((char) ('a' + i), Material.valueOf(recipe.places().get(i)));
        try {
            Bukkit.addRecipe(shaped);
        } catch (IllegalStateException e) {
            plugin.getLogger().warning("The recipe " + id + " could not be added: " + e.getMessage());
        }
    }

    private boolean save() {
        YamlConfiguration yaml = new YamlConfiguration();
        recipes.forEach((id, r) -> {
            yaml.set("recipes." + id + ".places", r.places());
            yaml.set("recipes." + id + ".result", r.result());
        });
        try {
            yaml.save(file);
            return true;
        } catch (IOException e) {
            plugin.getLogger().warning("recipes.yml could not be written: " + e.getMessage());
            return false;
        }
    }

    /** Hearts, notes, keys and the like are worth what Cubora wrote into them, so they are no material and no result. */
    private boolean special(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        String own = plugin.getName().toLowerCase(java.util.Locale.ROOT);
        return item.getItemMeta().getPersistentDataContainer().getKeys().stream()
                .anyMatch(k -> k.getNamespace().equals(own) || k.getNamespace().equals("cubora"));
    }

    @EventHandler
    public void onPrepare(PrepareItemCraftEvent e) {
        if (!(e.getRecipe() instanceof Keyed made) || !made.getKey().getNamespace().equals(key("x").getNamespace())
                || !made.getKey().getKey().startsWith("custom_")) return;
        for (ItemStack in : e.getInventory().getMatrix()) {
            if (special(in)) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    // ---- screens

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player p) list(p);
        else Msg.info(sender, recipes.isEmpty() ? "There are no recipes of your own yet." : "Recipes: " + recipes.size());
        return true;
    }

    private static String name(ItemStack item) {
        return item.hasItemMeta() && item.getItemMeta().hasDisplayName() ? item.getItemMeta().getDisplayName() : "§f" + ItemPicker.name(item.getType());
    }

    private void list(Player player) {
        boolean staff = player.hasPermission(ADMIN);
        if (recipes.isEmpty() && !staff) {
            Msg.info(player, "There are no recipes of your own yet.");
            return;
        }
        MenuManager.openItems(player, p -> {
            MenuManager.Menu menu = new MenuManager.Menu("Recipes of this server", 6);
            int slot = 0;
            for (Map.Entry<String, Recipe> e : recipes.entrySet()) {
                if (slot >= menu.bottomRow()) break;
                menu.set(slot++, e.getValue().result().clone(), click -> view(p, e.getKey()));
            }
            if (staff) menu.set(menu.bottomRow() + 4, Items.make(Material.CRAFTING_TABLE, "§eNew recipe"), click -> {
                drafts.put(p.getUniqueId(), new Draft());
                edit(p);
            });
            menu.fill(Material.GRAY_STAINED_GLASS_PANE);
            return menu;
        });
    }

    /** Three by three, on the left, below a row of glass. */
    private static int slot(int place) {
        return 9 * (1 + place / 3) + 2 + place % 3;
    }

    private void view(Player player, String id) {
        MenuManager.openItems(player, p -> {
            MenuManager.Menu menu = new MenuManager.Menu("How to craft it", 5);
            Recipe r = recipes.get(id);
            if (r != null) {
                for (int i = 0; i < PLACES; i++) {
                    Material m = r.places().get(i).isEmpty() ? null : Material.valueOf(r.places().get(i));
                    menu.set(slot(i), m == null ? Items.pane(Material.WHITE_STAINED_GLASS_PANE) : Items.make(m, "§f" + ItemPicker.name(m)), null);
                }
                menu.set(RESULT, r.result().clone(), null);
                if (p.hasPermission(ADMIN)) {
                    menu.set(menu.bottomRow() + 2, Items.make(Material.COMPARATOR, "§eChange it"), click -> {
                        Draft d = new Draft();
                        d.id = id;
                        Collections.copy(d.places, r.places());
                        d.result = r.result().clone();
                        drafts.put(p.getUniqueId(), d);
                        edit(p);
                    });
                    menu.set(menu.bottomRow() + 6, Items.make(Material.LAVA_BUCKET, "§cDelete it", "§eShift-click to remove it"), click -> {
                        if (!click.isShiftClick() || !p.hasPermission(ADMIN) || recipes.remove(id) == null) return;
                        Bukkit.removeRecipe(key(id));
                        if (save()) Msg.ok(p, "The recipe is gone.");
                        else Msg.err(p, "Could not save it. The console says why.");
                        list(p);
                    }, new com.mcserver.discordbot.game.gui.MenuManager.Choice("Delete it", org.bukkit.event.inventory.ClickType.SHIFT_LEFT));
                }
            }
            menu.set(menu.bottomRow() + 4, Items.make(Material.SPECTRAL_ARROW, "§eBack"), click -> list(p));
            menu.fill(Material.GRAY_STAINED_GLASS_PANE);
            return menu;
        });
    }

    private void edit(Player player) {
        Draft d = drafts.get(player.getUniqueId());
        if (d == null || !player.hasPermission(ADMIN)) return;
        MenuManager.openItems(player, p -> {
            MenuManager.Menu menu = new MenuManager.Menu("Make a recipe", 6);
            for (int i = 0; i < PLACES; i++) {
                int at = i;
                Material m = d.places.get(i).isEmpty() ? null : Material.valueOf(d.places.get(i));
                menu.set(slot(i), m == null ? Items.make(Material.WHITE_STAINED_GLASS_PANE, "§7Empty", "§eClick to choose an item")
                        : Items.make(m, "§f" + ItemPicker.name(m), "§eClick to change it", "§eRight-click to empty it"), click -> {
                    if (click.isRightClick() && m != null) {
                        d.places.set(at, "");
                        edit(p);
                    } else ItemPicker.open(p, "Choose an item", (v, item) -> {
                        d.places.set(at, item.name());
                        edit(v);
                    }, this::edit);
                }, m == null ? new com.mcserver.discordbot.game.gui.MenuManager.Choice[0] : new com.mcserver.discordbot.game.gui.MenuManager.Choice[] {
                        new com.mcserver.discordbot.game.gui.MenuManager.Choice("Choose another", org.bukkit.event.inventory.ClickType.LEFT), new com.mcserver.discordbot.game.gui.MenuManager.Choice("Empty it", org.bukkit.event.inventory.ClickType.RIGHT)});
            }
            menu.set(RESULT, d.result == null ? Items.make(Material.BARRIER, "§eWhat it makes", "§7Click to choose an item") : d.result.clone(), click -> ItemPicker.open(p, "Choose an item", (v, item) -> {
                d.result = new ItemStack(item);
                edit(v);
            }, this::edit));
            menu.set(9 + 7, Items.make(Material.CHEST, "§eUse the item in your hand", "§7Keeps its name and enchantments"), click -> {
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (hand.getType().isAir()) Msg.err(p, "Hold the item in your hand first.");
                else if (special(hand)) Msg.err(p, "That item can't be crafted.");
                else {
                    d.result = hand.clone();
                    edit(p);
                }
            });
            if (d.result != null) {
                menu.set(27 + 7, Items.make(Material.PAPER, "§eOne more or less", "§7Left-click for one more, right-click for one less"), click -> {
                    int next = d.result.getAmount() + (click.isRightClick() ? -1 : 1);
                    d.result.setAmount(Math.max(1, Math.min(d.result.getMaxStackSize(), next)));
                    edit(p);
                }, new com.mcserver.discordbot.game.gui.MenuManager.Choice("One more", org.bukkit.event.inventory.ClickType.LEFT), new com.mcserver.discordbot.game.gui.MenuManager.Choice("One less", org.bukkit.event.inventory.ClickType.RIGHT));
            }
            menu.set(menu.bottomRow() + 3, Items.make(Material.SPECTRAL_ARROW, "§eBack"), click -> list(p));
            menu.set(menu.bottomRow() + 5, Items.make(Material.LIME_DYE, "§aSave"), click -> keep(p, d));
            menu.fill(Material.GRAY_STAINED_GLASS_PANE);
            return menu;
        });
    }

    private void keep(Player p, Draft d) {
        if (!p.hasPermission(ADMIN)) return;
        if (d.result == null || d.places.stream().allMatch(String::isEmpty)) {
            Msg.err(p, "Choose at least one item for the table and what it makes.");
            return;
        }
        String id = d.id;
        for (int n = 1; id == null; n++) if (!recipes.containsKey(String.valueOf(n))) id = String.valueOf(n);
        Recipe recipe = new Recipe(List.copyOf(d.places), d.result.clone());
        Bukkit.removeRecipe(key(id));
        recipes.put(id, recipe);
        register(id, recipe);
        drafts.remove(p.getUniqueId());
        if (save()) Msg.ok(p, "The recipe is saved.");
        else Msg.err(p, "Could not save it. The console says why.");
        list(p);
    }
}
