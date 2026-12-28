package com.mcserver.discordbot.game.scene;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.hub.HubStore;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * One map with a fixed place in a world. It is built when the world is there and the map is new; after that nobody but
 * the owner changes it, so what they add stays. Main thread only.
 */
public final class Stage {

    private final Plugin plugin;
    private final Database db;
    private final HubStore store;
    private final SceneBuilder builder;
    private final String key;
    private final String version;
    private final Supplier<GameMap> draw;
    public final int x, y, z;
    private GameMap map;
    private World world;
    private boolean stands;

    public Stage(Plugin plugin, Database db, SceneBuilder builder, String id, int version, Supplier<GameMap> draw, int x, int y, int z) {
        this.plugin = plugin;
        this.db = db;
        this.store = new HubStore(db);
        this.builder = builder;
        this.key = "scene." + id;
        this.version = String.valueOf(version);
        this.draw = draw;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    /** Has to be called whenever the world may be another one than before; null when it is gone. */
    public void in(World now) {
        if (now == world) return;
        world = now;
        stands = false;
        if (now == null) return;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            GameMap drawn = map != null ? map : draw.get();
            String there = store.get(key);
            Tasks.sync(plugin, () -> {
                map = drawn;
                if (world != now) return;
                if (version.equals(there)) {
                    stands = true;
                    return;
                }
                hold(now);
                builder.put(now, drawn, x, y, z, SceneBuilder.whole(drawn), true, () -> {
                    if (world == now) stands = true;
                    db.async(() -> store.put(key, version));
                });
            });
        });
    }

    /** Something to stand on until the map has grown up to there. */
    private void hold(World w) {
        GameMap.Spot s = map.spawns.get(0);
        int cx = x + (int) Math.floor(s.x()), cy = y + (int) s.y() - 1, cz = z + (int) Math.floor(s.z());
        List<CompletableFuture<?>> ground = new ArrayList<>();
        for (int ax = cx - 1 >> 4; ax <= cx + 1 >> 4; ax++) for (int az = cz - 1 >> 4; az <= cz + 1 >> 4; az++) ground.add(w.getChunkAtAsync(ax, az));
        CompletableFuture.allOf(ground.toArray(CompletableFuture[]::new)).thenRun(() -> {
            if (stands || world != w) return;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) w.getBlockAt(cx + dx, cy, cz + dz).setType(Material.GLASS, false);
        });
    }

    /** Players begin to change it. After a crash it is put back in order. */
    public void spoil() {
        db.async(() -> store.remove(key));
    }

    /** It is as it was again. */
    public void whole() {
        db.async(() -> store.put(key, version));
    }

    public boolean stands() {
        return stands;
    }

    /** The block the map means by a word. */
    public org.bukkit.block.data.BlockData block(String word) {
        return builder.data(word);
    }

    /** Null until it is drawn. */
    public GameMap map() {
        return map;
    }

    public Location at(World w, GameMap.Spot s) {
        return new Location(w, x + s.x(), y + s.y(), z + s.z(), s.yaw(), 0);
    }

    public boolean covers(Location at) {
        GameMap.Box b = map == null ? null : map.box;
        return b != null && b.has(at.getBlockX() - x, at.getBlockY() - y, at.getBlockZ() - z);
    }
}
