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
rests and moves on together. A herd that has eaten well walks 40 to 90 blocks to another field every few minutes, and
not back to the ones it has just left. An animal that gets too hungry or thirsty sets off by itself, and the others feel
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

The land reacts to the animals. Routes that herds use often wear down to bare trails, later herds stay on a trail
they meet, and an unused one grows over again after six to nine in-game days. Grazed ground gets its grass back after two
days of rest, and dung makes new grass sprout. Grown trees drop a seed now and then, up to four a day per region of 256 by
256 blocks, and sheep and cows eat the young trees they come across. A tree
that sprouted this way dies after 20 to 40 days: it loses its leaves, the bare trunk stands for three days, and then there is
room for grass. Trees that were already in the world, and trees that players plant, never die, and neither does a wild one that
a player has built next to, cut or added to. Trails and young trees keep away from anything
that players or villagers have built, and only Minecraft's own blocks are used, so a world stays whole without the mod.
Turning `mobGriefing` off also stops animals from making trails and eating young trees.

A villager without a job who finds a free smithing table becomes a miner, and really digs. The mine lies on the level
of its table: an oval tunnel, four blocks high and at most 48 steps long, that starts on a side of the table where
there is room to stand. By chance it turns, gets wider or opens into a hall, and it bends away from what it cannot
dig. After that the miner starts one on the next open side. It takes ore from the walls, puts down torches and works
in the daytime, a block every three seconds or so. One that has traded more digs faster. It sells for emeralds what it
has dug up, so the height of the table decides what you can buy. The more common something is, the less of it a miner
takes and the sooner it has enough: every diamond, about half of the coal and iron, less than a third of the copper
and a sixth of plain rock such as cobblestone. Ore that it does not want stays where it is, unless it is right in the
way. What is sold is gone until the miner finds more, and a mine that is dug out stays empty, so then the table has to
move. When it doesn't work a miner stays within 16 blocks of its table, on the same level, unless it has a bed or a bell
elsewhere. Miners keep away from water, lava and anything that looks built, and only dig where `mobGriefing` is on. They
can be killed by monsters, above all where a tunnel opens into a cave. Toolsmiths work at an anvil instead of a
smithing table.

A villager without a job who finds a free honeycomb block becomes a beekeeper. In working hours it walks to full
beehives and wild bee nests within 16 blocks of that block, calms the bees with smoke and empties the hive. It sells
three honeycombs for an emerald, and a bottle of honey for an emerald and an empty bottle. It has only what the bees
made: a full hive gives three honeycombs or one portion of honey, and it stops when it has 24 honeycombs and eight
portions. A new beekeeper looks after the four nearest hives, and one more with every level up to eight. Hives that one
beekeeper looks after are left alone by the next. You provide the hives, the bees and the flowers. In a test of three
in-game days a hive was emptied about twice a day, and a redstone farm got a third more out of the same hives.
Beekeepers rest when `mobGriefing` is off.

Miners and beekeepers also sell while you are away. Put a copper chest against the workstation, with emeralds in it, and
glass bottles too if you want honey. The villager walks over in working hours, takes the payment and leaves the goods,
for its normal price. Honey goes first when there are bottles, and otherwise the most special thing that the emeralds
are enough for. It takes nothing when the goods don't fit. You can also pay in an ordinary chest against the workstation,
which is safer when hoppers or copper golems empty the copper chest.

A copper golem can do the walking, so that the villager keeps working. Build one against the workstation, with a carved
pumpkin on a copper block. The copper block becomes the copper chest, and the golem gets the hat of the villager. It
fetches the goods wherever the villager is, up to 48 blocks away. Golems without a hat sort chests as always in
Minecraft, and a golem whose workstation is gone becomes one of them again. Wax a golem with a hat, because one that
turns into a statue loses it.

In a world from before this mod or an older version of it, Minecraft doesn't notice the workstations that were already
there. Break such a smithing table or honeycomb block and place it again, and a villager can get the job.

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
| `./gradlew :fabric:runBenchmark -Pbenchmark=miners` | Shows what miners find at four heights in a natural world, and whether they survive |
| `./gradlew :fabric:runBenchmark -Pbenchmark=beekeepers` | Compares beekeepers with a redstone honey farm |

The finished mod is `fabric/build/libs/ecology-fabric-26.4.1-<version>.jar`. It also needs
[Fabric API](https://modrinth.com/mod/fabric-api).

## Settings

The first start creates these files in `config/ecology`. Changes apply after a restart.

- `features.json` switches a whole feature off: `needs`, `herding`, `food_chain`, `populations`, `pet_needs`
  (hungry tamed wolves), `living_land`, `tree_death` (only old trees dying), `mining`, `beekeeping`
  or `paid_chest` (selling through a copper chest, and golems with a hat). With `living_land` off, trails that are already there stay as they are.
  With `mining` off, the smithing table belongs to the toolsmith again. With `beekeeping` off, a honeycomb block is only a block.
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
