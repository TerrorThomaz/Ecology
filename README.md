# Ecology

A Fabric mod for Minecraft 26.4.1 that aims to make its animals and land feel alive: herds, hunger,
food chains and land that reacts. It is meant for a small server with friends.

The mod is inspired by Klei Wright's video
[How can we make Minecraft feel alive?](https://youtu.be/cBmt2FNP1Ug), which names three problems:

1. mob behavior is too generic
2. there is no real interaction between players and the world
3. there is no interaction between mobs and the world

## Status

Sheep, cows and pigs live in herds: they get hungry, thirsty and tired, and the herd eats, drinks,
rests and moves on together. One that gets too hungry or thirsty sets off by itself, and the others feel
a soft pull to follow. Cows stand in wide, loose herds. Pigs stay in small, close families and
dig for roots. Wild wolves live in packs and hunt when they are hungry. One frightened animal alarms its
herd: sheep bunch up and run, cows guard their calves, and pigs scatter or bite. Animals with a name
tag, a leash or a saddle are prey too. Animals behind a fence are safe for as long as wolves cannot get in.

Well-fed wild animals have young when there is room, and hunger and thirst can kill them. The mod counts the
wild animals per region of 256 by 256 blocks. A full region has fewer young, and wolves only have pups where
there is enough prey. A region where nobody has been for a day or more catches up when someone returns:
young may have been born and wolves may have gone, but sheep, cows and pigs never disappear.
Thirsty herds head for water that other animals have found, or for the nearest river or sea on the map.

Animals that you keep get hungry and thirsty too, also when they have a name tag, a leash or a saddle. Feed
them by hand with what they like, and use a water bucket on them to let them drink.
An animal tied to a fence grazes and drinks where its leash reaches. Tamed wolves need meat and water as well: they
also eat what they catch, drink when there is water next to them, and whine when they need something. A field of 10 by 10 blocks of grass with one block of water kept
eight sheep, cows or pigs healthy in a test of six in-game days. Without water they die within two days.
Kept animals only have young when a player feeds them, and they do not count as wildlife.

A killed cow does not drop its leather and meat. It stays on the ground, lying on its side, and a player harvests it by holding
the use button on it. A skinning knife takes the leather and a butcher blade takes the meat, in any order. With one in each hand
you can do both in one go. A cow gives 3 or 4 leather and 3 or 4 beef, which takes four to five seconds. Looting on the weapon that
killed it can add more, and a burning cow gives steak. The corpse disappears when it is empty, and rots away after one in-game
day. Calves leave nothing, as before. Every dead cow leaves a corpse, whatever killed it, so a machine that kills cows no
longer collects anything by itself.

| Tool | Recipe |
| --- | --- |
| Skinning knife | One iron ingot above a stick |
| Butcher blade | Two iron ingots next to each other, with a stick below one of them |

Both last for 250 pieces, can be repaired with iron on an anvil, and take Unbreaking and Mending. They are new items, so
everyone who joins needs the mod, and they disappear from a world that is opened without it.

The land reacts to the animals. Routes that herds use often wear down to bare trails, later herds stay on a trail
they meet, and an unused one grows over again after six to nine in-game days. Grazed ground gets its grass back after two
days of rest, and dung makes new grass sprout. Grown trees drop a seed now and then, up to four a day per region of 256 by
256 blocks, and sheep and cows eat the young trees they come across. A tree
that sprouted this way dies after 20 to 40 days: it loses its leaves, the bare trunk stands for three days, and then there is
room for grass. Trees that were already in the world, and trees that players plant, never die, and neither does a wild one that
a player has built next to, cut or added to. Trails and young trees keep away from anything
that players or villagers have built, and only Minecraft's own blocks are used, so a world stays whole without the mod.
Turning `mobGriefing` off also stops animals from making trails and eating young trees.
The server for friends comes next, and then new species.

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
| `./gradlew :fabric:runClientGameTest` | Opens the game, joins a test world and takes screenshots |
| `./gradlew :fabric:runBenchmark` | Measures crowded and spread-out herds on a real server |
| `./gradlew :fabric:runBenchmark -Pbenchmark=soak` | Follows sheep, cows, pigs and a wolf pack for three in-game days in a natural world; add `-PbenchmarkDays=6` for longer |
| `./gradlew :fabric:runBenchmark -Pbenchmark=farms` | Leaves hungry wolves outside different kinds of farms |
| `./gradlew :fabric:runBenchmark -Pbenchmark=pens` | Shows how many animals a fenced field can feed |

The finished mod is `fabric/build/libs/ecology-fabric-26.4.1-<version>.jar`. It also needs
[Fabric API](https://modrinth.com/mod/fabric-api).

## Settings

The first start creates these files in `config/ecology`. Changes apply after a restart.

- `features.json` switches a whole feature off: `needs`, `herding`, `food_chain`, `populations`, `pet_needs`
  (hungry tamed wolves), `living_land`, `tree_death` (only old trees dying) or `harvesting` (cows leaving a corpse, and the recipes of the two tools).
  With `living_land` off, trails that are already there stay as they are. With `harvesting` off, cows drop their leather
  and meat as in unmodded Minecraft, and corpses that are still there disappear with what is in them.
- `species/sheep.json`, `cow.json`, `pig.json` and `wolf.json` switch one animal off. With `wolf.json` off, wild wolves
  behave as in unmodded Minecraft.

If a file has a mistake in it, the mod leaves the file alone, uses the defaults and says so in the
log. In the game, `/ecology` shows what is on, how many animals and herds there are, how many
wild animals live in your region, and how much
time the ecology takes per tick. `/ecology watch` keeps showing the needs of the animal you look at
and what its herd is doing.

## Scaling

All herds on the server share one budget of 5 ms per tick. Areas of 128 by 128 blocks take turns, so a
crowded farm thinks less often without slowing the animals near another player. Animals far from
players also think less often. A herd that has trouble finding a way looks for it a little each tick.
