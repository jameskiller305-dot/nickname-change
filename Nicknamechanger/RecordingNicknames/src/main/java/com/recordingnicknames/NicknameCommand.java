package com.recordingnicknames;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** The /nickname command and its tab completion. */
public final class NicknameCommand implements TabExecutor {

    private static final String PERM_USE = "recordingnicknames.use";
    private static final String PERM_ADMIN = "recordingnicknames.admin";
    private static final String PERM_RELOAD = "recordingnicknames.reload";
    private static final String PERM_BYPASS = "recordingnicknames.bypass";
    private static final Pattern SCENE_NAME = Pattern.compile("[A-Za-z0-9_-]{1,32}");

    private final RecordingNicknamesPlugin plugin;

    public NicknameCommand(RecordingNicknamesPlugin plugin) {
        this.plugin = plugin;
    }

    private NicknameManager manager() {
        return plugin.manager();
    }

    private Messages messages() {
        return plugin.messages();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            messages().send(sender, "usage");
            return true;
        }
        String first = args[0].toLowerCase(Locale.ROOT);

        if (first.equals("scene")) {
            handleScene(sender, args);
            return true;
        }
        if (args.length == 1) {
            switch (first) {
                case "reset" -> resetSelf(sender);
                case "list" -> list(sender);
                case "reload" -> reload(sender);
                case "resetall" -> resetAll(sender);
                default -> setSelf(sender, args[0]);
            }
            return true;
        }
        if (args.length == 2) {
            if (first.equals("reset")) {
                resetOther(sender, args[1]);
            } else {
                setOther(sender, args[0], args[1]);
            }
            return true;
        }
        messages().send(sender, "usage");
        return true;
    }

    private void setSelf(CommandSender sender, String input) {
        if (!(sender instanceof Player player)) {
            messages().send(sender, "player-only");
            return;
        }
        if (!canChangeOwn(sender)) {
            messages().send(sender, "no-permission");
            return;
        }
        Nickname nickname;
        try {
            nickname = manager().parse(input);
            manager().checkAvailable(player.getUniqueId(), nickname);
        } catch (InvalidNicknameException ex) {
            messages().send(sender, ex.messageKey(), ex.resolvers());
            return;
        }
        String blockingTeam = manager().set(player.getUniqueId(), player.getName(), nickname);
        messages().send(sender, "nickname-set-self", Placeholder.component("nickname", nickname.component()));
        warnForeignTeam(sender, player.getName(), blockingTeam);
    }

    private void resetSelf(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            messages().send(sender, "player-only");
            return;
        }
        if (!canChangeOwn(sender)) {
            messages().send(sender, "no-permission");
            return;
        }
        if (!manager().reset(player.getUniqueId())) {
            messages().send(sender, "no-nickname-self");
            return;
        }
        messages().send(sender, "nickname-reset-self");
    }

    private void setOther(CommandSender sender, String targetName, String input) {
        if (!sender.hasPermission(PERM_ADMIN)) {
            messages().send(sender, "no-permission");
            return;
        }
        OfflinePlayer target = resolveTarget(targetName);
        if (target == null) {
            messages().send(sender, "unknown-player", Placeholder.unparsed("player", targetName));
            return;
        }
        String realName = realName(target);
        if (isProtected(sender, target)) {
            messages().send(sender, "target-bypass", Placeholder.unparsed("player", realName));
            return;
        }
        Nickname nickname;
        try {
            nickname = manager().parse(input);
            manager().checkAvailable(target.getUniqueId(), nickname);
        } catch (InvalidNicknameException ex) {
            messages().send(sender, ex.messageKey(), ex.resolvers());
            return;
        }

        String blockingTeam = manager().set(target.getUniqueId(), target.getName(), nickname);
        messages().send(sender, "nickname-set-other",
                Placeholder.unparsed("player", realName),
                Placeholder.component("nickname", nickname.component()));
        notifyTarget(sender, target, "nickname-set-target", nickname);
        warnForeignTeam(sender, realName, blockingTeam);
    }

    private void resetOther(CommandSender sender, String targetName) {
        if (!sender.hasPermission(PERM_ADMIN)) {
            messages().send(sender, "no-permission");
            return;
        }
        OfflinePlayer target = resolveTarget(targetName);
        if (target == null) {
            messages().send(sender, "unknown-player", Placeholder.unparsed("player", targetName));
            return;
        }
        String realName = realName(target);
        if (isProtected(sender, target)) {
            messages().send(sender, "target-bypass", Placeholder.unparsed("player", realName));
            return;
        }
        if (!manager().reset(target.getUniqueId())) {
            messages().send(sender, "no-nickname-other", Placeholder.unparsed("player", realName));
            return;
        }
        messages().send(sender, "nickname-reset-other", Placeholder.unparsed("player", realName));
        notifyTarget(sender, target, "nickname-reset-target", null);
    }

    private void resetAll(CommandSender sender) {
        if (!sender.hasPermission(PERM_ADMIN)) {
            messages().send(sender, "no-permission");
            return;
        }
        int count = manager().resetAll();
        messages().send(sender, "resetall-done", Placeholder.unparsed("count", String.valueOf(count)));
    }

    private void list(CommandSender sender) {
        if (!sender.hasPermission(PERM_ADMIN) && !canChangeOwn(sender)) {
            messages().send(sender, "no-permission");
            return;
        }
        Map<UUID, Nickname> all = manager().snapshot();
        if (all.isEmpty()) {
            messages().send(sender, "list-empty");
            return;
        }
        List<Map.Entry<UUID, Nickname>> entries = new ArrayList<>(all.entrySet());
        entries.sort(Comparator.comparing(
                (Map.Entry<UUID, Nickname> entry) -> entry.getValue().plain().toLowerCase(Locale.ROOT)));

        messages().send(sender, "list-header", Placeholder.unparsed("count", String.valueOf(entries.size())));
        for (Map.Entry<UUID, Nickname> entry : entries) {
            boolean online = Bukkit.getPlayer(entry.getKey()) != null;
            messages().send(sender, "list-entry",
                    Placeholder.unparsed("player", manager().getRealName(entry.getKey())),
                    Placeholder.component("nickname", entry.getValue().component()),
                    Placeholder.unparsed("status", online ? "online" : "offline"));
        }
    }

    private void reload(CommandSender sender) {
        if (!sender.hasPermission(PERM_RELOAD)) {
            messages().send(sender, "no-permission");
            return;
        }
        plugin.reload();
        messages().send(sender, "reload-done");
    }

    private void handleScene(CommandSender sender, String[] args) {
        if (!sender.hasPermission(PERM_ADMIN)) {
            messages().send(sender, "no-permission");
            return;
        }
        if (args.length < 2) {
            messages().send(sender, "scene-usage");
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);

        if (action.equals("list")) {
            Map<String, Integer> sizes = manager().sceneSizes();
            if (sizes.isEmpty()) {
                messages().send(sender, "scene-list-empty");
                return;
            }
            messages().send(sender, "scene-list-header");
            for (Map.Entry<String, Integer> entry : sizes.entrySet()) {
                messages().send(sender, "scene-list-entry",
                        Placeholder.unparsed("scene", entry.getKey()),
                        Placeholder.unparsed("count", String.valueOf(entry.getValue())));
            }
            return;
        }

        if (!(action.equals("save") || action.equals("load") || action.equals("delete")) || args.length != 3) {
            messages().send(sender, "scene-usage");
            return;
        }
        String name = args[2];
        if (!SCENE_NAME.matcher(name).matches()) {
            messages().send(sender, "scene-invalid-name");
            return;
        }

        switch (action) {
            case "save" -> {
                if (manager().saveScene(name)) {
                    messages().send(sender, "scene-saved",
                            Placeholder.unparsed("scene", name.toLowerCase(Locale.ROOT)),
                            Placeholder.unparsed("count", String.valueOf(manager().snapshot().size())));
                } else {
                    messages().send(sender, "scene-empty");
                }
            }
            case "load" -> {
                NicknameManager.SceneResult result = manager().loadScene(name);
                if (result == null) {
                    messages().send(sender, "scene-not-found", Placeholder.unparsed("scene", name));
                } else {
                    messages().send(sender, "scene-loaded",
                            Placeholder.unparsed("scene", name.toLowerCase(Locale.ROOT)),
                            Placeholder.unparsed("applied", String.valueOf(result.applied())),
                            Placeholder.unparsed("failed", String.valueOf(result.failed())));
                }
            }
            default -> {
                if (manager().deleteScene(name)) {
                    messages().send(sender, "scene-deleted",
                            Placeholder.unparsed("scene", name.toLowerCase(Locale.ROOT)));
                } else {
                    messages().send(sender, "scene-not-found", Placeholder.unparsed("scene", name));
                }
            }
        }
    }

    private boolean canChangeOwn(CommandSender sender) {
        return sender.hasPermission(PERM_USE)
                || (plugin.settings().adminCanChangeOwn() && sender.hasPermission(PERM_ADMIN));
    }

    private boolean isProtected(CommandSender sender, OfflinePlayer target) {
        NicknameSettings settings = plugin.settings();
        if (!settings.bypassEnabled()) {
            return false;
        }
        if (sender instanceof Player self && self.getUniqueId().equals(target.getUniqueId())) {
            return false;
        }
        if (!(sender instanceof Player) && settings.consoleIgnoresBypass()) {
            return false;
        }
        Player online = target.getPlayer();
        return online != null && online.hasPermission(PERM_BYPASS);
    }

    private OfflinePlayer resolveTarget(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online;
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        if (cached != null && cached.hasPlayedBefore()) {
            return cached;
        }
        return null;
    }

    private static String realName(OfflinePlayer player) {
        String name = player.getName();
        return name != null ? name : player.getUniqueId().toString();
    }

    private void notifyTarget(CommandSender sender, OfflinePlayer target, String key, Nickname nickname) {
        Player online = target.getPlayer();
        if (online == null || !plugin.settings().notifyTarget()) {
            return;
        }
        if (sender instanceof Player self && self.getUniqueId().equals(online.getUniqueId())) {
            return;
        }
        if (nickname == null) {
            messages().send(online, key);
        } else {
            messages().send(online, key, Placeholder.component("nickname", nickname.component()));
        }
    }

    private void warnForeignTeam(CommandSender sender, String playerName, String team) {
        if (team != null) {
            messages().send(sender, "nametag-foreign-team",
                    Placeholder.unparsed("player", playerName),
                    Placeholder.unparsed("team", team));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        Set<String> candidates = new LinkedHashSet<>();
        boolean admin = sender.hasPermission(PERM_ADMIN);

        if (args.length == 1) {
            if (admin || canChangeOwn(sender)) {
                candidates.add("reset");
                candidates.add("list");
            }
            if (sender.hasPermission(PERM_RELOAD)) {
                candidates.add("reload");
            }
            if (admin) {
                candidates.add("resetall");
                candidates.add("scene");
                for (Player player : Bukkit.getOnlinePlayers()) {
                    candidates.add(player.getName());
                }
            }
        } else if (args.length == 2 && admin) {
            String first = args[0].toLowerCase(Locale.ROOT);
            if (first.equals("reset")) {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    candidates.add(player.getName());
                }
                candidates.addAll(manager().nicknamedRealNames());
            } else if (first.equals("scene")) {
                Collections.addAll(candidates, "save", "load", "delete", "list");
            }
        } else if (args.length == 3 && admin && args[0].equalsIgnoreCase("scene")) {
            String action = args[1].toLowerCase(Locale.ROOT);
            if (action.equals("load") || action.equals("delete")) {
                candidates.addAll(manager().sceneSizes().keySet());
            }
        }

        List<String> matches = StringUtil.copyPartialMatches(args[args.length - 1], candidates, new ArrayList<>());
        matches.sort(String.CASE_INSENSITIVE_ORDER);
        return matches;
    }
}
