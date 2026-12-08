package seedgen;

import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.biome.BiomeGenBase;
import rwg.biomes.realistic.RealisticBiomeBase;
import rwg.util.NoiseGenerator;
import rwg.world.ChunkManagerRealistic;

import java.util.Arrays;
import java.util.Random;

final class RwgBandedSurface {
    private final ChunkManagerRealistic manager;
    private final NoiseGenerator noise;
    private final long seed;
    private final Random random = new Random();
    private final Block[] column = new Block[FeatureTile.WORLD_HEIGHT];
    private final byte[] metadata = new byte[FeatureTile.WORLD_HEIGHT];
    private final float[] slope = new float[256];
    private final BiomeGenBase[] base = new BiomeGenBase[256];
    private final Long2FloatOpenHashMap snow = new Long2FloatOpenHashMap();

    RwgBandedSurface(ChunkManagerRealistic manager, NoiseGenerator noise, long seed) {
        this.manager = manager;
        this.noise = noise;
        this.seed = seed;
        snow.defaultReturnValue(Float.NaN);
    }

    void beginSection() {
        snow.clear();
    }

    BiomeGenBase biome() {
        return base[0];
    }

    void paint(FeatureTile.Terrain terrain, int x, int z, FeatureTile.Sample center, float river, boolean fine) {
        RealisticBiomeBase biome = center.biome;

        float cliff = 0f;
        if ((x & 15) != 0) cliff = Math.max(cliff, Math.abs(center.height - terrain.sample(x - 1, z).height));
        if ((x & 15) != 15) cliff = Math.max(cliff, Math.abs(center.height - terrain.sample(x + 1, z).height));
        if ((z & 15) != 0) cliff = Math.max(cliff, Math.abs(center.height - terrain.sample(x, z - 1).height));
        if ((z & 15) != 15) cliff = Math.max(cliff, Math.abs(center.height - terrain.sample(x, z + 1).height));
        base[0] = river > 0.05f && river + noise.noise2(x / 10f, z / 10f) * 0.15f > 0.8f
                ? biome.riverBiome : biome.baseBiome;
        int solid = center.surfaceY;
        int sea = Math.max(solid, 63);
        Arrays.fill(column, 0, solid, Blocks.field_150348_b);
        Arrays.fill(column, solid, sea, Blocks.field_150355_j);
        Arrays.fill(column, sea, column.length, Blocks.field_150350_a);
        Arrays.fill(metadata, (byte) 0);
        // RWG computes the cliff from the maximum neighbor slope. Feed that slope at local (0, 0).
        slope[0] = center.height;
        slope[1] = center.height + cliff;
        slope[16] = center.height;
        // shortcut: coordinates seed surface speckles, replay RWG's shared stream if exact dirt speckles are needed.
        random.setSeed(seed ^ ((long) x * 341873128712L + (long) z * 132897987541L));
        biome.rReplace(column, metadata, x, z, 0, 0, -1, null, random, noise, null, slope, river, base);
        if (sea < column.length && snowy(x, z, biome, fine)) {
            Block top = column[sea - 1];
            if (top == Blocks.field_150355_j) {
                column[sea - 1] = Blocks.field_150432_aD;
            } else if (column[sea] == Blocks.field_150350_a
                    && top != Blocks.field_150432_aD && top != Blocks.field_150403_cj && top.func_149662_c()) {
                column[sea] = Blocks.field_150431_aC;
            }
        }
    }

    int stateAt(int y, int stone, int water, int air) {
        Block block = column[y];
        byte meta = metadata[y];
        if (meta == 0) {
            if (block == Blocks.field_150350_a) return air;
            if (block == Blocks.field_150348_b) return stone;
            if (block == Blocks.field_150355_j) return water;
        }
        return FeatureTile.encode(block, meta);
    }

    int runBottom(int y) {
        Block block = column[y];
        byte meta = metadata[y];
        while (y > 0 && column[y - 1] == block && metadata[y - 1] == meta) y--;
        return y;
    }

    private boolean snowy(int x, int z, RealisticBiomeBase biome, boolean fine) {
        // shortcut: coarse columns use their selected biome for snow, use population blending at finer detail.
        if (!fine) return biome.baseBiome.field_76750_F < 0.15f;
        // RWG populates a 16x16 area starting eight blocks inside the population chunk.
        int chunkX = (x - 8) >> 4;
        int chunkZ = (z - 8) >> 4;
        long key = ((long) chunkX << 32) | (chunkZ & 0xffffffffL);
        float weight = snow.get(key);
        if (Float.isNaN(weight)) {
            weight = snowWeight(chunkX * 16 + 24, chunkZ * 16 + 24);
            snow.put(key, weight);
        }
        return weight < -0.59f || weight < 0.59f && noise.noise2(x / 3f, z / 3f) + weight < 0f;
    }

    private float snowWeight(int x, int z) {
        int cold = 0;
        for (int dx = -64; dx <= 64; dx += 16) {
            for (int dz = -64; dz <= 64; dz += 16) {
                if (manager.getBiomeDataAt(x + dx, z + dz).baseBiome.field_76750_F < 0.15f) cold++;
            }
        }
        return 0.6f * (81 - 2 * cold) / 81;
    }
}
