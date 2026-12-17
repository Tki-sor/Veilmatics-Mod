package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.WireRun;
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
import net.minecraft.world.phys.shapes.Shapes;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/// The uncoiler is passive. Its arrow is a mechanical coupling: the
/// facing head and the mill behind that head must all lie on its axle.
public final class StripPayoffBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    private static final Direction[] FACES = Direction.values();
    private static final Map<Direction, VoxelShape> SHELL = Shapes.rotateAll(Shapes.or(
            box(1,0,1,4,2,15), box(12,0,1,15,2,15), box(3,0,13,13,2,15),
            box(1,2,5,4,10,13), box(12,2,5,15,10,13), box(4,4,4,12,13,13),
            box(3,3,0,13,6.5,3)));

    public StripPayoffBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.DOWN));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHELL.get(state.getValue(FACING));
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

    static Direction side(int bit) { return FACES[Integer.numberOfTrailingZeros(bit)]; }

    public static boolean fitted(Level level, BlockPos mill, Direction side) {
        var stand = PowerCableBlock.loaded(level, mill.relative(side, 2));
        return stand != null && stand.getBlock() instanceof StripPayoffBlock && stand.getValue(FACING) == side.getOpposite();
    }

    private static @Nullable BlockPos attached(ServerLevel world, BlockPos pos, BlockState state) {
        var to = state.getValue(FACING);
        var head = PowerCableBlock.loaded(world, pos.relative(to));
        if (head == null || !WindingHeadBlock.pointsAt(head, to)) return null;
        var target = pos.relative(to, 2);
        var base = PowerCableBlock.loaded(world, target);
        return base != null && base.getBlock() instanceof WireMillBlock ? target : null;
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
        if (base == null) return Component.translatable("status.veilmatics.strip_payoff.detached");
        var unit = ProcessBuffer.get(level, base, false);
        int bit = 1 << state.getValue(FACING).getOpposite().ordinal();
        boolean active = unit != null && unit.mode() == ProcessBuffer.RUNNING && WireRun.payingOff(unit.recipe())
                && (WireRun.active(unit.recipe()) & bit) != 0;
        return Component.translatable("status.veilmatics.strip_payoff." + (active ? "working" : "ready"));
    }
}
