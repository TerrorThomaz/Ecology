package io.github.terrorthomaz.ecology.villager;

import com.google.common.collect.ImmutableSet;
import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.land.Nature;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.gamerules.GameRules;

/** A job that the ecology adds for villagers, and the block where they do it. */
public final class Job {
    private final Block station;
    private final Component title;
    private final ResourceKey<PoiType> workplace;
    private final ResourceKey<VillagerProfession> profession;

    /** The same name also belongs in the tag of job sites, in the language file and on the textures. */
    public Job(String name, Block station) {
        Identifier id = Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, name);
        this.station = station;
        title = Component.translatable("entity.ecology.villager." + name);
        workplace = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, id);
        profession = ResourceKey.create(Registries.VILLAGER_PROFESSION, id);
    }

    /**
     * The profession always exists, so that players with other settings can still join. When it is switched off the
     * block stays what it is in Minecraft, so nobody gets the job.
     */
    public void register(boolean isOn, SoundEvent sound) {
        Holder<PoiType> place = PoiTypes.register(workplace, Set.of(), 1, 1);
        if (isOn) {
            assign(station, place);
        }
        Registry.register(BuiltInRegistries.VILLAGER_PROFESSION, profession, new VillagerProfession(
                title, type -> type.is(workplace), type -> type.is(workplace),
                ImmutableSet.of(), ImmutableSet.of(), sound, Int2ObjectMaps.emptyMap()));
    }

    /** Makes a block the place where villagers do a certain job. */
    public static void assign(Block block, Holder<PoiType> workplace) {
        block.getStateDefinition().getPossibleStates().forEach(state -> PoiTypes.TYPE_BY_STATE.put(state, workplace));
    }

    public ResourceKey<VillagerProfession> profession() {
        return profession;
    }

    public boolean isDoneBy(Villager villager) {
        return villager.getVillagerData().profession().is(profession);
    }

    /** The station of a villager who should be working now, or null when it has something else to do. */
    public BlockPos stationAtWork(Villager villager) {
        ServerLevel level = (ServerLevel) villager.level();
        if (!isDoneBy(villager) || villager.isTrading() || !villager.getBrain().isActive(Activity.WORK)
                || !level.getGameRules().get(GameRules.MOB_GRIEFING)) {
            return null;
        }
        GlobalPos job = villager.getBrain().getMemory(MemoryModuleType.JOB_SITE).orElse(null);
        boolean isThere = job != null && job.dimension() == level.dimension() && Nature.isReady(level, job.pos())
                && level.getBlockState(job.pos()).is(station);
        return isThere ? job.pos() : null;
    }
}
