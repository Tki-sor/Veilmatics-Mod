package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.PressBedTransferBlock;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/// The last flat belt and first fitted roller share one display position.
/// Actual server ownership and the paid roller phase are unchanged.
final class PressBedStockPath {
    private PressBedStockPath() {}
    // The .60-wide native plate must fit the .52-wide real roller clearance.
    static final float PLATE_SCALE=.85F;
    static final float BILLET_BELT_STOP=ConveyorMotion.terminal(3.5F/16F);
    static final float BILLET_FROM_CENTER=BILLET_BELT_STOP-.5F;

    static boolean takesFrom(BlockState seat,Direction outward){
        return seat.getBlock() instanceof PressBedTransferBlock
                &&seat.getValue(PressBedTransferBlock.FITTED)
                &&seat.getValue(PressBedTransferBlock.FACING)==outward
                &&!VoxelPlantBlock.joined(seat,outward)
                &&(seat.is(ContentRegistry.HALL_PRESS_INTAKE.get())
                    ||seat.getValueOrElse(PressBedTransferBlock.INBOUND,false));
    }
}
