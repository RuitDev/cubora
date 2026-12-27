package com.mcserver.discordbot.game.gui;

import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Choosing one of all items there are: by category, or by typing a part of the name. */
public final class ItemPicker {

    /** What nobody can get while playing. */
    private static final Pattern NEVER = Pattern.compile(".*(COMMAND_BLOCK|STRUCTURE_|SPAWN_EGG|INFESTED_|LEGACY_|JIGSAW|TEST_BLOCK|TEST_INSTANCE).*"
            + "|BARRIER|LIGHT|BEDROCK|DEBUG_STICK|KNOWLEDGE_BOOK|END_PORTAL_FRAME|SPAWNER|TRIAL_SPAWNER|VAULT|FARMLAND|DIRT_PATH|REINFORCED_DEEPSLATE|PETRIFIED_OAK_SLAB|PLAYER_HEAD|WRITTEN_BOOK|FILLED_MAP|SUSPICIOUS_STEW"
            + "|BUDDING_AMETHYST|FROGSPAWN|CHORUS_PLANT|SUSPICIOUS_SAND|SUSPICIOUS_GRAVEL|POTION|SPLASH_POTION|LINGERING_POTION|TIPPED_ARROW|ENCHANTED_BOOK|OMINOUS_BOTTLE|GOAT_HORN|FIREWORK_STAR");
    private static List<Material> all;

    private ItemPicker() { }

    /** Every item somebody could have and hand over plain. */
    public static List<Material> items() {
        if (all == null) {
            List<Material> found = new ArrayList<>();
            for (Material m : Material.values()) {
                if (!NEVER.matcher(m.name()).matches() && m.isItem() && !m.isAir()) found.add(m);
            }
            all = List.copyOf(found);
        }
        return all;
    }

    /** "Diamond sword" */
    public static String name(Material material) {
        String s = material.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** The items with every one of these words in their name; an exact name comes first. */
    static List<String> find(List<String> names, String text) {
        String[] words = text.strip().toUpperCase(Locale.ROOT).split("[\\s_]+");
        String exact = String.join("_", words);
        List<String> out = new ArrayList<>();
        for (String name : names) {
            boolean fits = !exact.isEmpty();
            for (String word : words) fits &= name.contains(word);
            if (fits && name.equals(exact)) out.add(0, name);
            else if (fits) out.add(name);
        }
        return out;
    }

    /**
     * @param then gets the item
     * @param back what the button for leaving does
     */
    public static void open(Player player, String title, BiConsumer<Player, Material> then, Consumer<Player> back) {
        Map<ItemGroup, List<Material>> groups = new EnumMap<>(ItemGroup.class);
        for (ItemGroup g : ItemGroup.values()) groups.put(g, new ArrayList<>());
        for (Material m : items()) groups.get(ItemGroup.of(m.name(), m.isEdible())).add(m);
        List<Tabs.Tab> tabs = new ArrayList<>();
        groups.forEach((group, list) -> tabs.add(new Tabs.Tab(group.label, Material.valueOf(group.icon), () -> entries(player, list, then))));
        show(player, title, tabs, then, back);
    }

    private static void show(Player player, String title, List<Tabs.Tab> tabs, BiConsumer<Player, Material> then, Consumer<Player> back) {
        MenuManager.openItems(player, new Tabs(title, tabs, menu -> {
            int bottom = menu.bottomRow();
            menu.set(bottom + 3, Items.make(Material.SPECTRAL_ARROW, "§eBack"), e -> back.accept(player));
            menu.set(bottom + 5, Items.make(Material.OAK_SIGN, "§eSearch"), e -> search(player, title, then, back));
        }));
    }

    private static List<MenuManager.Entry> entries(Player player, List<Material> list, BiConsumer<Player, Material> then) {
        return list.stream().map(m -> new MenuManager.Entry(Items.make(m, "§f" + name(m)), e -> then.accept(player, m))).toList();
    }

    private static void search(Player player, String title, BiConsumer<Player, Material> then, Consumer<Player> back) {
        Dialogs.screen("Search").field("name", "Item", "").submit("Search", Material.OAK_SIGN, (p, values) -> {
            List<Material> found = find(items().stream().map(Material::name).toList(), values.getOrDefault("name", "")).stream().map(Material::valueOf).toList();
            if (found.isEmpty()) {
                Dialogs.screen("Search").text("No item is called that.").button("Search again", Material.OAK_SIGN, v -> search(v, title, then, back))
                        .back(v -> open(v, title, then, back)).open(p);
                return;
            }
            show(p, title, List.of(new Tabs.Tab("Found", Material.OAK_SIGN, () -> entries(p, found, then))), then, v -> open(v, title, then, back));
        }).back(p -> open(p, title, then, back)).open(player);
    }
}
