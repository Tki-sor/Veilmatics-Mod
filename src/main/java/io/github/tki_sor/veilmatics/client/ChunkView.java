package io.github.tki_sor.veilmatics.client;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;

/// ClientLevel reports missing terrain as air. Do not mistake it for
/// an open circuit, a released clutch or space to place a machine.
final class ChunkView {
    private ChunkView() {}

    static boolean loaded(Level level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getChunkSource().hasChunk(
                SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
    }

    /// The footprint is in blocks. A two-block signal check visits at most four chunks.
    static boolean loaded(Level level, BlockPos pos, int radius) {
        if (!level.isInWorldBounds(pos)) return false;
        var chunks = level.getChunkSource();
        int x0 = SectionPos.blockToSectionCoord(pos.getX() - radius);
        int x1 = SectionPos.blockToSectionCoord(pos.getX() + radius);
        int z0 = SectionPos.blockToSectionCoord(pos.getZ() - radius);
        int z1 = SectionPos.blockToSectionCoord(pos.getZ() + radius);
        for (int x = x0; x <= x1; ++x) {
            for (int z = z0; z <= z1; ++z) {
                if (!chunks.hasChunk(x, z)) return false;
            }
        }
        return true;
    }
}
