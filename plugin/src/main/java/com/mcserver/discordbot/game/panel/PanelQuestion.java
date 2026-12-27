package com.mcserver.discordbot.game.panel;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/** Whether the owner was asked yet if players should see the panel at the side of their screen. {@code /setup} asks once. */
public final class PanelQuestion {

    private final NamespacedKey asked;

    public PanelQuestion(Plugin plugin) {
        this.asked = new NamespacedKey(plugin, "panel_asked");
    }

    /** That it was asked is kept with the server's first world. */
    public boolean open() {
        return !Bukkit.getWorlds().get(0).getPersistentDataContainer().has(asked, PersistentDataType.BYTE);
    }

    /** Somebody answered in {@code /setup}. */
    public void done() {
        Bukkit.getWorlds().get(0).getPersistentDataContainer().set(asked, PersistentDataType.BYTE, (byte) 1);
    }
}
