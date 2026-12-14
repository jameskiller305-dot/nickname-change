package com.recordingnicknames;

import org.bukkit.configuration.file.FileConfiguration;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Snapshot of config.yml, rebuilt on every reload. */
public record NicknameSettings(
        boolean persistent,
        boolean chat,
        boolean tabList,
        boolean nametag,
        double nametagHeight,
        boolean deathMessages,
        boolean joinQuitMessages,
        boolean advancementMessages,
        boolean resetOnQuit,
        boolean notifyTarget,
        int minLength,
        int maxLength,
        Pattern allowedCharacters,
        String allowedCharactersText,
        boolean allowColorCodes,
        boolean allowDuplicates,
        boolean allowRealPlayerNames,
        Set<String> blockedNames,
        boolean adminCanChangeOwn,
        boolean bypassEnabled,
        boolean consoleIgnoresBypass) {

    private static final String DEFAULT_CHARACTERS = "A-Za-z0-9_";

    public static NicknameSettings load(RecordingNicknamesPlugin plugin) {
        FileConfiguration c = plugin.getConfig();

        int min = Math.max(1, c.getInt("nickname.min-length", 1));
        int max = Math.max(min, c.getInt("nickname.max-length", 16));

        String characters = c.getString("nickname.allowed-characters", DEFAULT_CHARACTERS);
        Pattern pattern;
        try {
            pattern = Pattern.compile("[" + characters + "]+");
        } catch (PatternSyntaxException ex) {
            plugin.getLogger().warning("nickname.allowed-characters is not a valid character class ("
                    + ex.getDescription() + "); using the default " + DEFAULT_CHARACTERS);
            characters = DEFAULT_CHARACTERS;
            pattern = Pattern.compile("[" + characters + "]+");
        }

        Set<String> blocked = new HashSet<>();
        for (String name : c.getStringList("nickname.blocked-names")) {
            blocked.add(name.toLowerCase(Locale.ROOT));
        }

        return new NicknameSettings(
                c.getBoolean("persistence.enabled", true),
                c.getBoolean("display.chat", true),
                c.getBoolean("display.tab-list", true),
                c.getBoolean("display.nametag", true),
                c.getDouble("display.nametag-height-offset", 0.3),
                c.getBoolean("display.death-messages", true),
                c.getBoolean("display.join-quit-messages", true),
                c.getBoolean("display.advancement-messages", true),
                c.getBoolean("behavior.reset-on-quit", false),
                c.getBoolean("behavior.notify-target", false),
                min,
                max,
                pattern,
                characters,
                c.getBoolean("nickname.allow-color-codes", false),
                c.getBoolean("nickname.allow-duplicates", false),
                c.getBoolean("nickname.allow-real-player-names", false),
                Set.copyOf(blocked),
                c.getBoolean("permissions.admin-can-change-own", true),
                c.getBoolean("permissions.bypass-enabled", true),
                c.getBoolean("permissions.console-ignores-bypass", true));
    }
}
