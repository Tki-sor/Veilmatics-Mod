package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/// A carriage can only cross when the two physical drive tracks meet. Casing
/// adjacency alone can join the machine's structure, but cannot move a tool.
public interface TraverseTrack {
    boolean leads(BlockState state,Direction face);

    static boolean joins(BlockState near,Direction toward,BlockState far) {
        return near.getBlock() instanceof TraverseTrack a && far.getBlock() instanceof TraverseTrack b
                && a.leads(near,toward) && b.leads(far,toward.getOpposite())
                && VoxelPlantBlock.structuralJoint(near,toward,far);
    }
}
