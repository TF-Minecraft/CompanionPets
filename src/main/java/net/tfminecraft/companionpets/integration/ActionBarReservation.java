package net.tfminecraft.companionpets.integration;

import java.lang.reflect.Method;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * TLibs sends a pet notice and holds MythicLib's shared action bar back for two seconds. Pet notices are
 * sentences, so this keeps it back for the three seconds the client shows them, and plugins that refresh it
 * constantly (MMOCore's health and mana bar) wait. No MythicLib classes are linked when it is absent.
 */
public final class ActionBarReservation {
    /** MythicLib holds one higher than asked: 30, the same as the notice, so the next notice can replace it. */
    private static final int PRIORITY = 29;
    private record Access(Method data, Method actionBar, Method hide) { }
    private static Access access;
    private static Plugin provider;

    private ActionBarReservation() { }

    public static void reserve(Player player, long ticks) {
        Access found = access();
        if (found == null) return;
        try {
            found.hide.invoke(found.actionBar.invoke(found.data.invoke(null, player)), PRIORITY, ticks);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // A player without MythicLib data simply shows the notice without a reservation.
        }
    }

    private static Access access() {
        var plugin = Bukkit.getPluginManager().getPlugin("MythicLib");
        if (plugin == null || !plugin.isEnabled()) {
            provider = null;
            access = null;
            return null;
        }
        if (provider == plugin) return access;
        provider = plugin;
        access = null;
        try {
            Class<?> data = Class.forName("io.lumine.mythic.lib.api.player.MMOPlayerData", true,
                    plugin.getClass().getClassLoader());
            Method actionBar = data.getMethod("getActionBar");
            access = new Access(data.getMethod("get", OfflinePlayer.class), actionBar,
                    actionBar.getReturnType().getMethod("hide", int.class, long.class));
        } catch (ReflectiveOperationException | LinkageError ex) {
            Bukkit.getLogger().warning("[CompanionPets] MythicLib action bar API unavailable; pet notices may be overwritten");
        }
        return access;
    }
}
