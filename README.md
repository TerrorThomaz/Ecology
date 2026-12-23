# Ecology

A Fabric mod for Minecraft 26.4.1 that aims to make its animals and land feel alive: herds, hunger,
food chains and land that reacts. It is meant for a small server with friends.

The mod is inspired by Klei Wright's video
[How can we make Minecraft feel alive?](https://youtu.be/cBmt2FNP1Ug), which names three problems:

1. mob behavior is too generic
2. there is no real interaction between players and the world
3. there is no interaction between mobs and the world

## Status

The foundation is in place. The mod loads, reads its settings and has a status command, but it does
not change any animals yet. Living herds come next, then the food chain, living land, the server
for friends and new species.

## Layout

| Folder | What it holds |
| --- | --- |
| `core` | The ecology rules in plain Java, without any Minecraft code |
| `fabric/src/main` | The adapter that connects the core to Minecraft; runs where the world runs |
| `fabric/src/client` | Looks and sounds on the player's side |
| `fabric/src/gametest` | Tests that run inside Minecraft |
| `docs/BOIDS.md` | Notes on the herding model |

A Minecraft update should mostly affect `fabric`. The original Rust experiment is on the
`rust-boids` branch.

## Building and testing

You need Java 25. On Arch and CachyOS that is the `jdk25-openjdk` package.

| Command | What it does |
| --- | --- |
| `./gradlew build` | Builds the mod and runs the core and in-game server tests |
| `./gradlew :fabric:runClient` | Opens the game with the mod |
| `./gradlew :fabric:runClientGameTest` | Opens the game, joins a test world and takes a screenshot |

The finished mod is `fabric/build/libs/ecology-fabric-26.4.1-<version>.jar`. It also needs
[Fabric API](https://modrinth.com/mod/fabric-api).

## Settings

The first start creates these files in `config/ecology`. Changes apply after a restart.

- `features.json` switches a whole feature off: `needs`, `herding`, `food_chain` or `living_land`.
- `species/sheep.json`, `cow.json` and `pig.json` switch one animal off.

If a file has a mistake in it, the mod leaves the file alone, uses the defaults and says so in the
log. In the game, `/ecology` shows what is on.
