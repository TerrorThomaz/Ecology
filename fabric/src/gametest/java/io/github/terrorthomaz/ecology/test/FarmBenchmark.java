package io.github.terrorthomaz.ecology.test;

import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import io.github.terrorthomaz.ecology.core.herd.Needs;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;

/**
 * Builds farms in a natural world, leaves a hungry wolf pack outside each one and counts what is left:
 * {@code ./gradlew :fabric:runBenchmark -Pbenchmark=farms}.
 */
public final class FarmBenchmark implements ModInitializer {
    private static final int SIZE = 6;
    private static final int SHEEP = 6;
    private static final int WOLVES = 4;
    private static final int TICKS = 4_000;
    private static final int APART = 400;

    private enum Kind {
        FENCE, FENCE_ON_A_SLOPE, WALL, SUNKEN, HEDGE, OPEN_GATE, BARN, OPEN_BARN, NAME_TAGS, NOTHING
    }

    private static final class Farm {
        private final Kind kind;
        private final BlockPos centre;
        private ServerPlayer player;
        private final List<Mob> sheep = new ArrayList<>();
        private final List<Mob> wolves = new ArrayList<>();
        private final Set<Integer> hunted = new HashSet<>();

        private Farm(Kind kind, BlockPos centre) {
            this.kind = kind;
            this.centre = centre;
        }
    }

    private final List<Farm> farms = new ArrayList<>();
    private int waited;
    private int ticks = -1;

    @Override
    public void onInitialize() {
        if ("farms".equals(System.getProperty("ecology.benchmark"))) {
            ServerTickEvents.END_SERVER_TICK.register(this::tick);
        }
    }

    private void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        // One farm per tick, because making new land is slow.
        if (farms.size() < Kind.values().length) {
            server.getGameRules().set(GameRules.SPAWN_MOBS, false, server);
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "time set day");
            Kind kind = Kind.values()[farms.size()];
            BlockPos start = level.getRespawnData().pos().offset(APART * kind.ordinal(), 0, 0);
            Farm farm = new Farm(kind, findGrass(level, start));
            build(level, farm);
            BlockPos centre = farm.centre;
            farm.player = TestPlayer.join(level, "farmer" + kind.ordinal(), centre.getX(), ground(level, centre), centre.getZ());
            farms.add(farm);
            return;
        }
        if (ticks < 0) {
            if (++waited < 200) {
                return;
            }
            farms.forEach(farm -> populate(level, farm));
            server.tickRateManager().requestGameToSprint(TICKS + 1);
            ticks = 0;
            return;
        }
        ticks++;
        if (ticks % 20 == 0) {
            for (Farm farm : farms) {
                for (Mob wolf : farm.wolves) {
                    HerdAnimal animal = EcologyMod.herds().find(wolf);
                    if (animal != null && animal.prey() != null) {
                        farm.hunted.add(animal.prey().id());
                    }
                }
            }
        }
        if (ticks == TICKS) {
            farms.forEach(FarmBenchmark::report);
            server.halt(false);
        }
    }

    private static void report(Farm farm) {
        long alive = farm.sheep.stream().filter(Entity::isAlive).count();
        long unhurt = farm.sheep.stream().filter(sheep -> sheep.isAlive() && sheep.getHealth() >= sheep.getMaxHealth()).count();
        long outside = farm.sheep.stream().filter(sheep -> sheep.isAlive()
                && Math.max(Math.abs(sheep.getX() - farm.centre.getX()), Math.abs(sheep.getZ() - farm.centre.getZ())) > SIZE + 1).count();
        long sheepHunted = farm.sheep.stream().filter(sheep -> farm.hunted.contains(sheep.getId())).count();
        EcologyMod.LOGGER.info("[farms] {}: {} of {} sheep alive, {} unhurt, {} outside, {} hunted", farm.kind, alive, SHEEP,
                unhurt, outside, sheepHunted);
    }

    /** A small piece of grass with land around it, close to the start. */
    private static BlockPos findGrass(ServerLevel level, BlockPos start) {
        for (int i = 0; i < 200; i++) {
            double distance = 16 * Math.sqrt(i);
            BlockPos place = start.offset((int) (distance * Math.cos(i * 2.399963)), 0, (int) (distance * Math.sin(i * 2.399963)));
            int grass = 0;
            for (int dx = -20; dx <= 20; dx += 10) {
                for (int dz = -20; dz <= 20; dz += 10) {
                    grass += HerdBenchmark.isGrass(level, place.getX() + dx, place.getZ() + dz) ? 1 : 0;
                }
            }
            if (grass > 17) {
                return place;
            }
        }
        throw new IllegalStateException("No grass near " + start);
    }

    private static int ground(ServerLevel level, BlockPos column) {
        return (int) HerdBenchmark.ground(level, column.getX(), column.getZ());
    }

    private static void build(ServerLevel level, Farm farm) {
        int floor = ground(level, farm.centre);
        boolean flat = farm.kind != Kind.FENCE_ON_A_SLOPE && farm.kind != Kind.NAME_TAGS && farm.kind != Kind.NOTHING;
        for (int dx = -SIZE - 2; dx <= SIZE + 2 && flat; dx++) {
            for (int dz = -SIZE - 2; dz <= SIZE + 2; dz++) {
                for (int y = floor - 4; y < floor + 12; y++) {
                    Block block = y < floor - 1 ? Blocks.DIRT : y == floor - 1 ? Blocks.GRASS_BLOCK : Blocks.AIR;
                    level.setBlockAndUpdate(new BlockPos(farm.centre.getX() + dx, y, farm.centre.getZ() + dz), block.defaultBlockState());
                }
            }
        }
        Block border = switch (farm.kind) {
            case FENCE, FENCE_ON_A_SLOPE, OPEN_GATE -> Blocks.OAK_FENCE;
            case WALL -> Blocks.COBBLESTONE_WALL;
            case HEDGE -> Blocks.OAK_LEAVES;
            case BARN, OPEN_BARN -> Blocks.OAK_PLANKS;
            default -> null;
        };
        for (int dx = -SIZE; dx <= SIZE; dx++) {
            for (int dz = -SIZE; dz <= SIZE; dz++) {
                BlockPos column = farm.centre.offset(dx, 0, dz);
                BlockPos feet = column.atY(ground(level, column));
                boolean edge = Math.abs(dx) == SIZE || Math.abs(dz) == SIZE;
                if (farm.kind == Kind.SUNKEN && !edge) {
                    level.setBlockAndUpdate(feet.below(), Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(feet.below(2), Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(feet.below(3), Blocks.GRASS_BLOCK.defaultBlockState());
                } else if (edge && border != null) {
                    BlockState state = border.defaultBlockState();
                    if (farm.kind == Kind.HEDGE) {
                        // Like leaves that a player places, which do not decay.
                        state = state.setValue(LeavesBlock.PERSISTENT, true);
                        level.setBlockAndUpdate(feet.above(), state);
                    }
                    level.setBlockAndUpdate(feet, state);
                }
            }
        }
        if (farm.kind == Kind.BARN || farm.kind == Kind.OPEN_BARN) {
            for (int dx = -SIZE; dx <= SIZE; dx++) {
                for (int dz = -SIZE; dz <= SIZE; dz++) {
                    boolean edge = Math.abs(dx) == SIZE || Math.abs(dz) == SIZE;
                    for (int y = floor; y <= floor + 3; y++) {
                        Block block = edge || y == floor + 3 ? Blocks.OAK_PLANKS : Blocks.AIR;
                        level.setBlockAndUpdate(farm.centre.offset(dx, 0, dz).atY(y), block.defaultBlockState());
                    }
                }
            }
            if (farm.kind == Kind.OPEN_BARN) {
                for (int dz = 0; dz < 2; dz++) {
                    level.setBlockAndUpdate(farm.centre.offset(SIZE, 0, dz).atY(floor), Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(farm.centre.offset(SIZE, 0, dz).atY(floor + 1), Blocks.AIR.defaultBlockState());
                }
            }
        }
        if (farm.kind == Kind.OPEN_GATE) {
            BlockPos gate = farm.centre.offset(SIZE, 0, 0).atY(floor);
            level.setBlockAndUpdate(gate, Blocks.OAK_FENCE_GATE.defaultBlockState()
                    .setValue(FenceGateBlock.FACING, Direction.EAST).setValue(FenceGateBlock.OPEN, true));
        }
        // Fences only connect once their neighbours are there.
        for (int dx = -SIZE; dx <= SIZE; dx++) {
            for (int dz = -SIZE; dz <= SIZE; dz++) {
                BlockPos column = farm.centre.offset(dx, 0, dz);
                BlockPos top = column.atY(ground(level, column) - 1);
                level.setBlockAndUpdate(top, Block.updateFromNeighbourShapes(level.getBlockState(top), level, top));
            }
        }
    }

    private static void populate(ServerLevel level, Farm farm) {
        // Other prey would make the result say nothing about the farm.
        level.getEntitiesOfClass(Animal.class, new AABB(farm.centre).inflate(200, 400, 200)).forEach(Entity::discard);
        for (int i = 0; i < SHEEP; i++) {
            Mob sheep = add(level, EntityTypes.SHEEP, farm.centre.offset(i % 3 * 2 - 2, 0, i / 3 * 2 - 1));
            if (farm.kind == Kind.BARN || farm.kind == Kind.OPEN_BARN) {
                // On the floor instead of the roof.
                sheep.setPos(sheep.getX(), sheep.getY() - 4, sheep.getZ());
            }
            if (farm.kind == Kind.NAME_TAGS) {
                sheep.setCustomName(Component.literal("Dolly"));
            }
            farm.sheep.add(sheep);
        }
        for (int i = 0; i < WOLVES; i++) {
            Mob wolf = add(level, EntityTypes.WOLF, farm.centre.offset(SIZE + 12 + i % 2 * 2, 0, i / 2 * 2));
            EcologyMod.herds().setNeeds(wolf, new Needs(0.9F, 0, 0));
            farm.wolves.add(wolf);
        }
    }

    private static Mob add(ServerLevel level, EntityType<? extends Mob> type, BlockPos column) {
        Mob mob = type.create(level, EntitySpawnReason.COMMAND);
        mob.setPos(column.getX() + 0.5, ground(level, column), column.getZ() + 0.5);
        mob.setPersistenceRequired();
        level.addFreshEntity(mob);
        return mob;
    }
}
