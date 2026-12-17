package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.KilnCycle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A passive drum points into exactly one furnace; two neighbors can
/// never both claim it. All timing, wood and heat stay at that furnace.
public final class KilnChamberBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    private static final Direction[] FACES = Direction.values();
    private static final VoxelShape SHELL = box(1, 1, 1, 15, 15, 15);

    public KilnChamberBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.DOWN));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHELL;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var face = context.getClickedFace().getOpposite();
        return defaultBlockState().setValue(FACING, face);
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    static int sockets(Level level, BlockPos center) {
        int mask = 0;
        for (var side : FACES) {
            var state = PowerCableBlock.loaded(level, center.relative(side));
            if (state != null && state.getBlock() instanceof KilnChamberBlock && state.getValue(FACING) == side.getOpposite())
                mask |= 1 << side.ordinal();
        }
        return mask;
    }

    private static @Nullable BlockPos attached(ServerLevel world, BlockPos pos, BlockState state) {
        var target = pos.relative(state.getValue(FACING));
        var base = PowerCableBlock.loaded(world, target);
        return base != null && base.getBlock() instanceof CharcoalKilnBlock ? target : null;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            var base = attached(server, pos, state);
            if (base != null && MachinePorts.permitted(actor, server, base)) MachinePortsMenu.open(actor, base);
            else actor.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var base = attached(level, pos, state);
        if (base == null) return Component.translatable(CharcoalKilnBlock.KEY + "detached");
        var unit = ProcessBuffer.get(level, base, false);
        int bit = 1 << state.getValue(FACING).getOpposite().ordinal();
        int size = 1 + Integer.bitCount(sockets(level, base));
        boolean included = unit != null && unit.kiln != null && (unit.kiln.sockets & bit) != 0;
        return Component.translatable(CharcoalKilnBlock.KEY + (included ? "seated" : "next"), size,
                KilnCycle.fullRate(size - 1));
    }
}
