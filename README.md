# NoSoloPlay

NoSoloPlay keeps players connected in a waiting queue until enough people are online. Set a minimum player count for your server and optionally give each player a daily solo-play allowance. The server enforces the queue and tracks each player's balance.

NoSoloPlay 1.0.1 supports **Minecraft 1.12.2**, **Forge 14.23.5.2860**, and **Java 8**. This release improves compatibility with third-party voice chat mods while players are in the waiting queue on dedicated Forge servers.

## Installation

1. Install `NoSoloPlay-1.0.1.jar` in the `mods` folder on the server and on each client.
2. Start the server once to generate `config/nosoloplay.cfg`. For LAN games the host controls the settings.
3. Set your minimum player count and choose whether to offer limited solo play. Private single-player games continue normally. LAN enforcement starts when the host opens the world to LAN.

Players in the queue count toward the minimum. Press your chat key (**T** by default) or **/** to chat and enter commands. Select **Play solo?** to spend your allowance if the server offers one. During solo play, the clock hand steps clockwise as the balance decreases. The time turns red at five minutes and a short note plays.

## Server configuration

| Setting | Default | Effect |
| --- | --- | --- |
| `general.enabled` | `true` | Enables enforcement. |
| `general.minimumPlayers` | `2` | Connected players needed for unrestricted play. |
| `general.enforceOnLAN` | `true` | Enforces the requirement in games opened to LAN. |
| `general.operatorBypass` | `false` | Lets operators and the LAN host bypass the queue. |
| `general.disconnectGracePeriodSeconds` | `0` | Gives active players additional time after the player count falls. |
| `solo.allowSoloPlay` | `false` | Offers limited solo play. |
| `solo.dailySoloMinutes` | `60` | Daily minutes when the exact seconds override is unset. |
| `solo.dailySoloSeconds` | `-1` | Exact daily seconds. Use `-1` for the minutes setting or `0` for no allowance. |
| `solo.dailyResetTime` | `00:00` | Daily reset time in 24-hour format. |
| `solo.resetTimezone` | `America/New_York` | Time zone for the daily reset. |
| `interface.showSoloCountdown` | `true` | Allows clients to display the countdown. |
| `interface.countdownWarningSeconds` | `60` | Sets a separate warning in chat. Use `0` to disable it. |

Restart the server after editing the file. Back up the world's `nosoloplay` directory with the rest of the world. When upgrading from 0.1, start the server with the existing allowance settings so it can convert saved usage to remaining time using the previous maximum.

## Operator commands

These commands require permission level 2. Server console commands omit the leading slash.

| Command | Effect |
| --- | --- |
| `/noSoloPlay enable` or `/noSoloPlay disable` | Turns enforcement on or off. |
| `/noSoloPlay limitedPlay enable` or `/noSoloPlay limitedPlay disable` | Offers or removes limited solo play. |
| `/noSoloPlay limitedPlay setTimer <amount> <unit>` | Sets the daily maximum in whole seconds, minutes, or hours. Existing balances keep their time up to the new maximum. The next reset grants the new maximum. |
| `/noSoloPlay limitedPlay refill <target>` | Refills the balances of matched online players without starting solo play for anyone in the queue. Accepts a username or `@a`, `@s`, `@p`, `@r`, or `@e` with normal selector filters. `@e` affects players only and `@s` requires a player sender. |

## Client HUD commands

| Command | Effect |
| --- | --- |
| `/noSoloPlay ui` | Opens the HUD editor. Drag the preview, resize with **−** or **+**, and press **G** for the alignment grid. **Done** or **Escape** saves your settings. |
| `/noSoloPlay ui enable` or `/noSoloPlay ui disable` | Shows or hides your countdown without affecting the server timer. |
| `/noSoloPlay ui reset` | Restores the default position, scale, visibility, and grid setting. |

Preferences are saved in the client's `config/nosoloplay-client.cfg` and apply across servers.

## Development and compatibility

Use a Java 8 JDK and the Gradle wrapper. Run `gradlew.bat clean build` on Windows or `./gradlew clean build` elsewhere. The build runs the packet-handling and allowance regression tests and writes the release JAR to `build/libs/`.

IntelliJ's shared **runClient** configuration opens an isolated development client. **pushToModpack** builds and installs the JAR into the local CurseForge RLCraft profile or the profile specified with `-PmodpackDir=<path>`.

Waiting freezes the player while the surrounding world keeps ticking. Recent combat can delay entry to the queue by up to ten seconds. Compatibility with other coremods and additional RLCraft add-ons depends on how they handle player ticks, interactions, and networking.

## Credits

> Clock texture: [Simple Clock - 16x16](https://opengameart.org/content/simple-clock-16x16) by [MSavioti](https://opengameart.org/users/msavioti), released under [CC0 1.0 Universal](https://creativecommons.org/publicdomain/zero/1.0/). Special thanks to MSavioti for making this asset freely available.

NoSoloPlay's original code and content are All Rights Reserved under [LICENSE.txt](LICENSE.txt). The clock retains its separate CC0 license. The development-template notices are in [docs/third-party/forge-mdk](docs/third-party/forge-mdk).
