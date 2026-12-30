package io.github.terrorthomaz.ecology.mining;

import io.github.terrorthomaz.ecology.core.mining.Mine;
import io.github.terrorthomaz.ecology.core.mining.Rock.Kind;
import io.github.terrorthomaz.ecology.core.mining.Skill;
import io.github.terrorthomaz.ecology.core.mining.Stock;
import io.github.terrorthomaz.ecology.core.mining.Task;
import io.github.terrorthomaz.ecology.villager.Walk;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;

/** A miner at work: walks to the end of a tunnel and digs. At other times it lives like any villager. */
final class MineGoal extends Goal {
    private static final int BETWEEN_LOOKS = 20;
    /** A mine that is dug out is only looked at again once in a while. */
    private static final int BETWEEN_ROUNDS = 1200;
    private static final int BETWEEN_HITS = 6;
    private static final int CRACKS = 10;

    private final Villager villager;
    private final Miners miners;
    private final Walk walk;
    private BlockPos station;
    private Mine mine;
    private Task task;
    private long nextLook;
    private int dug;

    MineGoal(Villager villager, Miners miners) {
        this.villager = villager;
        this.miners = miners;
        walk = new Walk(villager);
        setFlags(EnumSet.of(Flag.MOVE));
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
        BlockPos job = Miners.JOB.stationAtWork(villager);
        if (job == null) {
            return false;
        }
        if (!job.equals(station)) {
            station = job;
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
        walk.begin();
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
        walk.stop();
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
        walk.standAndLookAt(target());
        if (task.work() == Task.Work.LIGHT) {
            light();
        } else {
            dig();
        }
    }

    private void walkTo(BlockPos stand) {
        if (!walk.goOn(stand)) {
            level().destroyBlockProgress(villager.getId(), target(), -1);
            mine.cannotReach(task);
            task = null;
            nextLook = level().getGameTime() + BETWEEN_LOOKS;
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
