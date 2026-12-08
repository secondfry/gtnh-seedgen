package seedgen;

import java.util.Random;

import net.minecraft.init.Blocks;
import net.minecraft.world.biome.BiomeGenBase;

final class RwgStructures {

    // VillageNames 4.5.22 MapGenVillageVN, GTNH 2.9.2 village_gen.cfg median 40, spread 10.
    private static final int REGION = 50 * 16;
    private static final int REACH = 30;

    static void add(FeatureTile tile, long seed) {
        if (!tile.hasMapFeatures() || !tile.supports(13, 8)) return;
        for (int rx = Math.floorDiv(tile.minX() - REACH, REGION); rx
            <= Math.floorDiv(tile.maxX() - 1 + REACH, REGION); rx++) {
            for (int rz = Math.floorDiv(tile.minZ() - REACH, REGION); rz
                <= Math.floorDiv(tile.maxZ() - 1 + REACH, REGION); rz++) {
                Random random = new Random(seed + rx * 341873128712L + rz * 132897987541L + 10387312L);
                int cx = rx * 50 + random.nextInt(20);
                int cz = rz * 50 + random.nextInt(20);
                // Match the installed generator's int radius check, including its overflow behavior.
                if (cx * cx + cz * cz < 0) continue;
                int x = cx * 16 + 8;
                int z = cz * 16 + 8;
                if (x + REACH < tile.minX() || x - REACH >= tile.maxX()
                    || z + REACH < tile.minZ()
                    || z - REACH >= tile.maxZ()) continue;
                BiomeGenBase biome = tile.biome(x, z);
                if (biome == null || !BIOMES.contains("|" + biome.biomeName + "|")) continue;
                // Approximate roofs and walls around a real candidate, independent of tile boundaries.
                for (int row = -1; row <= 1; row += 2) {
                    for (int i = -1; i <= 1; i++) {
                        int hx = x + i * 18 + random.nextInt(5) - 2;
                        int hz = z + row * (9 + random.nextInt(7));
                        int halfWidth = 4 + random.nextInt(3);
                        if (!tile.supports(2 * halfWidth + 1, 8) || hx + halfWidth < tile.minX()
                            || hx - halfWidth >= tile.maxX()
                            || hz + 4 < tile.minZ()
                            || hz - 4 >= tile.maxZ()) continue;
                        int y = tile.surfaceY(hx, hz);
                        if (y <= 62) continue;
                        tile.fill(hx - halfWidth + 1, hz - 3, hx + halfWidth, hz + 4, y, y + 4, Blocks.cobblestone, 0);
                        for (int ridge = 0; ridge < 4; ridge++) tile.fill(
                            hx - halfWidth,
                            hz - 4 + ridge,
                            hx + halfWidth + 1,
                            hz + 5 - ridge,
                            y + 4 + ridge,
                            y + 5 + ridge,
                            Blocks.planks,
                            1);
                    }
                }
            }
        }
    }

    // Spawn Biome Names from the pinned pack (including supported third-party RWG biomes).
    private static final String BIOMES = "|" + "Plains|Desert|Forest|Taiga|Swampland|Ice Plains|"
        + "MushroomIsland|Jungle|JungleEdge|Birch Forest|Roofed Forest|Cold Taiga|"
        + "Mega Taiga|Savanna|Mesa|Sunflower Plains|Desert M|Flower Forest|"
        + "Jungle Edge|Birch Forest M|Mega Spruce Taiga|Bamboo Forest|Bayou|Bog|"
        + "Boreal Forest|Chaparral|Cherry Blossom Grove|Coniferous Forest|Snowy Coniferous Forest|Deciduous Forest|"
        + "Dense Forest|Eucalyptus Forest|Flower Field|Flower Island|Frost Forest|Fungi Forest|"
        + "Garden|Grassland|Grove|Heathland|Highland|Lavender Fields|"
        + "Lush Swamp|Maple Woods|Meadow|Mountain|Mystic Grove|Orchard|"
        + "Outback|Prairie|Rainforest|Redwood Forest|RedwoodForest|Sacred Springs|"
        + "Seasonal Forest|Shield|Shrubland|Steppe|Temperate Rainforest|Tropical Island|"
        + "Tropical Rainforest|Tundra|Wetland|Woodland|Xeric Shrubland|Meadow Forest|"
        + "Oasis|Scrubland|Seasonal Forest Clearing|Spruce Woods|Mountain Foothills|MountainFoothills|"
        + "Rocky Steppe|Autumn Woods|Mini Jungle|Mountain Taiga|Pine Forest|Redwood Lush|"
        + "Lush Redwoods|Snowy Forest|Snow Forest|Snowy Rainforest|Woodlands|Autumn Forest|"
        + "Badlands|Highlands|Lowlands|Outback|Pinelands|Sahel|"
        + "Tall Pine Forest|Tropics|BiomeAppleTree|BiomeBarley|BiomeCedarForest|BiomeFertileForest|"
        + "BiomeFlower|BiomeFlowerPall|BiomeForestFX|BiomeLavender|BiomeMagic|BiomeOasis|"
        + "BiomePineForest|BiomeRichForest|BiomeSnowmountain|BiomeTallGrass|";
}
