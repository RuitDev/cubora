package com.mcserver.discordbot.game.loadout;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.prefs.Prefs;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * {@code /playerdata export <player>} and {@code /playerdata import <player> <text>}: what players saved for
 * themselves (kits, hotbars, what they switched off) as one line of JSON, to take along to another server. Made for
 * the launcher; the console only. Nothing in it can give an item or a right.
 */
public final class PlayerDataCommand implements CommandExecutor {

    /** Before the JSON of an export, and before the answer to an import. */
    static final String EXPORT = "CUBORA-PLAYERDATA ";
    static final String RESULT = "CUBORA-PLAYERDATA-RESULT ";
    private static final int VERSION = 1;

    /** What an import may bring. Pure. */
    record Data(Map<String, String> saves, List<String> off) {

        String write(String player) {
            DataObject kept = DataObject.empty();
            saves.forEach(kept::put);
            return DataObject.empty().put("version", VERSION).put("player", player).put("saves", kept).put("off", DataArray.fromCollection(off)).toString();
        }

        /** Leaves out what this server does not know. Null when it is no export at all. */
        static Data read(String text) {
            try {
                DataObject o = DataObject.fromJson(text);
                if (o.getInt("version") != VERSION) return null;
                Map<String, String> saves = new TreeMap<>();
                DataObject kept = o.optObject("saves").orElseGet(DataObject::empty);
                for (String key : kept.keys()) if (PlayerSaves.valid(key, kept.getString(key, "")) && !kept.getString(key, "").isEmpty()) saves.put(key, kept.getString(key));
                List<String> off = new java.util.ArrayList<>();
                DataArray list = o.optArray("off").orElseGet(DataArray::empty);
                for (int i = 0; i < list.length(); i++) if (Prefs.ALL.contains(list.getString(i, "")) && !off.contains(list.getString(i))) off.add(list.getString(i));
                return new Data(saves, off);
            } catch (RuntimeException e) {
                return null;
            }
        }
    }

    private final Plugin plugin;
    private final Database db;
    private final PlayerSaves saves;
    private final Prefs prefs;
    private final PlayerDirectory directory;
    private final AuditLog audit;

    public PlayerDataCommand(Plugin plugin, Database db, PlayerSaves saves, Prefs prefs, PlayerDirectory directory, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.saves = saves;
        this.prefs = prefs;
        this.directory = directory;
        this.audit = audit;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player) {
            Msg.err(sender, "Only the console and the launcher can do this.");
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("export")) export(sender, args[1]);
        else if (args.length > 2 && args[0].equalsIgnoreCase("import")) bring(sender, args[1], String.join(" ", List.of(args).subList(2, args.length)));
        else sender.sendMessage("Usage: playerdata export <player> | playerdata import <player> <json>");
        return true;
    }

    /** Someone who never was here has no name in the directory: their id comes from the server, as it will when they join. */
    @SuppressWarnings("deprecation")
    private PlayerDirectory.Known who(String name) {
        PlayerDirectory.Known known = directory.find(name);
        if (known != null) return known;
        OfflinePlayer off = Bukkit.getOfflinePlayer(name);
        return new PlayerDirectory.Known(off.getUniqueId(), name);
    }

    private void export(CommandSender to, String name) {
        Tasks.db(plugin, db, () -> {
            PlayerDirectory.Known p = who(name);
            return new Data(saves.read(p.uuid()), db.query("SELECT pref FROM mc_player_prefs WHERE uuid = ? ORDER BY pref", r -> r.getString(1), p.uuid().toString())).write(p.name());
        }, line -> to.sendMessage(line == null ? result(name, false, "database") : EXPORT + line));
    }

    private static String result(String name, boolean ok, String problem) {
        DataObject o = DataObject.empty().put("player", name).put("ok", ok);
        if (problem != null) o.put("problem", problem);
        return RESULT + o;
    }

    /** What the text does not name stays as it is. */
    private void bring(CommandSender to, String name, String text) {
        Data data = Data.read(text);
        if (data == null) {
            to.sendMessage(result(name, false, "format"));
            return;
        }
        Tasks.db(plugin, db, () -> {
            UUID uuid = who(name).uuid();
            data.saves.forEach((key, value) -> saves.write(uuid, key, value));
            db.update("DELETE FROM mc_player_prefs WHERE uuid = ?", uuid.toString());
            for (String key : data.off) db.update("INSERT OR IGNORE INTO mc_player_prefs(uuid, pref) VALUES (?,?)", uuid.toString(), key);
            return uuid;
        }, uuid -> {
            if (uuid != null) {
                saves.load(uuid);
                prefs.reload(uuid);
                audit.record(to.getName(), "playerdata.import", name, data.saves.size() + " saves");
            }
            to.sendMessage(result(name, uuid != null, uuid == null ? "database" : null));
        });
    }
}
