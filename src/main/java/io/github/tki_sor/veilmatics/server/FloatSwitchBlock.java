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
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Two adjustable level stops. The sensing shoe deliberately cannot power
/// the measured chamber: a high trip can halt a pump without locking its tank.
public final class FloatSwitchBlock extends Block implements EntityBlock, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final Map<Direction, VoxelShape> SHAPE = Shapes.rotateAll(Shapes.or(
            box(4, 1, 0, 12, 15, 2), box(2, 1, 2, 14, 15, 6), box(4, 1, 6, 12, 15, 7)));

    public FloatSwitchBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(POWERED, false));
    }
    @Override public FloatSwitch newBlockEntity(BlockPos pos, BlockState state) {
        return new FloatSwitch(pos, state);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, POWERED);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE.get(state.getValue(FACING));
    }
    @Override protected BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    public static boolean accepts(BlockState state) {
        return state.getBlock() instanceof WaterworksBlock.Core || state.getBlock() instanceof WaterworksBlock.Glass
                || state.getBlock() instanceof ProcessBuffer.Host host && host.tankCapacity() > 0;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var face = context.getClickedFace().getOpposite();
        var at = context.getClickedPos().relative(face);
        var state = PowerCableBlock.loaded(context.getLevel(), at);
        if (state == null || !accepts(state)) face = face.getOpposite();
        return defaultBlockState().setValue(FACING, face);
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        if (side == state.getValue(FACING)) ticks.scheduleTick(pos, this, 1);
        return state;
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof FloatSwitch meter) meter.refresh(level, false);
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }
    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                             @Nullable Direction direction) {
        return direction != null && direction != state.getValue(FACING).getOpposite();
    }
    @Override protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(POWERED) ? 15 : 0;
    }
    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return direction == state.getValue(FACING).getOpposite() ? 0 : ownSignal(state, level, pos);
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof FloatSwitch meter ? meter.signal() : 0;
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (ComparatorOutput.canNotify(level, pos)) ComparatorOutput.update(level, pos, this);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server
                && server.getBlockEntity(pos) instanceof FloatSwitch meter) {
            if (!FloatSwitchMenu.open(actor, meter)) return InteractionResult.FAIL;
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof FloatSwitch meter ? meter.reading()
                : Component.translatable("float_switch.veilmatics.missing");
    }
}
