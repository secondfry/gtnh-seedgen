package seedgen;

import java.util.Arrays;

import net.minecraft.block.Block;
import net.minecraft.world.biome.BiomeGenBase;

import rwg.biomes.realistic.RealisticBiomeBase;

final class FeatureTile {

    static final int WORLD_HEIGHT = 256;

    interface Terrain {

        Sample sample(int blockX, int blockZ);
    }

    interface Biomes {

        RealisticBiomeBase at(int blockX, int blockZ);
    }

    static final class Sample {

        final float height;
        final int surfaceY;
        final RealisticBiomeBase biome;
        final float river;

        Sample(float height, RealisticBiomeBase biome, float river) {
            this.height = height;
            this.surfaceY = Math.max(0, Math.min(WORLD_HEIGHT, (int) height + 1));
            this.biome = biome;
            this.river = river;
        }
    }

    private final int originX, originZ, width, stride;
    private final boolean mapFeatures;
    private final Terrain terrain;
    private final Biomes biomes;
    private final int[][] columns;

    FeatureTile(int originX, int originZ, int width, int stride, boolean mapFeatures, Terrain terrain, Biomes biomes) {
        this.originX = originX;
        this.originZ = originZ;
        this.width = width;
        this.stride = stride;
        this.mapFeatures = mapFeatures;
        this.terrain = terrain;
        this.biomes = biomes;
        this.columns = new int[width * width][];
    }

    int minX() {
        return originX;
    }

    int minZ() {
        return originZ;
    }

    int maxX() {
        return originX + width * stride;
    }

    int maxZ() {
        return originZ + width * stride;
    }

    int stride() {
        return stride;
    }

    boolean hasMapFeatures() {
        return mapFeatures;
    }

    boolean supports(int horizontalSpan, int verticalSpan) {
        return Math.max(horizontalSpan, verticalSpan) >= stride;
    }

    boolean intersectsCrown(int x, int z, int radius) {
        return x + radius >= minX() && x - radius < maxX() && z + radius >= minZ() && z - radius < maxZ();
    }

    int surfaceY(int x, int z) {
        return terrain.sample(x, z).surfaceY;
    }

    RealisticBiomeBase realisticBiome(int x, int z) {
        return biomes.at(x, z);
    }

    BiomeGenBase biome(int x, int z) {
        return realisticBiome(x, z).baseBiome;
    }

    int[] column(int x, int z) {
        return columns[x * width + z];
    }

    void fill(int minX, int minZ, int maxX, int maxZ, int bottomY, int topY, Block block, int metadata) {
        int clippedMinX = Math.max(minX, minX());
        int clippedMinZ = Math.max(minZ, minZ());
        int clippedMaxX = Math.min(maxX, maxX());
        int clippedMaxZ = Math.min(maxZ, maxZ());
        int bottom = Math.max(0, bottomY);
        int top = Math.min(WORLD_HEIGHT, topY);
        if (clippedMinX >= clippedMaxX || clippedMinZ >= clippedMaxZ || bottom >= top) return;

        int state = encode(block, metadata);
        for (int x = (clippedMinX - originX) / stride; x <= (clippedMaxX - 1 - originX) / stride; x++) {
            for (int z = (clippedMinZ - originZ) / stride; z <= (clippedMaxZ - 1 - originZ) / stride; z++) {
                int index = x * width + z;
                if (columns[index] == null) columns[index] = new int[WORLD_HEIGHT];
                Arrays.fill(columns[index], bottom, top, state);
            }
        }
    }

    static int encode(Block block, int metadata) {
        return 1 + (Block.getIdFromBlock(block) << 4 | metadata & 15);
    }
}
