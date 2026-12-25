package io.github.terrorthomaz.ecology.herd;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.herd.KnownWaters;
import io.github.terrorthomaz.ecology.core.herd.Populations;
import io.github.terrorthomaz.ecology.core.herd.Populations.SavedRegion;
import io.github.terrorthomaz.ecology.core.herd.Spot;
import java.util.List;
import java.util.SplittableRandom;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Saves the population counts and the known drinking places of one dimension with the world. */
final class SavedPopulations extends SavedData {
    private static final Codec<SavedRegion> REGION = RecordCodecBuilder.create(region -> region.group(
            Codec.INT.fieldOf("x").forGetter(SavedRegion::x),
            Codec.INT.fieldOf("z").forGetter(SavedRegion::z),
            Codec.LONG.fieldOf("active_at").forGetter(SavedRegion::activeAt),
            Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("counts").forGetter(SavedRegion::counts),
            Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("owed").forGetter(SavedRegion::owed)
    ).apply(region, SavedRegion::new));
    private static final Codec<Spot> SPOT = RecordCodecBuilder.create(spot -> spot.group(
            Codec.DOUBLE.fieldOf("x").forGetter(Spot::x),
            Codec.DOUBLE.fieldOf("y").forGetter(Spot::y),
            Codec.DOUBLE.fieldOf("z").forGetter(Spot::z)
    ).apply(spot, Spot::new));
    private static final Codec<SavedPopulations> CODEC = RecordCodecBuilder.create(saved -> saved.group(
            REGION.listOf().fieldOf("regions").forGetter(data -> data.populations.save()),
            SPOT.listOf().optionalFieldOf("waters", List.of()).forGetter(data -> data.waters.all())
    ).apply(saved, SavedPopulations::new));
    private static final SavedDataType<SavedPopulations> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, "populations"),
            () -> new SavedPopulations(List.of(), List.of()), CODEC, null);

    private final Populations populations;

    private final KnownWaters waters;

    private SavedPopulations(List<SavedRegion> regions, List<Spot> places) {
        waters = new KnownWaters(places);
        populations = new Populations(regions, new SplittableRandom());
    }

    static SavedPopulations of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    Populations populations() {
        return populations;
    }

    KnownWaters waters() {
        return waters;
    }
}
