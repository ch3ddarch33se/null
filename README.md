# The Null

An experimental Minecraft Fabric mod adding The Null, a dark underground region
beneath an original temporary Sift-inspired world, focused on exploration,
progression, and environmental mechanics.

## Current Version

v0.0.5 — Rules and robustness release

Currently being developed for Minecraft Java Edition 26.3 using Fabric.

## Status

Very early development. Expect major changes, bugs, broken worlds, and
unfinished content.

## Building

With Java 25 installed, run `./gradlew build`. The playable JAR is
`build/libs/The-Null-0.0.5.jar`; install with Minecraft 26.3, Fabric Loader
0.19.5 and Fabric API 0.161.0+26.3.

Create a **new world**. Both regions share `thenull:sift`. Operator commands:
`/null enter`, `/null surface`, `/null leave`. Existing `sift:sift` saves are not
migrated. Original 0.0.2 source is preserved under `comparison/` for reference.

See [architecture](docs/ARCHITECTURE.md) and
[development commands](docs/DEVELOPMENT.md). The upper environment uses original
terrain/biome data and vanilla placeholder blocks; artistic assets remain unfinished.

## The lower Null

Below the bedrock separator the world fights back:

- Mined native terrain flickers back after a minute. Ores return as stone.
- Anything foreign corrodes after 90 seconds, however it got there: placed,
  pushed by pistons, poured, grown or fallen.
- Native blocks you bring or place expire after an hour.
- The central chamber's crying-obsidian portal takes you home. If it is
  broken, it reforms after five minutes, or at once when someone arrives
  from the Overworld.
- You can't set a spawn point down there, and dying costs all your experience.

0.0.5 reworks these rules so they can't be bypassed, makes returns land
safely, culls rendering across the separator, and restyles all messages to
match the shared library's message style. Generated terrain is unchanged
(locked by `verifyWorldgenGolden`). Timer data from 0.0.4 worlds is not
carried over.

## License

The source code for The Null is licensed under the Apache License 2.0.

Original textures, models, artwork, sounds, lore, and other creative assets
are licensed under the Creative Commons Attribution 4.0 International
License (CC BY 4.0).

When redistributing or adapting The Null or its original assets, please credit:

Original project created by Tianran Yu (@ch3ddarch33se).
