package seedgen;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.BiomeGenBase;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiDistantGeneratorMode;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGeneratorReturnType;
import com.seibel.distanthorizons.api.interfaces.block.IDhApiBiomeWrapper;
import com.seibel.distanthorizons.api.interfaces.block.IDhApiBlockStateWrapper;
import com.seibel.distanthorizons.api.interfaces.config.IDhApiConfigValue;
import com.seibel.distanthorizons.api.interfaces.override.worldGenerator.IDhApiWorldGenerator;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.methods.events.DhApiEventRegister;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiLevelLoadEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;
import com.seibel.distanthorizons.api.methods.override.DhApiWorldGeneratorOverrideRegister;
import com.seibel.distanthorizons.api.objects.DhApiResult;
import com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint;
import com.seibel.distanthorizons.api.objects.data.IDhApiFullDataSource;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import rwg.biomes.realistic.RealisticBiomeBase;
import rwg.util.CellNoise;
import rwg.util.NoiseGenerator;
import rwg.util.NoiseSelector;
import rwg.world.ChunkGeneratorRealistic;
import rwg.world.ChunkManagerRealistic;

@Mod(modid = "gtnhseedgen", name = "GTNH SeedGen", version = Tags.VERSION, acceptableRemoteVersions = "*")
public class RwgRoughAddon {

    private static final Logger LOGGER = LogManager.getLogger("GTNH SeedGen");

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        String target = System.getProperty("seedgen.roughWorld");
        if (target == null || !new File(target).isAbsolute()) return;
        check(DhApiEventRegister.on(DhApiLevelLoadEvent.class, new DhApiLevelLoadEvent() {

            @Override
            public void onLevelLoad(DhApiEventParam<EventParam> event) {
                IDhApiLevelWrapper level = event.value.levelWrapper;
                if (!(level.getWrappedMcObject() instanceof WorldServer)) return;
                WorldServer world = (WorldServer) level.getWrappedMcObject();
                if (world.provider.dimensionId != 0 || !(world.getWorldChunkManager() instanceof ChunkManagerRealistic))
                    return;
                try {
                    if (!world.getSaveHandler()
                        .getWorldDirectory()
                        .getCanonicalFile()
                        .equals(new File(target).getCanonicalFile())) return;
                } catch (IOException e) {
                    throw new IllegalStateException("Unable to resolve the SeedGen preview world", e);
                }
                check(
                    DhApiWorldGeneratorOverrideRegister.INSTANCE
                        .registerWorldGeneratorOverride(level, new Generator(level, world)));
                LOGGER.info("Registered classic RWG noise generator");
            }
        }));
    }

    private static void check(DhApiResult<?> result) {
        if (!result.success) throw new IllegalStateException(result.message);
    }

    private static final class Generator implements IDhApiWorldGenerator {

        private final RwgWorkerPool<Worker> workers;

        Generator(IDhApiLevelWrapper level, WorldServer world) {
            // RWG constructors read world data and invoke Forge hooks on the level-load thread.
            IDhApiConfigValue<Integer> threads = DhApi.Delayed.configs.multiThreading()
                .threadCount();
            int count = Math.max(1, threads.getValue());
            ArrayList<Worker> samplers = new ArrayList<>(count);
            for (int i = 0; i < count; i++) samplers.add(new Worker(level, world));
            Integer maximum = threads.getMaxValue();
            int pendingLimit = Math.max(
                count,
                maximum == null ? Runtime.getRuntime()
                    .availableProcessors() : maximum);
            workers = new RwgWorkerPool<>(samplers, pendingLimit);
        }

        @Override
        public EDhApiWorldGeneratorReturnType getReturnType() {
            return EDhApiWorldGeneratorReturnType.API_DATA_SOURCES;
        }

        @Override
        public byte getLargestDataDetailLevel() {
            return 8;
        }

        @Override
        public byte getSmallestDataDetailLevel() {
            return 0;
        }

        @Override
        public boolean runApiValidation() {
            return true;
        }

        @Override
        public void preGeneratorTaskStart() {}

        @Override
        public void close() {
            workers.close();
        }

        // Older DH builds lack the optional scheduling capability method.
        public boolean supportsIntegratedPreviewScheduling() {
            return true;
        }

        @Override
        public CompletableFuture<Void> generateLod(int chunkX, int chunkZ, int posX, int posZ, byte detail,
            IDhApiFullDataSource data, EDhApiDistantGeneratorMode mode, ExecutorService executor,
            Consumer<IDhApiFullDataSource> result) {
            if (detail < 0 || detail > getLargestDataDetailLevel()) {
                CompletableFuture<Void> failed = new CompletableFuture<>();
                failed.completeExceptionally(new IllegalArgumentException("Invalid detail " + detail));
                return failed;
            }
            return workers.submit(executor, worker -> {
                worker.fill(chunkX * 16, chunkZ * 16, detail, data);
                result.accept(data);
            });
        }
    }

    private static final class Worker {

        private final IDhApiLevelWrapper level;
        private final RwgTerrainManager manager;
        private final ChunkGeneratorRealistic generator;
        private final NoiseGenerator vegetationNoise;
        private final CellNoise cell;
        private final RwgBandedSurface bandedSurface;
        private final RealisticBiomeBase[] biomes = new RealisticBiomeBase[256];
        private final IdentityHashMap<BiomeGenBase, IDhApiBiomeWrapper> wrapped = new IdentityHashMap<>();
        private final Int2ObjectOpenHashMap<IDhApiBlockStateWrapper> blocks = new Int2ObjectOpenHashMap<>();
        private final Long2ObjectOpenHashMap<FeatureTile.Sample[]> tileNoise = new Long2ObjectOpenHashMap<>();
        private final long seed;
        private final boolean mapFeatures;
        private final int stone, water, air;

        Worker(IDhApiLevelWrapper level, WorldServer world) {
            this.level = level;
            seed = world.getSeed();
            mapFeatures = world.getWorldInfo()
                .isMapFeaturesEnabled();
            vegetationNoise = NoiseSelector.createNoiseGenerator(seed);
            manager = new RwgTerrainManager(world, seed, vegetationNoise);
            generator = new ChunkGeneratorRealistic(world, seed);
            cell = new CellNoise(seed, (short) 0);
            bandedSurface = new RwgBandedSurface(manager, vegetationNoise, seed);
            stone = FeatureTile.encode(Blocks.stone, 0);
            water = FeatureTile.encode(Blocks.water, 0);
            air = FeatureTile.encode(Blocks.air, 0);
            blocks.put(air, DhApi.Delayed.wrapperFactory.getAirBlockStateWrapper());
        }

        private IDhApiBlockStateWrapper block(int state) {
            int packed = state - 1;
            int id = packed >>> 4;
            return DhApi.Delayed.wrapperFactory
                .getBlockStateWrapper(new Object[] { Block.getBlockById(id), packed & 15, id }, level);
        }

        private void fill(int originX, int originZ, byte detail, IDhApiFullDataSource data) {
            int width = data.getWidthInDataColumns();
            if (width % 16 != 0) throw new IllegalArgumentException("Expected whole RWG chunks");
            boolean fine = detail == 0;
            int stride = 1 << detail;
            tileNoise.clear();
            manager.beginSection();
            FeatureTile.Terrain terrain = fine ? this::blendedSample : this::pointSample;
            FeatureTile tile = new FeatureTile(
                originX,
                originZ,
                width,
                stride,
                mapFeatures,
                terrain,
                fine ? (x, z) -> terrain.sample(x, z).biome : manager::getBiomeDataAt);
            RwgVegetation.add(tile, seed, vegetationNoise);
            RwgModFeatures.add(tile, seed);
            RwgStructures.add(tile, seed);

            ArrayList<DhApiTerrainDataPoint> column = new ArrayList<>(8);
            bandedSurface.beginSection();
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < width; z++) {
                    int blockX = originX + x * stride + stride / 2;
                    int blockZ = originZ + z * stride + stride / 2;
                    FeatureTile.Sample sample = terrain.sample(blockX, blockZ);
                    bandedSurface.paint(terrain, blockX, blockZ, sample, -sample.river, fine);
                    writeColumn(data, column, x, z, bandedSurface.biome(), tile.column(x, z));
                }
            }
        }

        private FeatureTile.Sample pointSample(int x, int z) {
            float river = manager.getRiverStrength(x, z);
            float ocean = manager.getOceanValue(x, z);
            RealisticBiomeBase biome = manager.getBiomeDataAt(x, z, ocean);
            float height = biome.rNoise(vegetationNoise, cell, x, z, ocean, 1f, river + 1f);
            return new FeatureTile.Sample(manager.calculateRiver(x, z, river, height), biome, river);
        }

        private FeatureTile.Sample blendedSample(int x, int z) {
            int chunkX = x >> 4;
            int chunkZ = z >> 4;
            long key = ((long) chunkX << 32) | (chunkZ & 0xffffffffL);
            FeatureTile.Sample[] samples = tileNoise.get(key);
            if (samples == null) {
                float[] heights = generator.getNewNoise(manager, chunkX * 16, chunkZ * 16, biomes);
                samples = new FeatureTile.Sample[256];
                for (int bx = 0; bx < 16; bx++) {
                    for (int bz = 0; bz < 16; bz++) {
                        // RWG returns height and biome arrays with opposite strides.
                        int index = bx * 16 + bz;
                        samples[index] = new FeatureTile.Sample(
                            heights[index],
                            biomes[bz * 16 + bx],
                            manager.chunkRiver(index));
                    }
                }
                tileNoise.put(key, samples);
            }
            return samples[(x & 15) * 16 + (z & 15)];
        }

        private void writeColumn(IDhApiFullDataSource data, ArrayList<DhApiTerrainDataPoint> column, int x, int z,
            BiomeGenBase base, int[] overlay) {
            IDhApiBiomeWrapper biome = wrapped
                .computeIfAbsent(base, b -> DhApi.Delayed.wrapperFactory.getBiomeWrapper(new Object[] { b }, level));
            column.clear();
            int top = FeatureTile.WORLD_HEIGHT;
            int previous = stateAt(top - 1, overlay);
            for (int y = top - 2; y >= 0; y--) {
                if (overlay == null) y = bandedSurface.runBottom(y + 1) - 1;
                if (y < 0) break;
                int current = stateAt(y, overlay);
                if (current == previous) continue;
                addSpan(column, y + 1, top, previous, biome);
                top = y + 1;
                previous = current;
            }
            addSpan(column, 0, top, previous, biome);
            // DH's 1.7.10 retrieval queue considers FEATURES complete. Normal chunk ingestion supplies LIGHT.
            data.setApiDataPointColumn(x, z, EDhApiWorldGenerationStep.FEATURES, column);
        }

        private int stateAt(int y, int[] overlay) {
            if (overlay != null && overlay[y] != 0) return overlay[y];
            return bandedSurface.stateAt(y, stone, water, air);
        }

        private void addSpan(ArrayList<DhApiTerrainDataPoint> column, int bottom, int top, int state,
            IDhApiBiomeWrapper biome) {
            if (bottom >= top) return;
            IDhApiBlockStateWrapper block = blocks.get(state);
            if (block == null) {
                block = block(state);
                blocks.put(state, block);
            }
            column.add(DhApiTerrainDataPoint.create((byte) 0, 0, state == stone ? 0 : 15, bottom, top, block, biome));
        }
    }
}
