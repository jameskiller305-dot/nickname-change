package com.recordingnicknames;

import org.bukkit.Bukkit;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Replaces the name above a player's head. The vanilla tag is hidden with a private scoreboard team and a
 * text display showing the nickname rides on the player. Teams created by other plugins are never modified.
 * Main thread only.
 */
public final class NametagManager {

    static final String TEAM_PREFIX = "recnick_";

    private final RecordingNicknamesPlugin plugin;
    private final Map<UUID, UUID> displays = new HashMap<>();
    private final Set<UUID> warned = new HashSet<>();

    public NametagManager(RecordingNicknamesPlugin plugin) {
        this.plugin = plugin;
    }

    private static String teamName(UUID playerId) {
        return TEAM_PREFIX + playerId.toString().substring(0, 8);
    }

    private Scoreboard mainBoard() {
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        return manager == null ? null : manager.getMainScoreboard();
    }

    /** Returns the name of the foreign team that blocked the change, or null on success. */
    public String apply(Player player, Nickname nickname) {
        if (!plugin.settings().nametag()) {
            remove(player);
            return null;
        }
        Scoreboard board = mainBoard();
        if (board == null) {
            return null;
        }

        UUID id = player.getUniqueId();
        String ownTeamName = teamName(id);
        Team current = board.getEntryTeam(player.getName());
        if (current != null && !current.getName().equals(ownTeamName)) {
            removeDisplay(id);
            if (warned.add(id)) {
                plugin.getLogger().warning(player.getName() + " is on scoreboard team '" + current.getName()
                        + "' (not created by RecordingNicknames); their name tag was left unchanged.");
            }
            return current.getName();
        }

        Team team = board.getTeam(ownTeamName);
        if (team == null) {
            team = board.registerNewTeam(ownTeamName);
        }
        team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        if (current == null) {
            team.addEntry(player.getName());
        }
        showDisplay(player, nickname);
        return null;
    }

    /** Restores the vanilla name tag. */
    public void remove(Player player) {
        UUID id = player.getUniqueId();
        removeDisplay(id);
        warned.remove(id);
        Scoreboard board = mainBoard();
        if (board == null) {
            return;
        }
        Team team = board.getTeam(teamName(id));
        if (team != null) {
            team.removeEntry(player.getName());
            if (team.getEntries().isEmpty()) {
                team.unregister();
            }
        }
    }

    /** Removes only the text display. */
    public void removeDisplay(UUID playerId) {
        UUID displayId = displays.remove(playerId);
        if (displayId != null) {
            Entity entity = Bukkit.getEntity(displayId);
            if (entity != null) {
                entity.remove();
            }
        }
    }

    /** Removes every display and team created by this plugin. */
    public void removeAll() {
        for (UUID displayId : new ArrayList<>(displays.values())) {
            Entity entity = Bukkit.getEntity(displayId);
            if (entity != null) {
                entity.remove();
            }
        }
        displays.clear();
        warned.clear();
        purgeStaleTeams();
    }

    /** Removes leftover teams from a previous run; scoreboard teams are saved with the world. */
    public void purgeStaleTeams() {
        Scoreboard board = mainBoard();
        if (board == null) {
            return;
        }
        for (Team team : new ArrayList<>(board.getTeams())) {
            if (team.getName().startsWith(TEAM_PREFIX)) {
                team.unregister();
            }
        }
    }

    private void showDisplay(Player player, Nickname nickname) {
        TextDisplay display = findDisplay(player);
        if (display != null) {
            configure(display, nickname);
            return;
        }

        Consumer<TextDisplay> initializer = spawned -> configure(spawned, nickname);
        TextDisplay created = player.getWorld().spawn(player.getLocation(), TextDisplay.class, initializer);
        if (!player.addPassenger(created)) {
            created.remove();
            plugin.getLogger().warning("Could not attach the name tag to " + player.getName()
                    + " (another plugin cancelled the mount?).");
            return;
        }
        player.hideEntity(plugin, created);
        displays.put(player.getUniqueId(), created.getUniqueId());
    }

    private void configure(TextDisplay display, Nickname nickname) {
        display.text(nickname.component());
        display.setBillboard(Display.Billboard.CENTER);
        display.setPersistent(false);
        display.setShadowed(false);
        display.setSeeThrough(false);
        display.setTransformation(new Transformation(
                new Vector3f(0f, (float) plugin.settings().nametagHeight(), 0f),
                new AxisAngle4f(),
                new Vector3f(1f, 1f, 1f),
                new AxisAngle4f()));
    }

    /** Returns the display still riding the player, or null if it was ejected or removed. */
    private TextDisplay findDisplay(Player player) {
        UUID displayId = displays.get(player.getUniqueId());
        if (displayId == null) {
            return null;
        }
        Entity entity = Bukkit.getEntity(displayId);
        if (entity instanceof TextDisplay display && display.isValid() && player.getPassengers().contains(display)) {
            return display;
        }
        if (entity != null) {
            entity.remove();
        }
        displays.remove(player.getUniqueId());
        return null;
    }
}
