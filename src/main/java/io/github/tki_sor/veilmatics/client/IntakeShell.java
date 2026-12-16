package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Add one pre-baked machine seat for each pipe arm that actually ends here. This runs
/// at chunk rebuild, not per frame. The server has already resolved the machine's port,
/// so a nearby closed pipe or a tube passing by the machine never gets an extra collar.
/// Keep the original model intact in the inventory and in context-free previews.
@SuppressWarnings("deprecation")
final class IntakeShell implements BlockStateModel {
    private static final Direction[] SIDES = Direction.values();
    private final BlockStateModel source;
    private final @Nullable BlockStateModelPart[] seats;
    private final int mask, flags;

    /// World-space faces indexed by Direction.ordinal(). A flush face can omit its seat.
    static BlockStateModel wrap(BlockStateModel original, @Nullable BlockStateModelPart[] parts) {
        if (parts.length != SIDES.length) throw new IllegalArgumentException("Expected six inlet faces");
        var shell = new IntakeShell(original, parts);
        return shell.mask == 0 ? original : shell;
    }

    private IntakeShell(BlockStateModel original, @Nullable BlockStateModelPart[] parts) {
        source = original;
        seats = parts.clone();
        int bits = 0, materials = 0;
        for (int i = 0; i < seats.length; i++) {
            var part = seats[i];
            if (part != null) {
                bits |= 1 << i;
                materials |= part.materialFlags();
            }
        }
        mask = bits;
        flags = materials;
    }

    @Override public void collectParts(BlockAndTintGetter world, BlockPos pos, BlockState state, RandomSource random,
                                       List<BlockStateModelPart> output) {
        if (world == null || pos == null) {
            source.collectParts(random, output);
            return;
        }
        source.collectParts(world, pos, state, random, output);
        var cursor = new BlockPos.MutableBlockPos();
        for (int bits = mask; bits != 0; bits &= bits - 1) {
            int index = Integer.numberOfTrailingZeros(bits);
            var side = SIDES[index];
            var neighbour = world.getBlockState(cursor.setWithOffset(pos, side));
            if (neighbour.getBlock() instanceof FluidPipeBlock &&
                    neighbour.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side.getOpposite())))
                output.add(seats[index]);
        }
    }

    @Override public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
        source.collectParts(random, output);
    }

    @Override public Material.Baked particleMaterial() { return source.particleMaterial(); }
    @Override public int materialFlags() { return source.materialFlags() | flags; }

    @Override public Material.Baked particleMaterial(BlockAndTintGetter world, BlockPos pos, BlockState state) {
        return source.particleMaterial(world, pos, state);
    }

    @Override public int materialFlags(BlockAndTintGetter world, BlockPos pos, BlockState state) {
        return source.materialFlags(world, pos, state) | flags;
    }
}
