# DeathBan Mod (NeoForge 1.21.1)

A **100% server-side** progressive death-ban mod for Minecraft `1.21.1` (NeoForge). Players do **not** need to install this mod on their client.

## Features
- **Progressive Death Ban:** Each death increases the temporary ban by **+5 minutes** (`1st death = 5m`, `2nd = 10m`, `3rd = 15m`, ...).
- **Vanilla Respawn Compatibility:** Drops items at the death location and defers respawn until the player re-joins after the ban expires, respecting beds/respawn anchors (or falling back to world spawn if broken).
- **Persistent Storage:** Death counts and active ban timers are saved in world `SavedData` (`deathban_data`).

## Installation
1. Download or build `deathban-1.0.0.jar`.
2. Place it into the server's `/mods` directory.
3. Make sure `hardcore=false` is set in `server.properties` so players can revive after their ban expires.

## Admin Commands (OP / Level 2+)
| Command | Description |
|---|---|
| `/revive <player>` | Immediately unbans a player (keeps their death count). |
| `/deathban reset <player>` | Resets a player's death count to `0` and clears any active ban. |
| `/deathban info <player>` | Shows total deaths and remaining ban duration. |

## Building
```bash
gradle build
```
Output JAR: `build/libs/deathban-1.0.0.jar`
