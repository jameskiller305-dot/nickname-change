package com.recordingnicknames;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** Holds all nickname state, keyed by account UUID. Safe to read from any thread; mutate on the main thread. */
public final class NicknameManager {

    private static final Pattern COLOR_CODE = Pattern.compile("(?i)&[0-9a-fk-or]");

    public record SceneResult(int applied, int failed) {
    }

    private final RecordingNicknamesPlugin plugin;
    private final NicknameStorage storage;
    private final NametagManager nametags;
    private final Map<UUID, Nickname> nicknames = new ConcurrentHashMap<>();
    private final Map<UUID, String> lastKnownNames = new ConcurrentHashMap<>();
    private final Map<String, Map<UUID, String>> scenes = new TreeMap<>();

    public NicknameManager(RecordingNicknamesPlugin plugin) {
        this.plugin = plugin;
        this.storage = new NicknameStorage(plugin);
        this.nametags = new NametagManager(plugin);
    }

    void start() {
        nametags.purgeStaleTeams();
        if (plugin.settings().persistent()) {
            for (Map.Entry<UUID, NicknameStorage.StoredNickname> entry : storage.loadNicknames().entrySet()) {
                nicknames.put(entry.getKey(), build(entry.getValue().raw()));
                if (entry.getValue().lastKnownName() != null) {
                    lastKnownNames.put(entry.getKey(), entry.getValue().lastKnownName());
                }
            }
        }
        scenes.putAll(storage.loadScenes());
        for (Player player : Bukkit.getOnlinePlayers()) {
            handleJoin(player);
        }
        plugin.getLogger().info("Loaded " + nicknames.size() + " nickname(s) and " + scenes.size() + " scene(s).");
    }

    void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (nicknames.containsKey(player.getUniqueId())) {
                clearIdentity(player);
            }
        }
        nametags.removeAll();
        persist();
    }

    void reapplyAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Nickname nickname = nicknames.get(player.getUniqueId());
            if (nickname != null) {
                applyIdentity(player, nickname);
                nametags.apply(player, nickname);
            }
        }
    }

    /** The player's nickname, or null. */
    public Nickname get(UUID id) {
        return nicknames.get(id);
    }

    public Map<UUID, Nickname> snapshot() {
        return new LinkedHashMap<>(nicknames);
    }

    public String getRealName(UUID id) {
        Player online = Bukkit.getPlayer(id);
        if (online != null) {
            return online.getName();
        }
        String stored = lastKnownNames.get(id);
        if (stored != null) {
            return stored;
        }
        String offline = Bukkit.getOfflinePlayer(id).getName();
        return offline != null ? offline : id.toString();
    }

    Set<String> nicknamedRealNames() {
        Set<String> names = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (UUID id : nicknames.keySet()) {
            names.add(getRealName(id));
        }
        return names;
    }

    /** Swaps the real names of nicknamed online players (plus {@code extra}) for their nicknames in a message. */
    public Component rewrite(Component message, Player... extra) {
        Map<String, Component> names = new HashMap<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            Nickname nickname = nicknames.get(player.getUniqueId());
            if (nickname != null) {
                names.put(player.getName(), nickname.component());
            }
        }
        for (Player player : extra) {
            Nickname nickname = nicknames.get(player.getUniqueId());
            if (nickname != null) {
                names.put(player.getName(), nickname.component());
            }
        }
        return names.isEmpty() ? message : ComponentRewriter.replace(message, names);
    }

    private Nickname build(String raw) {
        boolean colors = plugin.settings().allowColorCodes();
        String plain = colors ? COLOR_CODE.matcher(raw).replaceAll("") : raw;
        Component component = colors
                ? LegacyComponentSerializer.legacyAmpersand().deserialize(raw)
                : Component.text(raw);
        return new Nickname(raw, plain, component);
    }

    public Nickname parse(String input) throws InvalidNicknameException {
        NicknameSettings s = plugin.settings();
        String raw = input.trim();
        String plain = s.allowColorCodes() ? COLOR_CODE.matcher(raw).replaceAll("") : raw;

        if (plain.length() < s.minLength() || plain.length() > s.maxLength()) {
            throw new InvalidNicknameException("invalid-length",
                    "min", String.valueOf(s.minLength()), "max", String.valueOf(s.maxLength()));
        }
        if (!s.allowedCharacters().matcher(plain).matches()) {
            throw new InvalidNicknameException("invalid-characters", "allowed", s.allowedCharactersText());
        }
        if (s.blockedNames().contains(plain.toLowerCase(Locale.ROOT))) {
            throw new InvalidNicknameException("blocked-name");
        }
        return build(raw);
    }

    public void checkAvailable(UUID target, Nickname nickname) throws InvalidNicknameException {
        NicknameSettings s = plugin.settings();

        if (!s.allowDuplicates()) {
            for (Map.Entry<UUID, Nickname> entry : nicknames.entrySet()) {
                if (!entry.getKey().equals(target) && entry.getValue().plain().equalsIgnoreCase(nickname.plain())) {
                    throw new InvalidNicknameException("duplicate-nickname", "nickname", nickname.plain());
                }
            }
        }
        if (!s.allowRealPlayerNames()) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (!online.getUniqueId().equals(target) && online.getName().equalsIgnoreCase(nickname.plain())) {
                    throw new InvalidNicknameException("name-in-use", "nickname", nickname.plain());
                }
            }
            OfflinePlayer known = Bukkit.getOfflinePlayerIfCached(nickname.plain());
            if (known != null && !known.getUniqueId().equals(target)) {
                throw new InvalidNicknameException("name-in-use", "nickname", nickname.plain());
            }
        }
    }

    /** Assigns a nickname; returns the foreign team that blocked the name tag change, or null. */
    public String set(UUID id, String realName, Nickname nickname) {
        nicknames.put(id, nickname);
        if (realName != null) {
            lastKnownNames.put(id, realName);
        }
        persist();

        Player online = Bukkit.getPlayer(id);
        if (online == null) {
            return null;
        }
        applyIdentity(online, nickname);
        return nametags.apply(online, nickname);
    }

    public boolean reset(UUID id) {
        Nickname removed = nicknames.remove(id);
        if (removed == null) {
            return false;
        }
        lastKnownNames.remove(id);
        persist();
        Player online = Bukkit.getPlayer(id);
        if (online != null) {
            clearIdentity(online);
        }
        return true;
    }

    public int resetAll() {
        int count = nicknames.size();
        for (UUID id : new ArrayList<>(nicknames.keySet())) {
            Player online = Bukkit.getPlayer(id);
            if (online != null) {
                clearIdentity(online);
            }
        }
        nicknames.clear();
        lastKnownNames.clear();
        persist();
        return count;
    }

    public boolean saveScene(String name) {
        if (nicknames.isEmpty()) {
            return false;
        }
        Map<UUID, String> snapshot = new LinkedHashMap<>();
        for (Map.Entry<UUID, Nickname> entry : nicknames.entrySet()) {
            snapshot.put(entry.getKey(), entry.getValue().raw());
        }
        scenes.put(name.toLowerCase(Locale.ROOT), snapshot);
        storage.saveScenes(scenes);
        return true;
    }

    /** Replaces all assignments with the scene's; null if the scene does not exist. */
    public SceneResult loadScene(String name) {
        Map<UUID, String> scene = scenes.get(name.toLowerCase(Locale.ROOT));
        if (scene == null) {
            return null;
        }
        resetAll();
        int applied = 0;
        int failed = 0;
        for (Map.Entry<UUID, String> entry : scene.entrySet()) {
            try {
                Nickname nickname = parse(entry.getValue());
                checkAvailable(entry.getKey(), nickname);
                set(entry.getKey(), Bukkit.getOfflinePlayer(entry.getKey()).getName(), nickname);
                applied++;
            } catch (InvalidNicknameException ex) {
                failed++;
                plugin.getLogger().warning("Scene '" + name + "': could not apply '" + entry.getValue() + "' to "
                        + entry.getKey() + " (" + ex.messageKey() + ").");
            }
        }
        return new SceneResult(applied, failed);
    }

    public boolean deleteScene(String name) {
        if (scenes.remove(name.toLowerCase(Locale.ROOT)) == null) {
            return false;
        }
        storage.saveScenes(scenes);
        return true;
    }

    public Map<String, Integer> sceneSizes() {
        Map<String, Integer> sizes = new TreeMap<>();
        for (Map.Entry<String, Map<UUID, String>> entry : scenes.entrySet()) {
            sizes.put(entry.getKey(), entry.getValue().size());
        }
        return sizes;
    }

    void handleJoin(Player player) {
        UUID id = player.getUniqueId();
        Nickname nickname = nicknames.get(id);
        if (nickname == null) {
            return;
        }
        if (!player.getName().equals(lastKnownNames.get(id))) {
            lastKnownNames.put(id, player.getName());
            persist();
        }
        applyIdentity(player, nickname);
        refreshNametagLater(player, 1L);
    }

    void handleQuit(Player player) {
        nametags.remove(player);
        UUID id = player.getUniqueId();
        if (plugin.settings().resetOnQuit() && nicknames.remove(id) != null) {
            lastKnownNames.remove(id);
            persist();
            player.displayName(null);
            player.playerListName(null);
        }
    }

    void handleDeath(Player player) {
        nametags.removeDisplay(player.getUniqueId());
    }

    void refreshNametagLater(Player player, long delayTicks) {
        UUID id = player.getUniqueId();
        if (!nicknames.containsKey(id)) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Nickname nickname = nicknames.get(id);
            if (nickname != null && player.isOnline() && !player.isDead()) {
                nametags.apply(player, nickname);
            }
        }, delayTicks);
    }

    private void applyIdentity(Player player, Nickname nickname) {
        player.displayName(nickname.component());
        player.playerListName(plugin.settings().tabList() ? nickname.component() : null);
    }

    private void clearIdentity(Player player) {
        player.displayName(null);
        player.playerListName(null);
        nametags.remove(player);
    }

    private void persist() {
        if (!plugin.settings().persistent()) {
            return;
        }
        Map<UUID, NicknameStorage.StoredNickname> data = new LinkedHashMap<>();
        for (Map.Entry<UUID, Nickname> entry : nicknames.entrySet()) {
            data.put(entry.getKey(),
                    new NicknameStorage.StoredNickname(entry.getValue().raw(), lastKnownNames.get(entry.getKey())));
        }
        storage.saveNicknames(data);
    }
}
