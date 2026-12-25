package io.github.terrorthomaz.ecology.herd;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.herd.Populations;
import io.github.terrorthomaz.ecology.core.herd.Populations.SavedRegion;
import java.util.List;
import java.util.SplittableRandom;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Saves the population counts of one dimension with the world. */
final class SavedPopulations extends SavedData {
    private static final Codec<SavedRegion> REGION = RecordCodecBuilder.create(region -> region.group(
            Codec.INT.fieldOf("x").forGetter(SavedRegion::x),
            Codec.INT.fieldOf("z").forGetter(SavedRegion::z),
            Codec.LONG.fieldOf("active_at").forGetter(SavedRegion::activeAt),
            Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("counts").forGetter(SavedRegion::counts),
            Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("owed").forGetter(SavedRegion::owed)
    ).apply(region, SavedRegion::new));
    private static final Codec<SavedPopulations> CODEC = REGION.listOf().fieldOf("regions").codec()
            .xmap(SavedPopulations::new, saved -> saved.populations.save());
    private static final SavedDataType<SavedPopulations> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, "populations"),
            () -> new SavedPopulations(List.of()), CODEC, null);

    private final Populations populations;

    private SavedPopulations(List<SavedRegion> regions) {
        populations = new Populations(regions, new SplittableRandom());
    }

    static SavedPopulations of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    Populations populations() {
        return populations;
    }
}
