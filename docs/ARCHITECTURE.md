# Architecture

Current as of **0.0.5**. Historical records live in the other files in `docs/`.

## Source layout

| Source set | Package | Contents |
| --- | --- | --- |
| `main` | `thenull` | `TheNull` entrypoint, `NullCommands` (`/null`) |
| | `thenull.block` | `NullBlocks` registry and the `thenull:native` block tag |
| | `thenull.timer` | Regeneration and corrosion: `BlockTimers`, `TimerEntry`, `ChunkTimers`, `BlockClass` |
| | `thenull.travel` | `NullPortal`, `NullTeleport`, `SafeLanding`, `PlayerData` (return origin) |
| | `thenull.text` | `NullMessages`, all player-facing text |
| | `thenull.worldgen` | `NullLayout` constants, `LayeredChunkGenerator`, caves, central chamber |
| | `thenull.mixin` | Block-change hook, player entry/respawn/death rules, generator random state |
| `client` | `thenull.client` | Renderer predicates and client-only mixins (`thenull.client.mixins.json`) |
| `verification` | `thenull.verification` | Offline checks and the disposable dedicated-server harness |
| `clientVerification` | `thenull.verification` | Client game-test and performance capture |

Loom's `splitEnvironmentSourceSets()` keeps client classes out of the server
compile classpath; both `main` and `client` ship in the one playable JAR.

## Dimension layout

`NullLayout` is the single source for region boundaries:

| Y range | Region |
| --- | --- |
| 0..255 | Upper Sift (vanilla noise band) |
| -4..-1 | Bedrock separator |
| -256..-5 | Guaranteed air gap |
| -1756..-257 | Lower Null: native surface, caves, central chamber |
| -1760..-1757 | Bottom bedrock |

"Lower Null" means below the separator (`y < -4`). Timers, the XP rule, the
spawn ban and the client darkness all use `NullLayout.isLowerRegion`.

## Block timers

`LevelChunkBlockChangeMixin` reports every effective block change in a loaded
chunk to `BlockTimers.onBlockChanged`, so players, pistons, fluids,
explosions, falling blocks, growth, dispensers and commands are all treated
the same. Each position holds at most one `TimerEntry`, stored in a persistent
chunk attachment (`thenull:position_timers`). The entry also records the
natural terrain underneath it.

| Change in the lower Null | Result |
| --- | --- |
| Natural native terrain removed | `RESTORE` after 60 s: flickers for the last 5 s, then returns. Ores return as abyssite stone. A flickering block cannot be mined. |
| Foreign block appears | `CORRODE` after 90 s. Id changes (dirt to grass, concrete powder setting) keep the deadline. Containers drop their contents. |
| Native block appears that was not terrain | `EXPIRE` after 60 min |
| A corroding or expiring block is removed | The terrain it covered is restored |
| Portal block broken | Reforms after 5 min. Placing crying obsidian back is permanent. |

Flowing fluid, moving pistons and bedrock are ignored; fluid sources corrode.
Timers use wall-clock time. Chunks resume their timers on load, and each tick
processes at most 512 due steps. Each chunk holds at most 16,384 timers.

## Travel

- Every teleport into `thenull:sift` from another dimension saves the
  player's return origin. Arrivals from the Overworld also rebuild the portal.
- The portal's 3x3 crying obsidian sits on the chamber floor. Only players in
  the lower Null need it; upper-Sift players can always leave.
- Returning checks that the saved origin is still safe. If it is not, the
  player lands at the nearest safe spot. Ceilinged dimensions are scanned
  vertically, not by heightmap.
- Spawn points below the separator are refused. Dying there clears all experience.

## Player-facing text

`NullMessages` renders every message in the visual style of the shared
`sh.harold.library` message module (gray/aqua info, green/yellow success, red
error, bold topic label), using vanilla components. The library is not a
dependency: it is GPL-3.0, its Fabric lane targets Minecraft 26.2, and it
renders through Adventure. The Null has no menus.

## World generation regression lock

`verifyWorldgenGolden` (part of `check`) hashes generated caves, lichen,
caverns and chamber geometry for four seeds. Refactors must keep all 21
digests identical.
