# RankForge

Ranks for Paper servers, with in-game menus and a web page for editing permissions.

Needs Paper 1.21.4 or a later 1.21 version, and Java 21. It does not run on Spigot or Folia.

## Install

1. Copy `build/libs/RankForge-1.2.0.jar` into your server's `plugins` folder.
2. Remove any other permissions plugin, such as LuckPerms. Two at once will conflict.
3. Restart the server, then run `/rank` as an operator.

It starts with four example ranks: Member (default), VIP, Moderator and Admin. Admin has every permission.

## Commands

Everything here needs `rankforge.admin`, which operators have. Other players who run `/rank` just see their own rank.

| Command | What it does |
| --- | --- |
| `/rank` | Opens the menu |
| `/rank web` | Gives you a private link to the web editor |
| `/rank web close` | Stops every web link working |
| `/rank set <player> <rank> [time] [reason]` | Changes a player's rank, online or offline |
| `/rank info <player>` | Shows a player's rank, when it ends and why they have it |
| `/rank list` | Lists ranks |
| `/rank create <id>` | Creates a rank |
| `/rank delete <rank>` | Deletes a rank; its players move to the default |
| `/rank allow <rank> <permission>` | Allows a permission |
| `/rank deny <rank> <permission>` | Denies a permission |
| `/rank unset <rank> <permission>` | Removes a permission |
| `/rank reload` | Re-reads all files |

## Timed ranks and reasons

You can set a time and a reason in the menu, the web editor or the command:

```
/rank set Steve vip 30d Promotion
/rank set Steve default 7d Broke the rules
```

- Times look like `30m`, `12h`, `7d`, `2w`, `1mo` or `1y`, and can be combined: `1w12h`. Leave it out for a permanent rank.
- When a timed rank ends, the player goes back to the rank they had before. A permanent rank replaces everything.
- If you give no reason, it is filled in as Promotion or Demotion by comparing weights.
- Players see their new rank, how long it lasts and the reason in chat, so keep private notes out of it.

## Opening the web editor from another computer

Links only open on the server's own machine at first. To use them from elsewhere, edit
`plugins/RankForge/config.yml`, then run `/rank reload`:

```yaml
web:
  bind-address: 0.0.0.0
  public-url: 'http://your-server-address:8765'
```

Port 8765 must also be open. On a rented server you usually add the port in the hosting panel, and may have to
change `port` to the one you are given.

Anyone who has a link can edit ranks until it expires, 30 minutes by default. Plain `http` is not encrypted, so
for regular use over the internet put the editor behind an `https` reverse proxy and use that address as `public-url`.

## How permissions combine

- A rank gets everything from the ranks it inherits. Its own settings win over inherited ones.
- `essentials.*` covers a group and `*` covers everything, but only permissions that plugins have registered with
  the server. If a wildcard misses one, add that permission by name.
- The more specific setting wins: allow `essentials.*` and deny `essentials.fly` to give everything except fly.

## Prefixes

Use either `&a[VIP]` or `<green>[VIP]`. If another plugin handles chat, the tab list or name tags, turn that part off
in `config.yml`.

## Vault

If [Vault](https://www.spigotmc.org/resources/vault.34315/) is installed, RankForge connects to it on startup, so
shop and chat plugins that support Vault can use your ranks. The server log says "Connected to Vault".

- Prefixes are passed on with `&` colour codes. There are no suffixes.
- Each player has one rank, so a shop that adds a rank replaces the old one. It never lowers a player: an admin who
  buys VIP stays an admin.
- Ranks given by a shop are permanent. A shop that removes a rank puts the player back on the default rank, or on the
  one they had before if it was a timed rank.
- Shops can sell ranks, but not single permissions for one player.
- If another plugin formats chat, set `chat.enabled` to `false` in `config.yml`.

RankForge does not handle money. Vault needs a separate economy plugin for that.

## Building

`gradlew build` compiles the plugin and runs the tests. `gradlew previewEditor` runs the web editor without a
Minecraft server. Both need Java 21.

## Project layout

The code is in `src/main/java/dev/rankforge`:

| Package | What it does |
| --- | --- |
| `rank` | Ranks, who has them, how permissions combine, and saving to disk |
| `player` | Gives online players their permissions, prefixes and chat format |
| `command` | The `/rank` command and its suggestions |
| `gui` | The in-game menus |
| `web` | The web editor's server; its page is in `src/main/resources/web` |
| `vault` | The connection to Vault |
| `util` | Text colours and lengths of time |

`RankForgePlugin` starts everything and connects the parts.
