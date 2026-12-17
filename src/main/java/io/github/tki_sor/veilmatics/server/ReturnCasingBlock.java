package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Castings connect locally. They own no fluid, inventory, ticker, or saved
/// graph: the assembled silhouette and the pressure survey use the same joints.
public final class ReturnCasingBlock extends Block implements PowerProbeItem.LocalReadout {
    private static final Direction[] SIDES = Direction.values();
    private static final VoxelShape[] SHAPES = shapes();

    public ReturnCasingBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    public static boolean fits(BlockState other, Direction side) {
        return ExhaustBank.body(other) || other.getBlock() instanceof ImpulseTurbineBlock
                || FinBankBlock.seated(other, side.getOpposite());
    }

    private static VoxelShape[] shapes() {
        var sleeve = Shapes.rotateAll(box(3,3,0,13,13,3));
        var shapes = new VoxelShape[64];
        shapes[0] = box(2.5,2.5,2.5,13.5,13.5,13.5);
        for (int mask = 1; mask < 64; mask++) {
            var side = SIDES[Integer.numberOfTrailingZeros(mask)];
            shapes[mask] = Shapes.or(shapes[mask & (mask - 1)], sleeve.get(side));
        }
        return shapes;
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        var cursor = new BlockPos.MutableBlockPos();
        int mask = 0;
        for (var side : SIDES) {
            if (fits(level.getBlockState(cursor.setWithOffset(pos, side)), side)) mask |= 1 << side.ordinal();
        }
        return SHAPES[mask];
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return ExhaustBank.inspect(level, pos).reading(level);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer actor)
            actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
}
