package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A gravity feeder above the tundish. The remaining charge belongs to
/// the casting bed, so dismantling or moving a head cannot multiply fuel.
public final class CarbonHeadBlock extends Block implements PowerProbeItem.LocalReadout {
    private static final VoxelShape HEAD = box(2, 0, 2, 14, 10, 14);

    public CarbonHeadBlock(Properties properties) {
        super(properties);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return HEAD;
    }

    private static boolean fitted(ServerLevel world, BlockPos pos) {
        var state = PowerCableBlock.loaded(world, pos.below());
        return state != null && state.getBlock() instanceof ContinuousCasterBlock;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server
                && (!fitted(server, pos) || !MachinePorts.permitted(actor, server, pos.below())
                || !MachinePortsMenu.open(actor, pos.below())))
            actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return fitted(level, pos) ? ContinuousCasterBlock.status(level, pos.below())
                : Component.translatable(ContinuousCasterBlock.KEY + "cap");
    }
}
