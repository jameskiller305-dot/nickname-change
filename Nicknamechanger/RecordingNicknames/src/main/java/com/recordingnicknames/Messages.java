package com.recordingnicknames;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;

/** Renders the MiniMessage strings under messages: in config.yml. */
final class Messages {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final RecordingNicknamesPlugin plugin;

    Messages(RecordingNicknamesPlugin plugin) {
        this.plugin = plugin;
    }

    Component render(String key, TagResolver... resolvers) {
        FileConfiguration config = plugin.getConfig();
        String prefix = config.getString("messages.prefix", "");
        String body = config.getString("messages." + key);
        if (body == null) {
            body = "<red>Missing message '" + key + "' in config.yml";
        }
        return MINI.deserialize(prefix + body, resolvers);
    }

    void send(CommandSender target, String key, TagResolver... resolvers) {
        target.sendMessage(render(key, resolvers));
    }
}
