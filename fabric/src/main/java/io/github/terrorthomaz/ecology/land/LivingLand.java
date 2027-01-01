package io.github.terrorthomaz.ecology.land;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.land.GroundMemory;
import io.github.terrorthomaz.ecology.core.land.GroundMemory.Change;
import io.github.terrorthomaz.ecology.core.land.GroundMemory.Due;
import io.github.terrorthomaz.ecology.core.land.GroundMemory.Saved;
import io.github.terrorthomaz.ecology.core.land.GroundMemory.Step;
import io.github.terrorthomaz.ecology.core.land.RegionBudget;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * Lets animals change the land, and the land recover. It only uses Minecraft's own blocks, so a world stays
 * whole without the mod, and it only undoes what it did itself.
 */
public final class LivingLand {
    private static final Codec<Saved> SAVED = RecordCodecBuilder.create(saved -> saved.group(
            Codec.INT.fieldOf("column").forGetter(Saved::column),
            Codec.INT.fieldOf("y").forGetter(Saved::y),
            Codec.STRING.fieldOf("kind").forGetter(Saved::kind),
            Codec.FLOAT.fieldOf("wear").forGetter(Saved::wear),
            Codec.LONG.fieldOf("at").forGetter(Saved::at),
            Codec.INT.optionalFieldOf("logs", 0).forGetter(Saved::logs)
    ).apply(saved, Saved::new));
    private static final AttachmentType<GroundMemory> GROUND = AttachmentRegistry.createPersistent(
            Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, "ground"),
            SAVED.listOf().xmap(GroundMemory::new, GroundMemory::save));

    private static final int BETWEEN_SEEDS = 40;
    /** Looking for buildings around a young tree is slow, so with few chunks each one still waits this long. */
    private static final int BETWEEN_VISITS = 200;
    private static final int TREES_PER_DAY = 4;
    /** A few more than are planted, so that a forest can catch up after a long absence. */
    private static final int DEATHS_PER_DAY = 6;
    private static final int TRAIL_BLOCKS_PER_DAY = 150;
    private static final int MEALS_PER_DUNG = 6;
    /** Trees do not vanish in front of someone. */
    private static final double OUT_OF_SIGHT = 32;
    /** Trails stop this far from anything a player built. */
    private static final int TRAIL_DISTANCE = 4;

    private final boolean treesDie;
    private final Forest forest = new Forest(TREES_PER_DAY);
    private final Map<ServerLevel, LevelGround> levels = new HashMap<>();

    /** The chunks with something to remember take turns. */
    private static final class LevelGround {
        private final Deque<LevelChunk> chunks = new ArrayDeque<>();
        private final RegionBudget deaths = new RegionBudget(DEATHS_PER_DAY);
        private final RegionBudget trails = new RegionBudget(TRAIL_BLOCKS_PER_DAY);
    }

    public LivingLand(boolean treesDie) {
        this.treesDie = treesDie;
    }

    public void register() {
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, isNew) -> {
            if (chunk.hasAttached(GROUND)) {
                ground(level).chunks.add(chunk);
            }
        });
        ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            if (chunk.hasAttached(GROUND)) {
                ground(level).chunks.remove(chunk);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> levels.clear());
    }

    private LevelGround ground(ServerLevel level) {
        return levels.computeIfAbsent(level, key -> new LevelGround());
    }

    /** What animals and trees are changing in the loaded part of a dimension. */
    public record Summary(int trails, int seedlings, int trees) {
    }

    public Summary summary(ServerLevel level) {
        List<GroundMemory> loaded = ground(level).chunks.stream().map(chunk -> chunk.getAttached(GROUND)).toList();
        return new Summary(loaded.stream().mapToInt(GroundMemory::trails).sum(),
                loaded.stream().mapToInt(GroundMemory::seedlings).sum(),
                loaded.stream().mapToInt(GroundMemory::trees).sum());
    }

    /** What is remembered about the chunk of this block. Only for loaded land. */
    private GroundMemory memory(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = level.getChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        GroundMemory memory = chunk.getAttached(GROUND);
        if (memory == null) {
            memory = new GroundMemory(List.of());
            chunk.setAttached(GROUND, memory);
            ground(level).chunks.add(chunk);
        }
        chunk.markUnsaved();
        return memory;
    }

    /** At most one chunk per tick gets to recover, and once in a while a tree drops a seed. */
    public void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (level.dimension() == Level.OVERWORLD && now % BETWEEN_SEEDS == 0) {
            for (ServerPlayer player : level.players()) {
                remember(level, forest.spread(level, player, now), now);
            }
        }
        Deque<LevelChunk> chunks = ground(level).chunks;
        if (chunks.isEmpty() || now % Math.max(1, BETWEEN_VISITS / chunks.size()) != 0) {
            return;
        }
        LevelChunk chunk = chunks.poll();
        chunks.add(chunk);
        recover(level, chunk, now);
    }

    /** Lets the tree whose crown covers this column drop one seed, and says whether it took root. */
    public boolean seed(ServerLevel level, BlockPos under) {
        BlockPos young = forest.seed(level, under, level.getGameTime());
        remember(level, young, level.getGameTime());
        return young != null;
    }

    private void remember(ServerLevel level, BlockPos young, long now) {
        if (young != null) {
            memory(level, young).planted(young.getX(), young.getY(), young.getZ(), now);
        }
    }

    /** Lets the chunk of this block catch up with a certain moment. */
    public void recoverAt(ServerLevel level, BlockPos pos, long now) {
        LevelChunk chunk = level.getChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        if (chunk.hasAttached(GROUND)) {
            recover(level, chunk, now);
        }
    }

    /** Lets everything in one chunk happen that is due. */
    private void recover(ServerLevel level, LevelChunk chunk, long now) {
        // At the edge of the loaded land nobody can tell whether the next block is wild. What is due can wait.
        if (!Nature.isReady(level, chunk.getPos().getMiddleBlockPosition(0), 9)) {
            return;
        }
        GroundMemory memory = chunk.getAttached(GROUND);
        List<Due> due = memory.recover(chunk.getPos().x(), chunk.getPos().z(), now);
        for (Due change : due) {
            BlockPos pos = new BlockPos(change.x(), change.y(), change.z());
            switch (change.change()) {
                case TRAIL_REGROWS -> growGrass(level, pos, level.getBlockState(pos).is(Blocks.COARSE_DIRT));
                case GRASS_REGROWS -> growGrass(level, pos, level.getBlockState(pos).is(Blocks.DIRT));
                case PLANT_SPROUTS -> sprout(level, pos);
                case SEEDLING_STANDS -> checkSeedling(level, pos, memory);
                case TREE_IS_OLD, TRUNK_FALLS -> age(level, pos, memory, change.change() == Change.TRUNK_FALLS, now);
            }
        }
        if (!due.isEmpty()) {
            chunk.markUnsaved();
        }
        if (memory.isEmpty()) {
            chunk.removeAttached(GROUND);
            ground(level).chunks.remove(chunk);
        }
    }

    /** Grass comes back, unless someone has built or dug here since. */
    private static void growGrass(ServerLevel level, BlockPos ground, boolean isUntouched) {
        BlockState above = level.getBlockState(ground.above());
        if (isUntouched && (above.isAir() || isLowPlant(above)) && Nature.isWild(level, ground, 1, 2)) {
            level.setBlockAndUpdate(ground, Blocks.GRASS_BLOCK.defaultBlockState());
        }
    }

    private static void sprout(ServerLevel level, BlockPos ground) {
        if (!level.getBlockState(ground.above()).isAir() || !Nature.isWild(level, ground, 1, 2)) {
            return;
        }
        BlockState soil = level.getBlockState(ground);
        if (soil.is(Blocks.DIRT)) {
            level.setBlockAndUpdate(ground, Blocks.GRASS_BLOCK.defaultBlockState());
        } else if (soil.is(Blocks.GRASS_BLOCK)) {
            level.setBlockAndUpdate(ground.above(), Blocks.SHORT_GRASS.defaultBlockState());
        }
    }

    private static void checkSeedling(ServerLevel level, BlockPos pos, GroundMemory memory) {
        if (!Nature.isReady(level, pos, OldTree.REACH)) {
            return;
        }
        OldTree tree = OldTree.at(level, pos);
        if (tree != null) {
            memory.grown(pos.getX(), pos.getZ(), tree.size());
        } else if (!level.getBlockState(pos).is(BlockTags.SAPLINGS)) {
            memory.forget(pos.getX(), pos.getZ());
        } else if (Nature.isReady(level, pos, Forest.FROM_BUILDINGS)
                && !Nature.isWild(level, pos, Forest.FROM_BUILDINGS, Forest.TREE_HEIGHT)) {
            // Someone has started to build next to it, and the tree would grow into the house.
            level.removeBlock(pos, false);
            memory.forget(pos.getX(), pos.getZ());
        }
    }

    /**
     * An old tree first loses its leaves, and days later the trunk goes too. Only trees that the land planted come
     * here, and one that a player has built around, cut or added to is left alone for good.
     */
    private void age(ServerLevel level, BlockPos pos, GroundMemory memory, boolean trunkFalls, long now) {
        RegionBudget budget = ground(level).deaths;
        boolean isWatched = level.players().stream().anyMatch(
                player -> Math.hypot(player.getX() - pos.getX(), player.getZ() - pos.getZ()) < OUT_OF_SIGHT);
        if (!treesDie || isWatched || !Nature.isReady(level, pos, OldTree.REACH)
                || !trunkFalls && !budget.hasLeft(pos.getX(), pos.getZ(), now)) {
            return;
        }
        OldTree tree = OldTree.at(level, pos);
        if (tree == null || tree.size() != memory.logs(pos.getX(), pos.getZ()) || !tree.isWild()) {
            memory.forget(pos.getX(), pos.getZ());
        } else if (trunkFalls) {
            tree.fall();
            memory.forget(pos.getX(), pos.getZ());
            if (level.getBlockState(pos.below()).is(Blocks.DIRT)) {
                memory.grazed(pos.getX(), pos.getY() - 1, pos.getZ(), now);
            }
        } else {
            tree.loseLeaves();
            memory.died(pos.getX(), pos.getZ(), now);
            budget.use(pos.getX(), pos.getZ());
        }
    }

    /** An animal on a longer trip stepped onto a new block. */
    public void step(Mob mob) {
        ServerLevel level = (ServerLevel) mob.level();
        BlockPos ground = mob.getOnPos();
        if (!mob.onGround() || !level.getGameRules().get(GameRules.MOB_GRIEFING)) {
            return;
        }
        BlockState soil = level.getBlockState(ground);
        if (!soil.is(Blocks.GRASS_BLOCK) && !soil.is(Blocks.DIRT) && !soil.is(Blocks.COARSE_DIRT)) {
            return;
        }
        long now = level.getGameTime();
        GroundMemory memory = memory(level, ground);
        Step result = memory.step(ground.getX(), ground.getY(), ground.getZ(), now);
        if (result == Step.NOTHING) {
            return;
        }
        BlockState plant = level.getBlockState(ground.above());
        boolean flattens = isLowPlant(plant);
        if (result == Step.FLATTEN) {
            if (flattens && Nature.isWild(level, ground, TRAIL_DISTANCE, 4)) {
                level.destroyBlock(ground.above(), false);
            }
            return;
        }
        RegionBudget budget = ground(level).trails;
        boolean canWear = (soil.is(Blocks.GRASS_BLOCK) || soil.is(Blocks.DIRT)) && (flattens || plant.isAir());
        if (!canWear || !budget.hasLeft(ground.getX(), ground.getZ(), now) || !Nature.isWild(level, ground, TRAIL_DISTANCE, 4)) {
            // Start over, so this is not looked at again for every step.
            memory.forget(ground.getX(), ground.getZ());
            return;
        }
        if (flattens) {
            level.destroyBlock(ground.above(), false);
        }
        level.setBlockAndUpdate(ground, Blocks.COARSE_DIRT.defaultBlockState());
        memory.becameTrail(ground.getX(), ground.getZ());
        budget.use(ground.getX(), ground.getZ());
    }

    private static boolean isLowPlant(BlockState block) {
        return block.is(BlockTags.EDIBLE_FOR_SHEEP);
    }

    /** An animal finished a meal: young trees next to it are gone too, and sometimes it leaves dung. */
    public void ate(Mob mob, boolean isGrazer) {
        ServerLevel level = (ServerLevel) mob.level();
        if (!level.getGameRules().get(GameRules.MOB_GRIEFING)) {
            return;
        }
        long now = level.getGameTime();
        BlockPos feet = mob.blockPosition();
        BlockPos ground = feet.below();
        BlockState soil = level.getBlockState(ground);
        if (isGrazer) {
            if (soil.is(Blocks.DIRT)) {
                memory(level, ground).grazed(ground.getX(), ground.getY(), ground.getZ(), now);
            }
            for (BlockPos near : BlockPos.betweenClosed(feet.offset(-1, 0, -1), feet.offset(1, 0, 1))) {
                if (level.getBlockState(near).is(BlockTags.SAPLINGS)
                        && memory(level, near).isSeedling(near.getX(), near.getY(), near.getZ())) {
                    level.destroyBlock(near, false);
                    memory(level, near).forget(near.getX(), near.getZ());
                }
            }
        }
        if (level.getRandom().nextInt(MEALS_PER_DUNG) == 0 && (soil.is(Blocks.GRASS_BLOCK) || soil.is(Blocks.DIRT))) {
            memory(level, ground).fertilised(ground.getX(), ground.getY(), ground.getZ(), now);
        }
    }
}
