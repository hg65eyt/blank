# Random Server (Fabric Mod for Minecraft 26.3)

Connect to a random Minecraft server with a single click from the **Title Screen**, **Multiplayer Screen**, or (optionally) the **Pause Menu**.

## Features

- **One-click connect:** Adds a **Random Server** button to the top-right of the Title Screen and Multiplayer Screen.
- **Uses your saved servers out of the box:** Automatically pulls entries from your Multiplayer server list (`servers.dat`).
- **Custom local server list:** Add any `host` or `host:port` entries in `config/randomserver.json`.
- **Optional remote server list URL:** Point `remoteListUrl` at an HTTP/HTTPS endpoint returning either:
  - a JSON array of strings (`["play.example.com", "mc.example.org:25566"]`),
  - a JSON object with a `servers` array (entries can be strings or objects with `address` / `ip`), or
  - plain text with one server address per line (`#` comments ignored).
- **Avoids immediate repeats:** Won't pick the same server twice in a row when 2 or more servers are in the pool.
- **Non-blocking:** Fetches remote server lists off the render thread so the UI never freezes.
- **Friendly fallback screen:** Displays a clear message if no servers are available or the selected address is invalid.

## Configuration

On first launch, the mod creates `config/randomserver.json`:

```json
{
  "includeMultiplayerList": true,
  "avoidImmediateRepeat": true,
  "showOnTitleScreen": true,
  "showOnMultiplayerScreen": true,
  "showOnPauseScreen": false,
  "remoteListUrl": "",
  "remoteTimeoutMs": 4000,
  "servers": []
}
```

| Option | Default | Description |
| --- | --- | --- |
| `includeMultiplayerList` | `true` | Include servers saved in your Multiplayer menu. |
| `avoidImmediateRepeat` | `true` | Skip the last connected server when 2+ servers exist. |
| `showOnTitleScreen` | `true` | Show the button on the main Title Screen. |
| `showOnMultiplayerScreen` | `true` | Show the button on the Multiplayer Screen. |
| `showOnPauseScreen` | `false` | Show the button on the in-game Pause Menu. |
| `remoteListUrl` | `""` | Optional URL to fetch extra server addresses from. |
| `remoteTimeoutMs` | `4000` | Timeout (ms) for fetching `remoteListUrl`. |
| `servers` | `[]` | Extra server addresses (`host` or `host:port`). |

## Build & Install

### Requirements
- **Java 25**
- **Gradle 9.7.1+** (required by Fabric Loom `1.18-SNAPSHOT`)
- **Minecraft 26.3** (unobfuscated — no Yarn mappings needed)
- **Fabric Loader 0.19.5+** and **Fabric API `0.161.0+26.3`**

### Build
```bash
gradle build
```
The compiled mod JAR will be written to `build/libs/randomserver-1.0.0.jar`.

### Install
1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft `26.3`.
2. Download **Fabric API** for `26.3` (`0.161.0+26.3`) and place it in your `.minecraft/mods` folder.
3. Copy `build/libs/randomserver-1.0.0.jar` into `.minecraft/mods`.
4. Launch Minecraft, add servers to your Multiplayer list (or `config/randomserver.json`), and click **Random Server**.
