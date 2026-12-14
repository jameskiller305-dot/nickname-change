package com.recordingnicknames;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** Reads and writes nicknames.yml and scenes.yml, keyed by UUID. Writes are atomic. */
public final class NicknameStorage {

    public record StoredNickname(String raw, String lastKnownName) {
    }

    private final RecordingNicknamesPlugin plugin;
    private final File nicknameFile;
    private final File sceneFile;

    public NicknameStorage(RecordingNicknamesPlugin plugin) {
        this.plugin = plugin;
        this.nicknameFile = new File(plugin.getDataFolder(), "nicknames.yml");
        this.sceneFile = new File(plugin.getDataFolder(), "scenes.yml");
    }

    public Map<UUID, StoredNickname> loadNicknames() {
        Map<UUID, StoredNickname> result = new LinkedHashMap<>();
        YamlConfiguration yaml = read(nicknameFile);
        ConfigurationSection section = yaml.getConfigurationSection("nicknames");
        if (section == null) {
            return result;
        }
        for (String key : section.getKeys(false)) {
            UUID id = parseUuid(key);
            if (id == null) {
                continue;
            }
            String raw = section.getString(key + ".nickname");
            if (raw == null || raw.isBlank()) {
                continue;
            }
            result.put(id, new StoredNickname(raw, section.getString(key + ".last-known-name")));
        }
        return result;
    }

    public void saveNicknames(Map<UUID, StoredNickname> nicknames) {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, StoredNickname> entry : nicknames.entrySet()) {
            String base = "nicknames." + entry.getKey();
            yaml.set(base + ".nickname", entry.getValue().raw());
            if (entry.getValue().lastKnownName() != null) {
                yaml.set(base + ".last-known-name", entry.getValue().lastKnownName());
            }
        }
        write(yaml, nicknameFile);
    }

    public Map<String, Map<UUID, String>> loadScenes() {
        Map<String, Map<UUID, String>> result = new TreeMap<>();
        YamlConfiguration yaml = read(sceneFile);
        ConfigurationSection scenes = yaml.getConfigurationSection("scenes");
        if (scenes == null) {
            return result;
        }
        for (String sceneName : scenes.getKeys(false)) {
            ConfigurationSection scene = scenes.getConfigurationSection(sceneName);
            if (scene == null) {
                continue;
            }
            Map<UUID, String> entries = new LinkedHashMap<>();
            for (String key : scene.getKeys(false)) {
                UUID id = parseUuid(key);
                String raw = scene.getString(key);
                if (id != null && raw != null && !raw.isBlank()) {
                    entries.put(id, raw);
                }
            }
            result.put(sceneName.toLowerCase(java.util.Locale.ROOT), entries);
        }
        return result;
    }

    public void saveScenes(Map<String, Map<UUID, String>> scenes) {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<String, Map<UUID, String>> scene : scenes.entrySet()) {
            for (Map.Entry<UUID, String> entry : scene.getValue().entrySet()) {
                yaml.set("scenes." + scene.getKey() + "." + entry.getKey(), entry.getValue());
            }
            if (scene.getValue().isEmpty()) {
                yaml.createSection("scenes." + scene.getKey());
            }
        }
        write(yaml, sceneFile);
    }

    private UUID parseUuid(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Ignoring entry with invalid UUID '" + text + "'.");
            return null;
        }
    }

    private YamlConfiguration read(File file) {
        YamlConfiguration yaml = new YamlConfiguration();
        if (!file.exists()) {
            return yaml;
        }
        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException ex) {
            File backup = new File(file.getParentFile(), file.getName() + ".corrupt-" + System.currentTimeMillis());
            plugin.getLogger().severe("Could not read " + file.getName() + " (" + ex.getMessage()
                    + "). Moving it to " + backup.getName() + " and starting empty.");
            if (!file.renameTo(backup)) {
                plugin.getLogger().severe("Could not back up the unreadable file " + file.getName() + ".");
            }
            return new YamlConfiguration();
        }
        return yaml;
    }

    private void write(YamlConfiguration yaml, File target) {
        try {
            Path targetPath = target.toPath();
            Files.createDirectories(targetPath.toAbsolutePath().getParent());
            Path temp = targetPath.resolveSibling(target.getName() + ".tmp");
            Files.writeString(temp, yaml.saveToString(), StandardCharsets.UTF_8);
            try {
                Files.move(temp, targetPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            plugin.getLogger().severe("Could not save " + target.getName() + ": " + ex.getMessage());
        }
    }
}
