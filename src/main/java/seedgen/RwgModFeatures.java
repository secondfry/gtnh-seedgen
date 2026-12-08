package seedgen;

import java.awt.geom.Ellipse2D;
import java.util.Random;

import net.minecraft.world.biome.BiomeGenBase;
import net.minecraftforge.common.BiomeDictionary;

import cpw.mods.fml.common.Loader;
import tconstruct.tools.TinkerTools;
import tconstruct.util.config.DimensionBlacklist;
import tconstruct.util.config.PHConstruct;
import tconstruct.world.TinkerWorld;
import thaumcraft.common.config.Config;
import thaumcraft.common.config.ConfigBlocks;
import thaumcraft.common.lib.world.ThaumcraftWorldGenerator;
import thaumcraft.common.lib.world.biomes.BiomeHandler;

final class RwgModFeatures {

    static void add(FeatureTile tile, long seed) {
        boolean trees = tile.supports(15, 37) && Loader.isModLoaded("Thaumcraft")
            && Config.genTrees
            && ThaumcraftWorldGenerator.getDimBlacklist(0) == -1;
        boolean islands = tile.supports(32, 13) && Loader.isModLoaded("TConstruct")
            && PHConstruct.islandRarity > 0
            && DimensionBlacklist.isDimInBlacklist(0);
        if (!trees && !islands) return;

        Random random = new Random(seed);
        long saltX = random.nextLong() >> 3, saltZ = random.nextLong() >> 3;
        // Include crowns rooted across a seam and islands that extend east and south from their origin.
        int before = islands ? 32 : 22;
        int after = trees ? 7 : 0;
        for (int cx = (tile.minX() - before) >> 4; cx <= (tile.maxX() - 1 + after) >> 4; cx++) {
            for (int cz = (tile.minZ() - before) >> 4; cz <= (tile.maxZ() - 1 + after) >> 4; cz++) {
                long chunkSeed = (cx * saltX + cz * saltZ) ^ seed;
                int x = cx * 16, z = cz * 16;
                if (trees) {
                    random.setSeed(chunkSeed);
                    thaumcraftTrees(tile, random, x, z);
                }
                if (islands) {
                    random.setSeed(chunkSeed);
                    if (random.nextInt(PHConstruct.islandRarity) == 0) slimeIsland(tile, random, x, z);
                }
            }
        }
    }

    private static void thaumcraftTrees(FeatureTile tile, Random random, int ox, int oz) {
        boolean silverwoodRoll = random.nextInt(60) == 3;
        boolean greatwoodRoll = !silverwoodRoll && random.nextInt(25) == 7;
        if (!silverwoodRoll && !greatwoodRoll) return;
        if (ThaumcraftWorldGenerator.getBiomeBlacklist(tile.biome(ox + 8, oz + 8).biomeID) != -1) return;
        if (silverwoodRoll) {
            int x = ox + random.nextInt(16), z = oz + random.nextInt(16);
            BiomeGenBase biome = tile.biome(x, z);
            if (silverwoodBiome(biome)) {
                int height = (7 + random.nextInt(4)) * 3 / 2;
                int y = tile.surfaceY(x, z);
                if (y >= 63 && y + height < 256) paintTree(tile, x, z, y, height, 4, 1, 1);
                // shortcut: Silverwood construction can advance Forge's RNG, so skip Greatwood in that chunk.
                return;
            }
            greatwoodRoll = random.nextInt(25) == 7;
        }
        if (!greatwoodRoll) return;
        int x = ox + random.nextInt(16), z = oz + random.nextInt(16);
        if (BiomeHandler.getBiomeSupportsGreatwood(tile.biome(x, z).biomeID) <= random.nextFloat()) return;
        random.nextInt(8); // Buried spider-spawner variant has the same outer tree palette.
        int baseHeight = 11 + new Random(random.nextLong()).nextInt(11);
        int height = baseHeight + (int) (baseHeight * .618);
        int y = tile.surfaceY(x, z);
        if (y >= 63 && y + height < 256) paintTree(tile, x, z, y, height, 7, 2, 0);
    }

    private static boolean silverwoodBiome(BiomeGenBase biome) {
        if (biome == ThaumcraftWorldGenerator.biomeMagicalForest || biome == ThaumcraftWorldGenerator.biomeTaint)
            return false;
        if (biome == BiomeGenBase.forestHills || biome == BiomeGenBase.birchForestHills) return true;
        Object[] magical = BiomeDictionary.getBiomesForType(BiomeDictionary.Type.MAGICAL);
        for (Object candidate : magical) if (candidate == biome) return true;
        return false;
    }

    private static void paintTree(FeatureTile tile, int x, int z, int y, int height, int radius, int trunk, int meta) {
        // shortcut: use the shared canopy silhouette until local terrain can validate branches and block clearance.
        RwgVegetation.tree(
            tile,
            x,
            z,
            y,
            height,
            radius,
            trunk,
            false,
            ConfigBlocks.blockMagicalLog,
            meta,
            ConfigBlocks.blockMagicalLeaves,
            meta);
    }

    private static void slimeIsland(FeatureTile tile, Random random, int x, int z) {
        // shortcut: the actual island shape uses a separate unseeded RNG, so preview a stable representative island.
        int width = 20 + random.nextInt(13), depth = 20 + random.nextInt(13);
        int y = Math.max(63, tile.surfaceY(x, z)) + 50 + random.nextInt(50);
        if (y >= 256) return;
        Ellipse2D shape = new Ellipse2D.Double(0, 0, width, depth);
        for (int dz = 1; dz < depth; dz++) {
            for (int dx = 1; dx < width; dx++) {
                if (!shape.contains(dx, dz)) continue;
                double nx = (2.0 * dx - width) / width, nz = (2.0 * dz - depth) / depth;
                int bottom = y + (int) (9 * (nx * nx + nz * nz));
                int top = y + 12;
                tile.fill(x + dx, z + dz, x + dx + 1, z + dz + 1, bottom, top, TinkerTools.craftedSoil, 5);
                tile.fill(x + dx, z + dz, x + dx + 1, z + dz + 1, top, top + 1, TinkerWorld.slimeGrass, 0);
            }
        }
    }
}
