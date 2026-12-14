package com.recordingnicknames;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/** Event hooks for chat, server messages and name tag upkeep. */
public final class NicknameListener implements Listener {

    private final RecordingNicknamesPlugin plugin;

    public NicknameListener(RecordingNicknamesPlugin plugin) {
        this.plugin = plugin;
    }

    private NicknameManager manager() {
        return plugin.manager();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoinApply(PlayerJoinEvent event) {
        manager().handleJoin(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoinMessage(PlayerJoinEvent event) {
        if (!plugin.settings().joinQuitMessages()) {
            return;
        }
        Component message = event.joinMessage();
        if (message != null) {
            event.joinMessage(manager().rewrite(message, event.getPlayer()));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuitMessage(PlayerQuitEvent event) {
        if (!plugin.settings().joinQuitMessages()) {
            return;
        }
        Component message = event.quitMessage();
        if (message != null) {
            event.quitMessage(manager().rewrite(message, event.getPlayer()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuitCleanup(PlayerQuitEvent event) {
        manager().handleQuit(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        Nickname nickname = manager().get(player.getUniqueId());
        if (nickname == null) {
            return;
        }
        Component replacement = plugin.settings().chat() ? nickname.component() : Component.text(player.getName());
        ChatRenderer original = event.renderer();
        event.renderer((source, sourceDisplayName, message, viewer) ->
                original.render(source, replacement, message, viewer));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeathMessage(PlayerDeathEvent event) {
        if (!plugin.settings().deathMessages()) {
            return;
        }
        Component message = event.deathMessage();
        if (message != null) {
            event.deathMessage(manager().rewrite(message, event.getPlayer()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeathCleanup(PlayerDeathEvent event) {
        manager().handleDeath(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        if (!plugin.settings().advancementMessages()) {
            return;
        }
        Component message = event.message();
        if (message != null) {
            event.message(manager().rewrite(message, event.getPlayer()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        manager().refreshNametagLater(event.getPlayer(), 2L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        manager().refreshNametagLater(event.getPlayer(), 2L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        manager().refreshNametagLater(event.getPlayer(), 2L);
    }
}
