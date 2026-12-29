package io.github.terrorthomaz.ecology.mining;

import io.github.terrorthomaz.ecology.core.mining.Mine;
import io.github.terrorthomaz.ecology.core.mining.Rock.Kind;
import io.github.terrorthomaz.ecology.core.mining.Skill;
import io.github.terrorthomaz.ecology.core.mining.Stock;
import io.github.terrorthomaz.ecology.core.mining.Task;
import io.github.terrorthomaz.ecology.land.Nature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;

/** A miner at work: walks to the end of a tunnel and digs. At other times it lives like any villager. */
final class MineGoal extends Goal {
    private static final float WALK_SPEED = 0.5F;
    private static final int BETWEEN_LOOKS = 20;
    /** A mine that is dug out is only looked at again once in a while. */
    private static final int BETWEEN_ROUNDS = 1200;
    /** Enough to cross the largest mine. */
    private static final int LONGEST_WALK = 600;
    /** Standing in one place this long on the way means that there is no way. */
    private static final int LONGEST_WAIT = 100;
    private static final int BETWEEN_HITS = 6;
    private static final int CRACKS = 10;

    private final Villager villager;
    private final Miners miners;
    private BlockPos station;
    private Mine mine;
    private Task task;
    private long nextLook;
    private int walked;
    private int waited;
    private BlockPos lastPlace;
    private int dug;

    MineGoal(Villager villager, Miners miners) {
        this.villager = villager;
        this.miners = miners;
    }

    @Override
    public boolean canUse() {
        if (level().getGameTime() < nextLook || !isWorkTime()) {
            return false;
        }
        findTask();
        return task != null;
    }

    @Override
    public boolean canContinueToUse() {
        return task != null && isWorkTime();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    private ServerLevel level() {
        return (ServerLevel) villager.level();
    }

    private boolean isWorkTime() {
        if (!Miners.isMiner(villager) || villager.isTrading() || !villager.getBrain().isActive(Activity.WORK)
                || !level().getGameRules().get(GameRules.MOB_GRIEFING)) {
            return false;
        }
        GlobalPos job = villager.getBrain().getMemory(MemoryModuleType.JOB_SITE).orElse(null);
        if (job == null || job.dimension() != level().dimension() || !Nature.isReady(level(), job.pos())
                || !level().getBlockState(job.pos()).is(Miners.STATION)) {
            return false;
        }
        if (!job.pos().equals(station)) {
            station = job.pos();
            mine = new Mine(station.getX(), station.getY(), station.getZ());
            task = null;
        }
        return true;
    }

    private void findTask() {
        long started = System.nanoTime();
        if (mine.isFinished()) {
            mine.lookAgain();
        }
        task = mine.next(new LevelRock(level()), Miners.stock(villager));
        walked = 0;
        waited = 0;
        dug = 0;
        if (task == null) {
            nextLook = level().getGameTime() + (mine.isFinished() ? BETWEEN_ROUNDS : BETWEEN_LOOKS);
        }
        miners.charge(System.nanoTime() - started);
    }

    @Override
    public void start() {
        villager.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        villager.setDropChance(EquipmentSlot.MAINHAND, 0);
    }

    @Override
    public void stop() {
        if (task != null) {
            level().destroyBlockProgress(villager.getId(), target(), -1);
        }
        task = null;
        villager.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
    }

    private BlockPos target() {
        return new BlockPos(task.x(), task.y(), task.z());
    }

    @Override
    public void tick() {
        // Minecraft asks only every other tick whether to go on, but calls this every tick.
        if (task == null) {
            return;
        }
        BlockPos stand = new BlockPos(task.standX(), station.getY(), task.standZ());
        if (!villager.blockPosition().equals(stand)) {
            walkTo(stand);
            return;
        }
        // Otherwise the villager would stroll off to its workstation between two hits.
        villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        villager.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(target()));
        if (task.work() == Task.Work.LIGHT) {
            light();
        } else {
            dig();
        }
    }

    /** The villager's own brain does the walking, so that it opens doors and flees like any other. */
    private void walkTo(BlockPos stand) {
        Brain<Villager> brain = villager.getBrain();
        waited = villager.blockPosition().equals(lastPlace) ? waited + 1 : 0;
        lastPlace = villager.blockPosition();
        if (++walked > LONGEST_WALK || waited > LONGEST_WAIT) {
            // Without this the villager would give up its job after a while.
            brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
            level().destroyBlockProgress(villager.getId(), target(), -1);
            mine.cannotReach(task);
            task = null;
            nextLook = level().getGameTime() + BETWEEN_LOOKS;
            return;
        }
        boolean isOnTheWay = brain.getMemory(MemoryModuleType.WALK_TARGET)
                .filter(walk -> walk.getTarget().currentBlockPosition().equals(stand)).isPresent();
        if (!isOnTheWay) {
            brain.setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(stand, WALK_SPEED, 0));
        }
    }

    private void light() {
        BlockState torch = Blocks.TORCH.defaultBlockState();
        if (level().getBlockState(target()).isAir() && torch.canSurvive(level(), target())) {
            level().setBlockAndUpdate(target(), torch);
        } else {
            // Something else lies there, such as a rail.
            mine.skip();
        }
        findTask();
    }

    private void dig() {
        BlockPos target = target();
        BlockState block = level().getBlockState(target);
        int needed = Skill.digTicks(villager.getVillagerData().level());
        if (++dug < needed) {
            if (dug % BETWEEN_HITS == 0) {
                BlockSoundSet sound = block.getSounds(level());
                sound.hitSound().ifPresent(hit -> level().playSound(null, target, hit.value(), SoundSource.NEUTRAL,
                        (sound.volume() + 1) / 8, sound.pitch() / 2));
                level().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, block),
                        target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0);
            }
            level().destroyBlockProgress(villager.getId(), target, dug * CRACKS / needed);
            return;
        }
        level().destroyBlockProgress(villager.getId(), target, -1);
        // Someone may have built or flooded something here in the meantime.
        LevelRock rock = new LevelRock(level());
        Kind kind = rock.at(target.getX(), target.getY(), target.getZ());
        if ((kind == Kind.ROCK || kind == Kind.ORE) && rock.isSafe(target.getX(), target.getY(), target.getZ())) {
            Stock stock = Miners.stock(villager);
            if (stock.wants(rock.gives(target.getX(), target.getY(), target.getZ()), target.getX(), target.getY(), target.getZ())) {
                Block.getDrops(block, level(), target, null, villager, villager.getMainHandItem())
                        .forEach(drop -> stock.add(BuiltInRegistries.ITEM.getKey(drop.getItem()).toString(), drop.getCount()));
            }
            level().destroyBlock(target, false, villager);
            miners.updateOffers(villager);
        }
        findTask();
    }
}
