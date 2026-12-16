package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.phys.shapes.Shapes;

/// Checks direct sky above a machine, without waiting for light propagation or loading another chunk.
final class SkyExposure {
    private SkyExposure() {}

    static boolean above(Level level, BlockPos pos) {
        if (!level.dimensionType().hasSkyLight()) return false;
        int x = pos.getX(), z = pos.getZ(), sampleY = pos.getY() + 1;
        var chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
        if (chunk == null) return false;
        var sources = chunk.getSkyLightSources();
        if (sources != null) return sources.getLowestSourceY(x & 15, z & 15) <= sampleY;

        // Replacement light engines can omit the vanilla source cache. The real column still
        // follows the same vertical occlusion rules, including translucent or partial blocks.
        var heightmap = Heightmap.Types.WORLD_SURFACE;
        // The vanilla getter would prime an absent heightmap by visiting all 256 columns.
        // If a replacement omitted that cache too, still check only this bounded column.
        int top = chunk.hasPrimedHeightmap(heightmap) ? chunk.getHeight(heightmap, x, z) : chunk.getMaxY();
        if (top < sampleY) return true;
        var cursor = new BlockPos.MutableBlockPos(x, top, z);
        var upper = Blocks.AIR.defaultBlockState();
        for (int y = top; y >= sampleY; --y) {
            var lower = chunk.getBlockState(cursor.setY(y));
            if (stops(upper, lower)) return false;
            upper = lower;
        }
        return true;
    }

    static boolean stops(BlockState upper, BlockState lower) {
        return lower.getLightDampening() != 0 || Shapes.faceShapeOccludes(
                LightEngine.getOcclusionShape(upper, Direction.DOWN),
                LightEngine.getOcclusionShape(lower, Direction.UP));
    }
}
