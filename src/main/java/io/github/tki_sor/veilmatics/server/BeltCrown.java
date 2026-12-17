package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Exactly one head may use a flat belt as its work bed. It never owns a
/// second stack: the load stays on the belt until a real downstream handover.
public final class BeltCrown {
    private BeltCrown() {}

    static boolean goodBed(@Nullable BlockState bed) {
        return bed != null && bed.getBlock() instanceof TransportBlock.Belt
                && ConveyorGeometry.slope(bed) == TransportBlock.Slope.FLAT;
    }

    static boolean fits(BlockState head, @Nullable BlockState bed) {
        return head.getBlock() instanceof MergeGateBlock && bed != null && goodBed(bed)
                && head.getValue(TransportBlock.FACING) == TransportBlock.output(bed)
                || head.getBlock() instanceof SpurArmBlock && SpurArmBlock.fits(head, bed)
                || head.getBlock() instanceof RollStandBlock && RollStandBlock.fits(head, bed)
                || head.getBlock() instanceof CasingPressBlock && CasingPressBlock.fits(head, bed);
    }

    public static boolean centered(BlockGetter world, BlockPos at, BlockState bed) {
        return head(world, at, bed) != null;
    }

    public static @Nullable BlockState head(BlockGetter world, BlockPos at, BlockState bed) {
        if (!goodBed(bed)) return null;
        var head = world.getBlockState(at.above());
        /// An entry selector leaves the through lane and its curve unobstructed.
        return !(head.getBlock() instanceof MergeGateBlock) && fits(head, bed) ? head : null;
    }
}
