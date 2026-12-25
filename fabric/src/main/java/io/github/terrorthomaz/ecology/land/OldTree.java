package io.github.terrorthomaz.ecology.land;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** A grown tree: all logs of one kind that touch each other. */
final class OldTree {
    /** Nothing that belongs to a tree is farther from its foot than this. */
    static final int REACH = 14;
    private static final int WIDEST = 7;
    private static final int TALLEST = 24;
    /** Anything larger is several trees grown together, or something a player has built. */
    private static final int MOST_LOGS = 64;
    /** Minecraft's leaves live up to this many steps from a log. */
    private static final int LEAF_DISTANCE = 6;

    private final ServerLevel level;
    private final BlockPos foot;
    private final Set<BlockPos> logs;

    private OldTree(ServerLevel level, BlockPos foot, Set<BlockPos> logs) {
        this.level = level;
        this.foot = foot;
        this.logs = logs;
    }

    /** The tree that stands here, or null when there is none or when it is too large to be a single one. */
    static OldTree at(ServerLevel level, BlockPos foot) {
        BlockState trunk = level.getBlockState(foot);
        if (!trunk.is(BlockTags.OVERWORLD_NATURAL_LOGS)) {
            return null;
        }
        Block kind = trunk.getBlock();
        Set<BlockPos> logs = new LinkedHashSet<>(Set.of(foot));
        Deque<BlockPos> open = new ArrayDeque<>(logs);
        while (!open.isEmpty()) {
            BlockPos here = open.poll();
            for (BlockPos near : BlockPos.betweenClosed(here.offset(-1, -1, -1), here.offset(1, 1, 1))) {
                if (!level.getBlockState(near).is(kind) || !logs.add(near.immutable())) {
                    continue;
                }
                boolean isFar = Math.abs(near.getX() - foot.getX()) > WIDEST || Math.abs(near.getZ() - foot.getZ()) > WIDEST
                        || near.getY() - foot.getY() > TALLEST;
                if (isFar || logs.size() > MOST_LOGS) {
                    return null;
                }
                open.add(near.immutable());
            }
        }
        return new OldTree(level, foot, logs);
    }

    int size() {
        return logs.size();
    }

    private int height() {
        return logs.stream().mapToInt(BlockPos::getY).max().orElseThrow() - foot.getY();
    }

    /** Whether nobody has built near it. A tree with a bees' nest stays too. */
    boolean isWild() {
        int height = height();
        return Nature.isWild(level, foot, Forest.FROM_BUILDINGS, height + 3)
                && BlockPos.betweenClosedStream(foot.offset(-WIDEST, 0, -WIDEST), foot.offset(WIDEST, height + 1, WIDEST))
                        .noneMatch(pos -> level.getBlockState(pos).is(Blocks.BEE_NEST));
    }

    /** Takes away the leaves that are closer to this tree than to any other. */
    void loseLeaves() {
        List<BlockPos> otherLogs = new ArrayList<>();
        List<BlockPos> leaves = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(foot.offset(-REACH, -LEAF_DISTANCE, -REACH),
                foot.offset(REACH, height() + LEAF_DISTANCE, REACH))) {
            BlockState block = level.getBlockState(pos);
            if (block.is(BlockTags.LEAVES)) {
                leaves.add(pos.immutable());
            } else if (block.is(BlockTags.LOGS) && !logs.contains(pos)) {
                otherLogs.add(pos.immutable());
            }
        }
        for (BlockPos leaf : leaves) {
            int own = closest(leaf, logs);
            if (own <= LEAF_DISTANCE && own < closest(leaf, otherLogs)) {
                level.removeBlock(leaf, false);
            }
        }
    }

    private static int closest(BlockPos from, Iterable<BlockPos> places) {
        int closest = Integer.MAX_VALUE;
        for (BlockPos place : places) {
            closest = Math.min(closest, place.distManhattan(from));
        }
        return closest;
    }

    void fall() {
        logs.forEach(log -> level.removeBlock(log, false));
    }
}
