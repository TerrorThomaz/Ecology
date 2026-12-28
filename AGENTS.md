# Guide for agents

This is the shared guide for every coding agent that works in this repository. Claude Code reads it through
`CLAUDE.md`, so change this file and leave that one as it is.

The [README](README.md) explains what the mod does, the commands, the settings and the scaling. Read it first.
This file covers what the README doesn't: the rules behind the code, and how to work here.

## What this is

Ecology is a Fabric mod in Java 25 for one exact Minecraft version, set in `gradle.properties`. It gives animals
needs, herds, a food chain and land that reacts. It is made for Thomas and a few friends: at most about four
players, on a server with 8 GB of memory and a slow processor. Everyone can install mods.

The mod comes first and the server later. Don't start on the server, hosting or new species until Thomas asks.

## How the code fits together

| Part | Its job | Start reading at |
| --- | --- | --- |
| `core` | Decides. Plain Java that never imports Minecraft or Fabric | `HerdWorld`, `HerdPlanner`, `Steering`, `GroundMemory` |
| `fabric/src/main` | Tells the core what is there and carries out its decisions | `EcologyMod`, `Herds`, `LivingLand` |
| `fabric/src/client` | Looks and sounds only; nearly empty now | `EcologyClient` |
| `fabric/src/gametest` | In-game tests and benchmarks | `HerdGameTest`, `LandGameTest`, `HerdBenchmark` |

How one decision travels:

1. `Herds` reports positions to the `HerdWorld` of that dimension.
2. `HerdScheduler` gives animals a turn, within one time budget for the whole server.
3. `HerdPlanner` picks what the herd does. It asks about the terrain through the `Land` interface, which
   `LevelLand` answers with real blocks.
4. `Steering`, or `Fear` when there is danger, turns that into an `Order` for one animal.
5. `HerdGoal` and the other goals carry out the order in the game.

New behavior usually means a rule in `core` with a unit test, then a thin piece in `fabric` with an in-game test.

`docs/BOIDS.md` explains the herding model. Its code names and iteration plan come from the old Rust experiment,
so take the current behavior from the code. That experiment lives on the `rust-boids` branch; leave it there.

## Rules that must hold

**Design decisions by Thomas**
- The rules stay in Java. A slow part moves to Rust only when a measurement shows it is needed.
- Kept sheep, cows and pigs get no exemption. With a name tag, leash, saddle or fence they still get hungry and
  thirsty, and wolves can hunt the ones they can reach.
- One animal can influence its herd. A very thirsty animal sets off alone and softly pulls the others along.
- More animals in one place and players spread over more places are different loads. Design for both and
  measure them separately.

**Speed**
- All herds share 5 ms per tick. Work that the game does for our orders, such as finding a path, is charged to
  that budget with `Herds.charge`.
- Terrain searches are slow, so ask once per herd and never once per animal. Bound every search.
- One turn does one search at most, because the budget is only checked between turns. A plan that may need more adds
  the rest to `Choices`, and goes on in the next tick.
- Only read land that is loaded. Check with the `isReady` helpers, because reading a block in an unfinished chunk
  stops the whole server.

**Players' worlds**
- Use only Minecraft's own blocks, so that a world stays whole without the mod.
- The land only undoes its own changes, and keeps away from anything that looks built. When unsure, treat it as built.
- Respect the `mobGriefing` game rule.
- Saved data (needs, populations, ground memory) must still load after an update. Give new saved fields a default.

**Switches**
- Every feature can be turned off by itself in `Feature`, and every species in `Species`. The game must still work
  with it off. A mistake in a settings file must never crash the server or overwrite the file.

## Building and testing

Gradle itself must run on Java 25. If it says it "requires at least JVM runtime version 25", set `JAVA_HOME`.

| When | Command |
| --- | --- |
| While working on `core` | `./gradlew :core:test --tests '*HuntingTest'` |
| While working on `fabric` | `./gradlew :fabric:runGameTest` |
| Before every pull request | `./gradlew build`, which includes both |
| After changing how animals look or move on screen | `./gradlew :fabric:runClientGameTest` |
| After changing herds, needs, water or wolves | the `soak` benchmark, in more than one world: `-PbenchmarkSeed=13` |
| After changing something that runs often | the default benchmark, before and after |

- `Meadow` is a pretend world for core tests. Use it before reaching for a real server.
- In-game tests share one world. Keep the padding that `HerdGameTest` uses, or animals of two tests form one herd.
- A new test class or benchmark must be listed in `fabric/src/gametest/resources/fabric.mod.json`, or it never runs.
- Benchmarks of different modes can run side by side only with their own `-PbenchmarkDir`.
- To look up Minecraft's code, run `./gradlew :fabric:genSources`. Don't guess names from older versions.

## How to work

- **Understand before changing.** Read the rule, its test and its caller. Fix the cause and not the symptom.
- **Stay on the task.** One pull request does one thing. Report other problems you find instead of fixing them along
  the way.
- **Fix what is broken before adding to it.** Known problems in a feature go before the next feature.
- **Be honest about evidence.** Say what you ran, in how many worlds, and what you didn't test. Never call something
  working because it compiles. One simulated run proves little, because runs differ a lot.
- **Don't cheat a test.** Never delete, skip or loosen one to get a green build. If a test depends on luck, remove
  the luck.
- **Measure before optimizing,** and give the numbers from before and after.
- **Decide small things, ask about big ones.** Choose what is easy to undo, and say what you chose. Ask Thomas before
  changing what the game is about, breaking existing worlds, adding a dependency or updating Minecraft.
- **Say whose idea it was.** If a pull request holds a design choice that Thomas hasn't confirmed, say so there and
  give it a switch where that makes sense.
- **Respect others' work.** Check for open pull requests on the same files. Better Ecology (MIT) code may be reused
  with credit. Check the license of any other mod first, and never copy from one that reserves all rights.

## Code style

- Match the code around you: four spaces, `final` classes, records for plain data, no wildcard imports.
- Name things after what they are in nature, such as `Herd`, `Needs` and `wayOut`.
- Comments are short, plain sentences that give the reason. Don't repeat the code.
- Keep classes package-private unless another package needs them.
- Prefer Fabric events and goals. Use a mixin or the access widener only when nothing else works, and say why.
- The build shows compiler warnings. Don't add new ones.

## Branches and pull requests

- Work on a branch and open a pull request to `master`. Never push to `master`. Thomas merges.
- Commit titles say what changes, in plain words: "Let herds wear trails, and let grass and trees grow back".
- Write the pull request for a player: what changes in the game, how each species behaves, what was tested, and the
  known limits.
- When behavior changes, update the README and raise `version` in `gradle.properties` in the same pull request.
  Documentation and test changes need no new version.
- Never commit build output, worlds, credentials or settings of your own machine.

## Keeping this guide useful

Update it in the pull request that makes a line untrue. Add a rule only when an agent could not learn it from the
code or the README, and remove rules that no longer help.
