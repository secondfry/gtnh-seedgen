package seedgen;

import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.biome.BiomeGenBase;

import biomesoplenty.api.biome.BOPBiome;
import biomesoplenty.api.content.BOPCBlocks;
import biomesoplenty.common.biome.overworld.BiomeGenBambooForest;
import mods.natura.Natura;
import mods.natura.common.NContent;
import mods.natura.common.PHNatura;
import rwg.api.RWGBiomes;
import rwg.biomes.realistic.RealisticBiomeBase;
import rwg.util.NoiseGenerator;

final class RwgVegetation {

    private static final Block LOG = Blocks.log;
    private static final Block LEAVES = Blocks.leaves;

    static void add(FeatureTile tile, long seed, NoiseGenerator noise) {
        boolean giant = PHNatura.generateRedwood && PHNatura.redwoodSpawnRarity > 0
            && (Natura.getDimensionWorldgenOverrides(0) & 4) != 0
            && tile.supports(29, 139);
        boolean ordinary = tile.supports(13, 50);
        if (!giant && !ordinary) return;
        Random random = new Random(seed);
        Random shape = new Random(0);
        long first = random.nextLong(), second = random.nextLong();
        long xSalt = first / 2 * 2 + 1, zSalt = second / 2 * 2 + 1;
        // Population origins have a +8 offset. Include crowns rooted across the tile boundary.
        int radius = giant ? 14 : 6;
        for (int cx = (tile.minX() - radius - 23) >> 4; cx <= (tile.maxX() - 1 + radius - 8) >> 4; cx++) {
            for (int cz = (tile.minZ() - radius - 23) >> 4; cz <= (tile.maxZ() - 1 + radius - 8) >> 4; cz++) {
                int ox = cx * 16, oz = cz * 16;
                if (giant) {
                    // Forge resets the RNG for each IWorldGenerator. On Plains/Meadow the redwood roll is first.
                    random.setSeed((cx * (first >> 3) + cz * (second >> 3)) ^ seed);
                    if (random.nextInt(PHNatura.redwoodSpawnRarity) == 0) {
                        String name = tile.biome(ox + 8, oz + 8).biomeName;
                        if ("Plains".equals(name) || "Meadow".equals(name)) {
                            int x = ox + 8 + random.nextInt(16), z = oz + 8 + random.nextInt(16);
                            int h = 80 + random.nextInt(60);
                            int crownRadius = h / 10 + 1;
                            if (tile.intersectsCrown(x, z, crownRadius)) {
                                int ground = tile.surfaceY(x, z);
                                if (ground >= 63 && ground <= PHNatura.seaLevel + 64 && ground + h < 256) tree(
                                    tile,
                                    x,
                                    z,
                                    ground,
                                    h,
                                    crownRadius,
                                    4,
                                    true,
                                    NContent.redwood,
                                    0,
                                    NContent.floraLeaves,
                                    1);
                            }
                        }
                    }
                }
                if (ordinary) {
                    random.setSeed((cx * xSalt + cz * zSalt) ^ seed);
                    chunk(tile, noise, random, shape, ox, oz);
                }
            }
        }
    }

    private static void chunk(FeatureTile tile, NoiseGenerator noise, Random random, Random shape, int ox, int oz) {
        // RWG blends decorators across biome borders. Use the center variant at full strength.
        RealisticBiomeBase biome = tile.realisticBiome(ox + 8, oz + 8);
        BiomeGenBase base = biome.baseBiome;
        boolean red = biome == RealisticBiomeBase.redwood || biome == RealisticBiomeBase.darkRedwood;
        boolean hot = biome == RealisticBiomeBase.hotForest;
        boolean cold = base == RWGBiomes.baseColdForest || base == RWGBiomes.baseSnowForest;
        boolean wood = biome == RealisticBiomeBase.woodhills || biome == RealisticBiomeBase.woodmountains;
        boolean jungle = base == RWGBiomes.baseJungle;
        boolean bamboo = base instanceof BiomeGenBambooForest;
        boolean savanna = biome == RealisticBiomeBase.savanna || biome == RealisticBiomeBase.savannaForest;
        if (!red && !tile.supports(9, 24)) return;
        float count;
        if (red) count = noise.noise2(ox / 80f, oz / 80f) * (biome == RealisticBiomeBase.redwood ? 40 : 60) + 10;
        else if (hot) count = (noise.noise2((ox + 16) / 60f, (oz + 16) / 60f) * 6 + .2f) * 4;
        else if (wood) count = Math.min(10, noise.noise2(ox / 80f, oz / 80f) * 20);
        else if (cold) count = noise.noise2(ox / 100f, oz / 100f) * 12 + 4;
        else if (jungle) count = 2;
        else if (savanna) {
            float n = noise.noise2((ox + 1000f) / 150f, oz / 150f);
            boolean grove = biome == RealisticBiomeBase.savannaForest ? Math.abs(n) < .25f
                : noise.noise2(ox / 180f, oz / 180f) > .20f;
            int chance = Math.max(1, 3 - (int) (noise.noise2(ox / 100f, oz / 100f) * 7));
            count = grove ? 7 : random.nextInt(chance) == 0 ? 1 : 0;
        } else if (base instanceof BOPBiome) count = ((BOPBiome<?>) base).theBiomeDecorator.treesPerChunk;
        else count = base.theBiomeDecorator.treesPerChunk;
        boolean dark = biome == RealisticBiomeBase.darkRedwood;
        int understory = red && count > 5 ? (dark ? 3 : 6) : 0;
        int attempts = Math.max(0, (int) Math.ceil(count));
        for (int i = 0; i < attempts + understory; i++) {
            boolean tall = red && i < attempts;
            if (tall && random.nextInt(dark ? 6 : 10) != 0) continue;
            int x = ox + 8 + random.nextInt(16), z = oz + 8 + random.nextInt(16);
            // Heights used in shape selection must not alter subsequent candidate RNG at a tile seam.
            long shapeSeed = random.nextLong();
            if (!tile.supports(tall ? 13 : 9, tall ? 50 : 24)) continue;
            if (!tile.intersectsCrown(x, z, tall ? 6 : 4)) continue;
            int y = tile.surfaceY(x, z);
            if (y < 63 || (tall && y >= 110) || ((cold || wood || red) && y >= 120)) continue;
            shape.setSeed(shapeSeed);
            int h = 4 + shape.nextInt(3), radius = 2, woodType = 0, leafType = 0;
            Block log = LOG, leaves = LEAVES;
            boolean conifer = false;
            if (tall) {
                h = (int) (14 - (y - 70) / 5f) + shape.nextInt(dark ? 6 : 8)
                    + (int) (15 - (y - 70) / 5f)
                    + shape.nextInt(dark ? 10 : 12);
                radius = Math.min(6, 2 + h / 10);
                conifer = true;
                leafType = woodType = dark ? 1 : 0;
            } else if (bamboo && shape.nextInt(3) != 0) {
                h = 10 + shape.nextInt(12);
                log = BOPCBlocks.bamboo;
                leaves = BOPCBlocks.leaves1;
                leafType = 1;
            } else if (bamboo) {
                h = 2;
            } else if (savanna) {
                if (y >= 120 || (y >= 100 && shape.nextInt(10) != 0)) continue;
                h = 5 + shape.nextInt(5);
                radius = 3;
                log = Blocks.log2;
                leaves = Blocks.leaves2;
            } else if (jungle) {
                h = shape.nextInt(3) == 0 ? 10 + shape.nextInt(10) : 4 + shape.nextInt(5);
                radius = h > 10 ? 4 : 2;
                leafType = woodType = 3;
            } else if (cold || (hot && shape.nextInt(6) != 0) || (red && shape.nextInt(4) == 0)) {
                conifer = true;
                h = 6 + shape.nextInt(13);
                radius = 3;
                leafType = woodType = cold ? 1 : 0;
            } else if (!bamboo && shape.nextInt(6) == 0) {
                leafType = woodType = 2;
            }
            tree(tile, x, z, y, h, radius, 1, conifer, log, woodType, leaves, leafType);
        }
    }

    // Canopy silhouettes use rounded horizontal tiers; no terrain blocks or chunk generators are accessed.
    static void tree(FeatureTile tile, int x, int z, int y, int h, int radius, int trunk, boolean conifer, Block log,
        int wood, Block leaves, int foliage) {
        if (!tile.supports(2 * radius + 1, h)) return;
        int top = Math.min(256, y + h);
        int crown = conifer ? h / 2 : Math.min(h - 1, radius + 2);
        int start = top - crown;
        for (int r = radius; r >= 1; r--) {
            int layerBottom = start + (radius - r) * crown / radius;
            int layerTop = start + (radius - r + 1) * crown / radius;
            for (int dz = -r; dz <= r; dz++) {
                int dx = (int) Math.sqrt((r + .5) * (r + .5) - dz * dz);
                tile.fill(x - dx, z + dz, x + dx + 1, z + dz + 1, layerBottom, layerTop, leaves, foliage);
            }
        }
        tile.fill(x, z, x + trunk, z + trunk, y, top - 1, log, wood);
    }
}
