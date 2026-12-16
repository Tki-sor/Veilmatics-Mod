package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.ValleyTerrain.*;
import static net.minecraft.world.level.block.Blocks.*;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.StructureSet;

/// Dedicated generator for the explicit valley workshop. It cannot be selected
/// by the frontier preset, and serializes independently of industrial survival.
public final class ValleyGenerator extends ChunkGenerator {
    public static final MapCodec<ValleyGenerator> CODEC = RecordCodecBuilder.mapCodec(i ->
            i.group(RegistryOps.retrieveGetter(Registries.BIOME)).apply(i, i.stable(ValleyGenerator::new)));
    public static final BlockPos START = new BlockPos(QUAY - 4, LOWER + 1, ROPE + 2);

    public ValleyGenerator(HolderGetter<Biome> biomes) {
        super(new FixedBiomeSource(biomes.getOrThrow(Biomes.MEADOW)), ignored -> BiomeGenerationSettings.EMPTY);
    }

    @Override protected MapCodec<ValleyGenerator> codec() { return CODEC; }
    @Override public int getMinY() { return -64; }
    @Override public int getGenDepth() { return 384; }
    @Override public int getSeaLevel() { return RIVER_LEVEL + 1; }
    @Override public ChunkPos getOrigin(RandomState state) { return ChunkPos.containing(START); }
    @Override public int getSpawnHeight(LevelHeightAccessor level) { return START.getY(); }

    @Override
    public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState random, long seed) {
        return ChunkGeneratorStructureState.createForFlat(random, seed, getOrigin(random), getBiomeSource(), Stream.empty());
    }

    @Override public void createReferences(WorldGenLevel world, StructureManager manager, ChunkAccess chunk) {}
    @Override public void applyBiomeDecoration(WorldGenLevel world, ChunkAccess chunk, StructureManager manager) {}
    @Override public void spawnOriginalMobs(WorldGenRegion region) {}
    @Override public void addDebugScreenInfo(BiConsumer<String, String> info, RandomState state, BlockPos pos, SamplerContext context) {}

    @Override
    public int getFirstFreeHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        int h = surface(x, z);
        if (type != Heightmap.Types.OCEAN_FLOOR && type != Heightmap.Types.OCEAN_FLOOR_WG)
            h = Math.max(h, RIVER_LEVEL);
        return Math.clamp(h + 1, level.getMinY(), level.getMaxY() + 1);
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        int top = surface(x, z);
        var column = new NoiseColumn(level.getMinY(), level.getHeight());
        for (int y = level.getMinY(); y <= Math.min(level.getMaxY(), Math.max(top, RIVER_LEVEL)); y++) {
            if (y <= top) column.setSolid(y);
            else column.setFluid(y, WATER.defaultBlockState());
        }
        return column;
    }

    @Override
    public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState random,
              StructureManager structures, WorldGenRegion region, Set<Holder<Biome>> biomes) {
        int[] heights = new int[256];
        int low = Integer.MAX_VALUE, high = RIVER_LEVEL;
        int ox = chunk.getPos().getMinBlockX(), oz = chunk.getPos().getMinBlockZ();
        for (int i = 0; i < 256; i++) {
            int h = surface(ox + (i & 15), oz + (i >> 4));
            heights[i] = h;
            low = Math.min(low, h);
            high = Math.max(high, h);
        }
        IndustrialGenerator.fillStrata(chunk, heights, low, high);
        dress(chunk, heights, ox, oz);
        return CompletableFuture.completedFuture(chunk);
    }

    private static void set(ChunkAccess chunk, int x, int y, int z, BlockState state) {
        chunk.getSection(chunk.getSectionIndex(y)).setBlockState(x & 15, y & 15, z & 15, state, false);
    }

    private static void dress(ChunkAccess chunk, int[] heights, int ox, int oz) {
        var tile = ContentRegistry.MILL_FLOOR.get().defaultBlockState();
        var hatch = ContentRegistry.BAY_PANEL.get().defaultBlockState();
        for (int i = 0; i < 256; i++) {
            int x = ox + (i & 15), z = oz + (i >> 4), y = heights[i];
            if (upper(x, z) || lower(x, z)) {
                // Alignment is local to each apron. Quiet squares under the
                // transport lanes, larger stamped access hatches on each side.
                boolean broad = x >= 0 && x < 20 && ((z >= -10 && z < -6) || (z >= -2 && z < 2))
                        || x >= 20 && x < 32 && z >= -16 && z < 10
                        || x >= -42 && x < -36 && z >= -10 && z < 6;
                set(chunk, x, y, z, broad ? hatch.setValue(BayPanelBlock.CORNER, BayPanelBlock.grid(x, z)) : tile);
                for (int j = 1; j <= 3; j++) set(chunk, x, y - j, z, STONE.defaultBlockState());
                continue;
            }

            long h = IndustrialTerrain.hash(SEED, x, z);
            if (y < RIVER_LEVEL + 2) {
                if ((h & 7) == 0) set(chunk, x, y, z, ANDESITE.defaultBlockState());
                continue;
            }
            if (y > 99) {
                set(chunk, x, y, z, (y > 106 + (int) (h & 3) ? SNOW_BLOCK : STONE).defaultBlockState());
                continue;
            }
            if (y > 76 && (surface(x + 1, z) < y - 1 || surface(x, z + 1) < y - 1)) {
                for (int j = 0; j < 4; j++) {
                    var layer = Math.floorMod(y - j + x / 7 + z / 15, 9);
                    set(chunk, x, y - j, z, (layer < 2 ? TUFF : layer < 6 ? STONE : ANDESITE).defaultBlockState());
                }
            } else if (!clearSite(x, z) && (h & 15) < 4) {
                var herb = (h & 511) == 0 ? AZURE_BLUET : (h & 16) == 0 ? FERN : SHORT_GRASS;
                set(chunk, x, y + 1, z, herb.defaultBlockState());
            }
        }
        pines(chunk, heights, ox, oz);
    }

    /// Each chunk replays the few canopy samples overlapping its own edge.
    /// No reads force a neighbour, even when a tree spans four chunks.
    private static void pines(ChunkAccess chunk, int[] heights, int ox, int oz) {
        var needles = SPRUCE_LEAVES.defaultBlockState();
        var pos = new BlockPos.MutableBlockPos();
        for (int gx = Math.floorDiv(ox - 2, 6) * 6; gx <= ox + 17; gx += 6)
            for (int gz = Math.floorDiv(oz - 2, 6) * 6; gz <= oz + 17; gz += 6) {
                long sample = IndustrialTerrain.hash(SEED + 305, gx, gz);
                int x = gx + 1 + (int) (sample & 3), z = gz + 1 + (int) ((sample >>> 2) & 3);
                if (clearSite(x, z) || (sample & 48) == 0 || x < ox - 2 || z < oz - 2) continue;
                int y = surface(x, z);
                if (y < 65 || y > 96 || Math.abs(y - surface(x - 1, z)) > 1 || Math.abs(y - surface(x, z - 1)) > 1) continue;
                int tip = y + 6 + (int) ((sample >>> 8) & 3);
                if (x >= ox && x < ox + 16 && z >= oz && z < oz + 16) {
                    set(chunk, x, y, z, DIRT.defaultBlockState());
                    for (int j = y + 1; j < tip; j++) set(chunk, x, j, z, SPRUCE_LOG.defaultBlockState());
                }
                for (int j = tip; j >= y + 3; j--) {
                    int radius = j == tip ? 0 : j >= tip - 2 || ((tip - j) & 1) == 0 ? 1 : 2;
                    for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
                        int px = x + dx, pz = z + dz, d = Math.abs(dx) + Math.abs(dz);
                        if (px < ox || pz < oz || px >= ox + 16 || pz >= oz + 16
                                || d > radius + (radius > 1 ? 1 : 0) || clearSite(px, pz)
                                || j <= heights[(px & 15) + 16 * (pz & 15)] || !chunk.getBlockState(pos.set(px, j, pz)).isAir())
                            continue;
                        set(chunk, px, j, pz, needles.setValue(LeavesBlock.DISTANCE, Math.max(1, d)));
                    }
                }
            }
    }
}
