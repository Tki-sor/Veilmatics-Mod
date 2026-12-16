package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.SaddlePipeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/// The extra identity is an in-memory key only. No fake BlockPos enters
/// chunk lookups, packet coordinates, light sampling or the cutaway.
record SaddleGlass(BlockPos pos) {
    static final int ARCH = 1 << 27;

    /// Lower six bits: actually coupled ends. Next six: raised axis.
    static int geometry(BlockState state) {
        return SaddlePipeBlock.sockets(state) | SaddlePipeBlock.upper(state) << 6;
    }

    static Object key(BlockPos at, int geometry, Direction face) {
        return (geometry & (1 << (face.ordinal() + 6))) == 0 ? at : new SaddleGlass(at);
    }

    static int connected(int geometry, Object key) {
        int over = geometry >>> 6;
        return geometry & (key instanceof SaddleGlass ? over : ~over) & 63;
    }
}
