package io.github.terrorthomaz.ecology.test;

import io.github.terrorthomaz.ecology.EcologyMod;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

public final class Survey implements ModInitializer {
    static final int TILE = 16, SIDE = 4, N = TILE * SIDE * 16; // 1024 blocks
    int tile = -1, ox, oz; long started, total;
    final int[] h = new int[N * N], floor = new int[N * N], col = new int[N * N];
    final Map<String, Integer> biomes = new HashMap<>();

    @Override public void onInitialize() {
        if ("survey".equals(System.getProperty("ecology.benchmark"))) ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    static void say(String s) { EcologyMod.LOGGER.info("[survey] {}", s); }
    void force(ServerLevel l, int t, boolean on) {
        for (int x = 0; x < TILE; x++) for (int z = 0; z < TILE; z++) l.setChunkForced(ox + (t % SIDE) * TILE + x, oz + (t / SIDE) * TILE + z, on);
    }
    void tick(MinecraftServer s) {
        ServerLevel l = s.overworld();
        if (tile < 0) {
            BlockPos p = l.getRespawnData().pos();
            String c = System.getProperty("survey.centre", "");
            if (!c.isEmpty()) p = new BlockPos(Integer.parseInt(c.split(":")[0]), 64, Integer.parseInt(c.split(":")[1]));
            ox = (p.getX() >> 4) - TILE * SIDE / 2; oz = (p.getZ() >> 4) - TILE * SIDE / 2;
            say("spawn " + p.toShortString() + " height " + l.getMinY() + ".." + l.getMaxY() + " gen " + l.getChunkSource().getGenerator().getClass().getName());
            if (Boolean.getBoolean("survey.water")) { water(l, p); s.halt(false); tile = 99; return; }
            tile = 0; started = System.nanoTime(); force(l, 0, true); force(l, 1, true); return;
        }
        if (tile == 99) return;
        for (int x = 0; x < TILE; x++) for (int z = 0; z < TILE; z++)
            if (l.getChunkSource().getChunkNow(ox + (tile % SIDE) * TILE + x, oz + (tile / SIDE) * TILE + z) == null) return;
        long now = System.nanoTime(); total += now - started;
        read(l); force(l, tile, false); tile++;
        started = System.nanoTime();
        if (tile + 1 < SIDE * SIDE) force(l, tile + 1, true);
        if (tile == SIDE * SIDE) { finish(l); s.halt(false); }
    }
    /** Heights every 8 blocks over 4096 by 4096, from the generator alone. */
    void water(ServerLevel l, BlockPos c) {
        int M = 512; byte[] out = new byte[M * M * 2]; var gen = l.getChunkSource().getGenerator(); var rs = l.getChunkSource().randomState();
        long t = System.nanoTime();
        java.util.stream.IntStream.range(0, M).parallel().forEach(z -> { for (int x = 0; x < M; x++) {
            int v = gen.getFirstFreeHeight(c.getX() + (x - M / 2) * 8, c.getZ() + (z - M / 2) * 8, Heightmap.Types.OCEAN_FLOOR_WG, l, rs);
            out[(z * M + x) * 2] = (byte) (v >> 8); out[(z * M + x) * 2 + 1] = (byte) v; } });
        say("water lookup s " + (System.nanoTime() - t) / 1e9);
        try { java.nio.file.Files.write(new File("heights.bin").toPath(), out); } catch (Exception e) { say(e.toString()); }
    }
    void read(ServerLevel l) {
        var p = new BlockPos.MutableBlockPos();
        int bx = (tile % SIDE) * TILE * 16, bz = (tile / SIDE) * TILE * 16;
        for (int x = bx; x < bx + TILE * 16; x++) for (int z = bz; z < bz + TILE * 16; z++) {
            int wx = ox * 16 + x, wz = oz * 16 + z, i = z * N + x;
            int top = l.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz) - 1;
            BlockState b = l.getBlockState(p.set(wx, top, wz));
            while (b.getMapColor(l, p).col == 0 && top > l.getMinY()) b = l.getBlockState(p.set(wx, --top, wz));
            col[i] = b.getMapColor(l, p).col;
            int g = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, wx, wz) - 1;
            b = l.getBlockState(p.set(wx, g, wz));
            while ((b.is(BlockTags.LOGS) || b.is(BlockTags.LEAVES) || b.isAir()) && g > l.getMinY()) b = l.getBlockState(p.set(wx, --g, wz));
            h[i] = g; floor[i] = !b.getFluidState().isEmpty() ? l.getHeight(Heightmap.Types.OCEAN_FLOOR, wx, wz) - 1 : g;
            if (b.is(BlockTags.ICE)) floor[i] = g - 1;
            if (x % 4 == 0 && z % 4 == 0) biomes.merge(l.getBiome(p.set(wx, g + 1, wz)).unwrapKey().get().identifier().toString(), 1, Integer::sum);
        }
    }
    void finish(ServerLevel l) {
        Runtime.getRuntime().gc();
        long mem = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20;
        int water = 0, land = 0, step = 0, cliff = 0, min = 9999, max = -9999, inland = 0;
        BufferedImage im = new BufferedImage(N, N, BufferedImage.TYPE_INT_RGB);
        for (int z = 1; z < N - 1; z++) for (int x = 1; x < N - 1; x++) {
            int i = z * N + x; boolean w = floor[i] < h[i];
            double shade = 1 + Math.max(-.45, Math.min(.35, (2 * h[i] - h[i - 1] - h[i - N]) * .12));
            if (w) { water++; if (h[i] > l.getSeaLevel()) inland++; shade = Math.max(.55, 1 - (h[i] - floor[i]) * .02); }
            else { land++; int d = Math.max(Math.max(Math.abs(h[i] - h[i-1]), Math.abs(h[i] - h[i+1])), Math.max(Math.abs(h[i]-h[i-N]), Math.abs(h[i]-h[i+N])));
                if (d > 1) step++; if (d > 3) cliff++; min = Math.min(min, h[i]); max = Math.max(max, h[i]); }
            int c = col[i], r = (int) Math.min(255, (c >> 16 & 255) * shade), g = (int) Math.min(255, (c >> 8 & 255) * shade), b = (int) Math.min(255, (c & 255) * shade);
            im.setRGB(x, z, r << 16 | g << 8 | b);
        }
        say(String.format(Locale.ROOT, "chunks/s %.1f, water %.1f%%, water above sea level %.2f%%, land %d..%d, steps>1 %.1f%% of land, cliffs>3 %.1f%%, heap after gc %d MB",
            TILE*TILE*SIDE*SIDE / (total / 1e9), 100.0*water/(water+land), 100.0*inland/(water+land), min, max, 100.0*step/land, 100.0*cliff/land, mem));
        say("biomes " + biomes.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).map(e -> e.getKey() + " " + e.getValue() * 100 / (N * N / 16) + "%").toList());
        try { javax.imageio.ImageIO.write(im, "png", new File("near.png")); } catch (Exception e) { say(e.toString()); }
        // Wide view: 8192 blocks at 32 apart, from the generator alone.
        long t = System.nanoTime(); int M = 256; int[] f = new int[M * M];
        var gen = l.getChunkSource().getGenerator(); var rs = l.getChunkSource().randomState();
        var pool = Executors.newFixedThreadPool(4); var done = new ArrayList<Future<?>>();
        for (int z = 0; z < M; z++) { int zz = z; done.add(pool.submit(() -> { for (int x = 0; x < M; x++) {
            if (System.nanoTime() - t > 25e9) return;
            f[zz * M + x] = gen.getFirstFreeHeight(ox * 16 + 512 + (x - M/2) * 32, oz * 16 + 512 + (zz - M/2) * 32, Heightmap.Types.OCEAN_FLOOR_WG, l, rs); } })); }
        try { for (var d : done) d.get(); } catch (Exception e) { say("wide " + e); }
        pool.shutdown(); say("wide view s " + (System.nanoTime() - t) / 1e9);
        BufferedImage wide = new BufferedImage(M, M, BufferedImage.TYPE_INT_RGB); int sea = l.getSeaLevel();
        for (int z = 1; z < M; z++) for (int x = 1; x < M; x++) { int v = f[z*M+x]; double s = 1 + Math.max(-.4, Math.min(.4, (2*v - f[z*M+x-1] - f[z*M+x-M]) * .012)); int r, g, b;
            if (v < sea) { double k = Math.max(.35, 1 - (sea - v) / 80.0); r = (int)(60*k); g = (int)(120*k); b = (int)(200*k); }
            else { double k = Math.min(1, (v - sea) / 140.0); r = (int)((100+140*k)*s); g = (int)((150+80*k)*s); b = (int)((80+150*k)*s); }
            wide.setRGB(x, z, Math.min(255,r) << 16 | Math.min(255,g) << 8 | Math.min(255,b)); }
        try { javax.imageio.ImageIO.write(wide, "png", new File("wide.png")); } catch (Exception e) { say(e.toString()); }
    }
}
