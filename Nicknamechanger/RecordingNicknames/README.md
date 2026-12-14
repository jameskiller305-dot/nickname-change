# RecordingNicknames

Paper plugin for scripted SMP recordings. Staff can give any player a custom nickname (Steve, Alex, Herobrine...)
that shows in chat, the TAB list, above the head, and in death, join, quit and advancement messages. Changes apply
instantly, with no reconnect. Real usernames, UUIDs, skins, inventories, permissions and stats are never touched.

Requires Paper 1.21.x and Java 21. Not compatible with Folia.

## Build

```bash
mvn clean package
```

Copy `target/RecordingNicknames-1.0.0.jar` into the server's `plugins` folder and restart. To target a newer
Paper API, change `paper.version` in `pom.xml`.

## Commands

| Command | Description | Permission |
|---|---|---|
| `/nickname <name>` | Change your nickname | `recordingnicknames.use` |
| `/nickname reset` | Restore your identity | `recordingnicknames.use` |
| `/nickname <player> <name>` | Change another player's nickname (online, or offline if the server knows them) | `recordingnicknames.admin` |
| `/nickname reset <player>` | Reset another player's nickname | `recordingnicknames.admin` |
| `/nickname list` | List players using nicknames | `use` or `admin` |
| `/nickname reload` | Reload the config and re-apply nicknames | `recordingnicknames.reload` |
| `/nickname resetall` | Remove every nickname | `recordingnicknames.admin` |
| `/nickname scene save\|load\|delete <name>`, `scene list` | Saved casts | `recordingnicknames.admin` |

Alias: `/rnick`. Nicknames are single words. `reset`, `list`, `reload`, `resetall` and `scene` are subcommands, so to
use one as your own nickname write `/nickname <yourname> list`.

### Scenes

```
/nickname Player1 Steve
/nickname Player2 Alex
/nickname scene save episode5
/nickname resetall
/nickname scene load episode5
```

Loading a scene clears all current nicknames and applies the saved ones. Entries that no longer pass the
config rules are skipped and reported.

## Permissions

| Permission | Default |
|---|---|
| `recordingnicknames.use` | op |
| `recordingnicknames.admin` | op |
| `recordingnicknames.reload` | op |
| `recordingnicknames.bypass` | nobody |

Bypass stops others from changing or resetting your nickname. It is not op by default so admins can still
re-assign each other. It can only be checked for online players, and the console ignores it unless
`permissions.console-ignores-bypass` is false.

## Configuration

`config.yml` is commented. It covers persistence, which places use nicknames (chat, TAB, name tag, death,
join/quit, advancements), `reset-on-quit`, `notify-target`, length limits, allowed characters, colour codes,
duplicate and real-username rules, blocked names, permission behaviour and all messages.

Nicknames are stored by UUID in `plugins/RecordingNicknames/nicknames.yml`, scenes in `scenes.yml`. An unreadable
file is renamed to `*.corrupt-<timestamp>` instead of being overwritten.

## How it works

| Place | Method |
|---|---|
| Display name | `Player#displayName` |
| TAB list | `Player#playerListName` (the list stays sorted by real name) |
| Chat | Wraps the active chat renderer and swaps only the name, so other chat plugins' formats still work |
| Death, join, quit, advancements | The name inside the message is replaced, including killers. The vanilla click (`/tell`) and hover (name, UUID) data on that name is dropped |
| Other plugins | Call `RecordingNicknamesPlugin#manager()`: `get(UUID)` and `rewrite(Component, Player...)` |

### Name above the head

Minecraft draws this from the profile name, and Paper has no API to change it without altering the profile, which
would change `getName()` and affect permissions and other plugins. So the plugin hides the vanilla tag with a
private scoreboard team (`recnick_xxxxxxxx`, name tag visibility never) and attaches a text display with the
nickname to the player. The display is hidden from that player and is not saved with the world.

* Teams made by other plugins are never modified. If a player is already on one, their tag is left as is, a
  warning is logged and the staff member is told.
* Only the main scoreboard is used.
* The display is rebuilt after teleports, respawns and world changes. If that misbehaves on your server, set
  `display.nametag: false`. Everything else keeps working.
* The tag does not lower when sneaking and is not hidden by invisibility. Tune `display.nametag-height-offset`.
* Leftover `recnick_*` teams are removed at startup.

### Where the real name can still show

Command arguments and tab completion, `/list`, other plugins' output, vanilla messages not listed above
(such as `/msg` feedback) and TAB sort order.

## Test checklist

1. `/nickname Steve` as an op: TAB, name tag and chat show Steve.
2. `/nickname <player> Alex`: updates immediately.
3. Reset both; `/team list` shows no `recnick_*` teams.
4. Four players with four nicknames; `/nickname list`.
5. Chat with `display.chat` on and off.
6. Death messages, with and without a nicknamed killer; no `/tell` suggestion on the name.
7. Restart: nicknames return (and do not when `persistence.enabled` is false).
8. A non-op cannot use admin subcommands; a player with `bypass` cannot be changed by an admin.
9. Skin, inventory and UUID are unchanged while disguised.
10. Put a player in an existing team, then nickname them: the team is untouched and a warning appears.
11. `/tp`, respawn and dimension change keep the name tag attached.
12. `scene save`, `resetall`, `scene load`.

## Source layout

```
src/main/java/com/recordingnicknames/
  RecordingNicknamesPlugin  entry point and reload
  NicknameManager           state, validation, scenes
  NametagManager            hidden-tag team and text display
  NicknameListener          chat, messages, teleport hooks
  NicknameCommand           /nickname and tab completion
  NicknameStorage           YAML persistence
  NicknameSettings, Messages, ComponentRewriter, Nickname, InvalidNicknameException
```
