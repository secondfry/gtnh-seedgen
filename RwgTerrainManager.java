package seedgen;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.WorldServer;
import rwg.biomes.realistic.RealisticBiomeBase;
import rwg.util.NoiseGenerator;
import rwg.world.ChunkManagerRealistic;

final class RwgTerrainManager extends ChunkManagerRealistic {
    private final Long2ObjectOpenHashMap<RealisticBiomeBase> biomeSamples = new Long2ObjectOpenHashMap<>();
    private final float[] chunkRivers = new float[256];
    private final NoiseGenerator noise;
    private final RwgRiverNoise river;

    RwgTerrainManager(WorldServer world, long seed, NoiseGenerator noise) {
        super(world);
        this.noise = noise;
        river = new RwgRiverNoise(seed, noise);
    }

    void beginSection() {
        biomeSamples.clear();
    }

    @Override
    public RealisticBiomeBase getBiomeDataAt(int x, int z) {
        // Blend and snow windows share grid-aligned biome queries across chunk boundaries.
        if ((x & 7) != 0 || (z & 7) != 0) return super.getBiomeDataAt(x, z);
        long key = ((long) x << 32) | (z & 0xffffffffL);
        RealisticBiomeBase biome = biomeSamples.get(key);
        if (biome != null) return biome;
        biome = super.getBiomeDataAt(x, z);
        biomeSamples.put(key, biome);
        return biome;
    }

    @Override
    public float getRiverStrength(int x, int z) {
        float strength = river.strength(x, z, 50D / 300D);
        chunkRivers[(x & 15) * 16 + (z & 15)] = strength;
        return strength;
    }

    float chunkRiver(int index) {
        return chunkRivers[index];
    }

    @Override
    public float calculateRiver(int x, int z, float strength, float height) {
        if (!(strength < 0f && height > 59f)) return height;
        float carve = river.strength(x, z, 50D / 1300D);
        return height * (carve + 1f)
                + (59f + noise.noise2(x / 12f, z / 12f) * 2f + noise.noise2(x / 8f, z / 8f) * 1.5f) * -carve;
    }
}
