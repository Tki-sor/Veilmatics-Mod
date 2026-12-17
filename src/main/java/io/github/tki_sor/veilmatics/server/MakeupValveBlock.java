package io.github.tki_sor.veilmatics.server;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// The sleeve on a glass pipe sets the maximum fill for freshwater pumps on
/// this pressure line. Recovered water can still go all the way to the rim.
/// No transfer inventory or permanent tick: the existing pump survey reads
/// the dial on the same pass that finds the mouths and flow pickups.
public final class MakeupValveBlock extends Block implements PipeFitting.Support, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final EnumProperty<PipeStandBlock.Seat> SEAT = PipeStandBlock.SEAT;
    public static final IntegerProperty MARK = IntegerProperty.create("mark", 1, 3);
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateAll(Shapes.or(
            box(4, 5, 0, 12, 11, 2.5), box(2, 3, 2.5, 14, 13, 7), box(5, 5, 7, 11, 11, 9)));

    public MakeupValveBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.DOWN)
                .setValue(SEAT, PipeStandBlock.Seat.NONE).setValue(MARK, 2).setValue(POWERED, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SEAT, MARK, POWERED);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(state.getValue(FACING));
    }
    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    private static BlockState fit(BlockGetter level, BlockPos at, BlockState tube, Direction toward, BlockState shell) {
        return shell.setValue(SEAT, tube.getBlock() instanceof FluidPipeBlock
                ? PipeStandBlock.shoe(level, at, tube, toward) : PipeStandBlock.Seat.NONE);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        var level = ctx.getLevel();
        var pos = ctx.getClickedPos();
        var toward = ctx.getClickedFace().getOpposite();
        var at = pos.relative(toward);
        var tube = PowerCableBlock.loaded(level, at);
        if (tube == null || !(tube.getBlock() instanceof FluidPipeBlock || Conduits.is(tube))) {
            toward = toward.getOpposite();
            at = pos.relative(toward);
            tube = PowerCableBlock.loaded(level, at);
        }
        var shell = defaultBlockState().setValue(FACING, toward).setValue(POWERED, level.hasNeighborSignal(pos));
        return tube == null ? shell : fit(level, at, tube, toward, shell);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState before, boolean moved) {
        super.onPlace(state, level, pos, before, moved);
        if (!level.isClientSide() && (!before.is(this) || before.getValue(FACING) != state.getValue(FACING)))
            level.scheduleTick(pos, this, 1);
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader world, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        if (side != state.getValue(FACING)) return state;
        ticks.scheduleTick(pos, this, 1);
        return fit(world, other, neighbor, side, state);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
                                             @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && server.hasNeighborSignal(pos) != state.getValue(POWERED))
            server.scheduleTick(pos, this, 1);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var face = state.getValue(FACING);
        var at = pos.relative(face);
        var tube = PowerCableBlock.loaded(level, at);
        var next = state.setValue(POWERED, level.hasNeighborSignal(pos));
        if (tube != null) next = fit(level, at, tube, face, next);
        if (next != state && level.getBlockState(pos) == state) level.setBlock(pos, next, UPDATE_CLIENTS);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            if (!MachinePorts.permitted(actor, server, pos) || server.getBlockState(pos) != state)
                return InteractionResult.FAIL;
            int next = (state.getValue(MARK) + (player.isSecondaryUseActive() ? 1 : 0)) % 3 + 1;
            var changed = state.setValue(MARK, next);
            if (!server.setBlock(pos, changed, UPDATE_CLIENTS)) return InteractionResult.FAIL;
            actor.sendOverlayMessage(readStatus(server, pos, changed));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        String key = "status.veilmatics.makeup_valve.";
        var at = pos.relative(state.getValue(FACING));
        var tube = PowerCableBlock.loaded(level, at);
        int lane = LoomGauge.id(level, at, state.getValue(FACING).getOpposite());
        if (tube == null || !(tube.getBlock() instanceof FluidPipeBlock) && lane < 1)
            return Component.translatable(key + "mount");
        int mark = state.getValue(MARK);
        if (state.getValue(POWERED)) return Component.translatable(key + "bypass", mark * 25);
        var line = lane > 0 ? FluidLine.tapped(level, at, lane, false) : FluidLine.fromPipe(level, at);
        if (line.exhausted()) return Component.translatable("status.veilmatics.river_pump.pipe_limit");
        if (line.mark() < mark) return Component.translatable(key + "lower", mark * 25, line.mark() * 25);
        return LoomGauge.label(level, pos, state, Component.translatable(key + "setting", mark * 25));
    }
}
