package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.StructureSet;

/** An overworld generator selected only by the industrial preset. WorldOptions owns the seed. */
public final class IndustrialGenerator extends ChunkGenerator {
    public static final MapCodec<IndustrialGenerator> CODEC = RecordCodecBuilder.mapCodec(i ->
            i.group(RegistryOps.retrieveGetter(Registries.BIOME)).apply(i, i.stable(IndustrialGenerator::new)));
    private static final int WATER = 62;
    private final Regions regions;

    private IndustrialGenerator(HolderGetter<Biome> biomes) { this(new Regions(biomes)); }

    private IndustrialGenerator(Regions regions) {
        super(regions, ignored -> BiomeGenerationSettings.EMPTY);
        this.regions = regions;
    }

    public static IndustrialGenerator create(HolderGetter<Biome> biomes, long seed) {
        IndustrialGenerator generator = new IndustrialGenerator(biomes);
        generator.regions.seed = seed;
        return generator;
    }

    public static int surface(long seed, int x, int z) { return IndustrialTerrain.surface(seed, x, z); }
    public static boolean forest(long seed, int x, int z) { return IndustrialTerrain.forest(seed, x, z); }
    private record SpawnCache(long seed, BlockPos pos) {}
    private static final ThreadLocal<SpawnCache> START = new ThreadLocal<>();

    public static BlockPos spawn(long seed) {
        SpawnCache last = START.get();
        if (last != null && last.seed == seed) return last.pos;
        var p = IndustrialTerrain.locate(seed);
        BlockPos pos = new BlockPos(p.x(), p.y(), p.z());
        START.set(new SpawnCache(seed, pos));
        return pos;
    }

    @Override protected MapCodec<IndustrialGenerator> codec() { return CODEC; }
    @Override public int getMinY() { return -64; }
    @Override public int getGenDepth() { return 384; }
    @Override public int getSeaLevel() { return WATER + 1; }
    @Override public ChunkPos getOrigin(RandomState state) { return ChunkPos.containing(spawn(state.seed())); }
    @Override public int getSpawnHeight(LevelHeightAccessor level) { return spawn(regions.seed).getY(); }

    @Override
    public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState state, long levelSeed) {
        regions.seed = state.seed();
        return ChunkGeneratorStructureState.createForFlat(state, levelSeed, getOrigin(state), regions, Stream.empty());
    }

    @Override public void createReferences(WorldGenLevel world, StructureManager manager, ChunkAccess chunk) {}
    @Override public void applyBiomeDecoration(WorldGenLevel world, ChunkAccess chunk, StructureManager manager) {}
    @Override public void spawnOriginalMobs(WorldGenRegion region) {}
    @Override public void addDebugScreenInfo(BiConsumer<String, String> facts, RandomState state, BlockPos pos, SamplerContext context) {}

    // Surface biomes are columnar. Sample each horizontal location once, then copy
    // the section palette so neighboring sections never share mutable state.
    @Override
    public CompletableFuture<ChunkAccess> createNoiseBiomes(RandomState state, Blender blender, ProtoChunk chunk,
                                                             PalettedContainerFactory factory) {
        int ox = chunk.getPos().getMinBlockX(), oz = chunk.getPos().getMinBlockZ();
        var columns = new java.util.ArrayList<Holder<Biome>>(16);
        for (int i = 0; i < 16; i++) {
            columns.add(regions.at(state.seed(), ox + (i & 3) * 4, oz + (i >> 2) * 4));
        }
        chunk.fillNoiseBiomesFromNoise(factory, (x, y, z) -> columns.get((x & 3) + (z & 3) * 4));
        return CompletableFuture.completedFuture(chunk);
    }

    @Override
    public CompletableFuture<ChunkAccess> createBiomes(NoiseBiomeResolver resolver, RandomState state, ChunkAccess chunk) {
        int ox = chunk.getPos().getMinBlockX(), oz = chunk.getPos().getMinBlockZ();
        var first = regions.at(state.seed(), ox, oz);
        var palette = chunk.getSection(0).getBiomes().recreate(first, 0);
        for (int i = 1; i < 256; i++) {
            int x = i & 15, z = i >> 4;
            var biome = regions.at(state.seed(), ox + x, oz + z);
            if (biome != first) {
                for (int y = 0; y < 16; y++) palette.setUnchecked(x, y, z, biome);
            }
        }
        for (int i = 0; i < chunk.getSections().length; i++) {
            chunk.getSections()[i] = new LevelChunkSection(chunk.getSection(i).getStates(), palette.copy());
        }
        return CompletableFuture.completedFuture(chunk);
    }

    @Override
    public int getFirstFreeHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState state) {
        int y = surface(state.seed(), x, z);
        if (type != Heightmap.Types.OCEAN_FLOOR && type != Heightmap.Types.OCEAN_FLOOR_WG) y = Math.max(y, IndustrialTerrain.waterline(state.seed(),x,z));
        return Math.clamp(y + 1, level.getMinY(), level.getMaxY() + 1);
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState state) {
        int top = surface(state.seed(), x, z), water=IndustrialTerrain.waterline(state.seed(),x,z);
        NoiseColumn column = new NoiseColumn(level.getMinY(), level.getHeight());
        for (int y = level.getMinY(); y <= Math.min(level.getMaxY(), Math.max(top, water)); y++) {
            if (y <= top) column.setSolid(y);
            else column.setFluid(y, Blocks.WATER.defaultBlockState());
        }
        return column;
    }

    @Override
    public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState state,
            StructureManager manager, WorldGenRegion region, Set<Holder<Biome>> biomes) {
        int[] heights = new int[256], waters=new int[256];
        int low = Integer.MAX_VALUE, high = WATER;
        int ox = chunk.getPos().getMinBlockX(), oz = chunk.getPos().getMinBlockZ();
        for (int i = 0; i < 256; i++) {
            int h = surface(state.seed(), ox + (i & 15), oz + (i >> 4));
            heights[i] = h;waters[i]=IndustrialTerrain.waterline(state.seed(),ox+(i&15),oz+(i>>4));
            low = Math.min(low, h);
            high = Math.max(high, Math.max(h,waters[i]));
        }
        fillStrata(chunk, heights, waters, low, high);
        IndustrialFeatures.decorate(chunk, state.seed(), heights);
        return CompletableFuture.completedFuture(chunk);
    }

    /// Shared stone and water layers; decoration remains local to each preset.
    static void fillStrata(ChunkAccess chunk,int[] heights,int low,int high){fillStrata(chunk,heights,null,low,high);}
    private static void fillStrata(ChunkAccess chunk, int[] heights, int[] waters,int low, int high) {
        for (int base = chunk.getMinY(); base <= Math.min(high, chunk.getMaxY()); base += 16) {
            int index = chunk.getSectionIndex(base);
            LevelChunkSection section = chunk.getSection(index);
            BlockState rock = (base < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState();
            // Uniform rock sections need one palette entry, not 4096 synchronized writes.
            var palette = section.getStates().recreate(base + 15 < low - 3 ? rock : Blocks.AIR.defaultBlockState(), 0);
            if (base == chunk.getMinY()) {
                for (int i = 0; i < 256; i++) palette.setUnchecked(i & 15, 0, i >> 4, Blocks.BEDROCK.defaultBlockState());
            }
            if (base + 15 >= low - 3) {
                for (int i = 0; i < 256; i++) {
                    int h = heights[i], water=waters==null?WATER:waters[i];
                    for (int y = base; y < base + 16 && y <= Math.max(h, water); y++) {
                        BlockState block = y > h ? Blocks.WATER.defaultBlockState() : y < h - 3 ? rock
                                : h <= water+1 ? Blocks.GRAVEL.defaultBlockState()
                                : y == h ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState();
                        palette.setUnchecked(i & 15, y & 15, i >> 4, block);
                    }
                }
            }
            chunk.getSections()[index] = new LevelChunkSection(palette, section.getBiomes());
        }
    }

    public static final class Regions extends BiomeSource {
        public static final MapCodec<Regions> CODEC = RecordCodecBuilder.mapCodec(i ->
                i.group(RegistryOps.retrieveGetter(Registries.BIOME)).apply(i, i.stable(Regions::new)));
        private final Holder<Biome> plains, forest, river;
        private volatile long seed;

        private Regions(HolderGetter<Biome> biomes) {
            plains = biomes.getOrThrow(Biomes.PLAINS);
            forest = biomes.getOrThrow(Biomes.FOREST);
            river = biomes.getOrThrow(Biomes.RIVER);
        }

        @Override protected MapCodec<Regions> codec() { return CODEC; }
        @Override protected Stream<Holder<Biome>> collectPossibleBiomes() { return Stream.of(plains, forest, river); }
        @Override public NoiseBiomeResolver createResolver(Climate.Sampler sampler) {
            long key = seed;
            return (x, y, z) -> at(key, x * 4, z * 4);
        }

        private Holder<Biome> at(long key, int x, int z) {
            if (surface(key, x, z) <= 63) return river;
            return forest(key, x, z) ? forest : plains;
        }
    }
}
