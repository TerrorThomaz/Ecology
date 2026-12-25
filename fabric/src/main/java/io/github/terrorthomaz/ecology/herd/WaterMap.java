package io.github.terrorthomaz.ecology.herd;

import io.github.terrorthomaz.ecology.core.herd.Spot;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Util;

/**
 * Asks the world generator where there are rivers, swamps and seas, also where the world is not loaded.
 *
 * <p>With some terrain mods one such question can take a second, so another thread asks them. The answer is
 * there when a herd asks again a little later.
 */
final class WaterMap {
    /** One answer serves every herd in a square of this size. */
    private static final int SQUARE = 128;
    private static final int SAMPLES = 160;
    private static final int FROM = 48;
    private static final int REACH = 640;
    private static final int MOST_PLACES = 8;
    private static final double APART = 64;
    private static final int REMEMBERED = 256;

    private record Square(int x, int z) {
    }

    private final ServerLevel level;
    private final Map<Square, CompletableFuture<List<Spot>>> answers = new LinkedHashMap<>();

    WaterMap(ServerLevel level) {
        this.level = level;
    }

    /** Places that are probably water, or nothing while the answer is not there yet. */
    List<Spot> near(double x, double z) {
        Square square = new Square(Math.floorDiv((int) Math.floor(x), SQUARE), Math.floorDiv((int) Math.floor(z), SQUARE));
        CompletableFuture<List<Spot>> answer = answers.computeIfAbsent(square,
                key -> CompletableFuture.supplyAsync(() -> search(key), Util.backgroundExecutor()).exceptionally(error -> List.of()));
        if (answers.size() > REMEMBERED) {
            answers.remove(answers.keySet().iterator().next());
        }
        return answer.getNow(List.of());
    }

    private List<Spot> search(Square square) {
        double x = (square.x + 0.5) * SQUARE;
        double z = (square.z + 0.5) * SQUARE;
        int height = QuartPos.fromBlock(level.getSeaLevel());
        List<Spot> found = new ArrayList<>();
        for (int i = 0; i < SAMPLES && found.size() < MOST_PLACES; i++) {
            double distance = FROM + (double) (REACH - FROM) * i / SAMPLES;
            double angle = i * LevelLand.GOLDEN_ANGLE;
            Spot spot = new Spot(x + distance * Math.cos(angle), z + distance * Math.sin(angle));
            boolean isNew = found.stream().noneMatch(other -> other.distanceTo(spot.x(), spot.z()) < APART);
            if (isNew && level.getUncachedBiome(QuartPos.fromBlock((int) Math.floor(spot.x())), height,
                    QuartPos.fromBlock((int) Math.floor(spot.z()))).is(BiomeTags.WATER_ON_MAP_OUTLINES)) {
                found.add(spot);
            }
        }
        return found;
    }
}
