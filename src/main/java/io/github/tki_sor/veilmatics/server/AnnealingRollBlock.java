package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PowerWindow;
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
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A straight or corner of the annealing table. Only the outlet can hold
/// paid sheets; idle and intermediate lengths never tick.
public final class AnnealingRollBlock extends Block implements ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    /// Feed side relative to the outlet: 0 straight/unfed, 1 left, 2 right.
    /// The physical apron follows a real neighbour, never a decorative rail
    /// parked beside the table. Stored geometry has no ticker or renderer.
    public static final IntegerProperty APRON = IntegerProperty.create("apron", 0, 2);
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty HOOD = net.minecraft.world.level.block.state.properties.BooleanProperty.create("hood");
    private static final VoxelShape CASE = Shapes.or(
            Block.box(1, 0, 1, 15, 4, 15), Block.box(0, 4, 0, 16, 7, 16));

    private static final VoxelShape FRAMED = Shapes.or(CASE,
            box(1.45,7,1.45,2.55,16,2.55), box(13.45,7,1.45,14.55,16,2.55),
            box(1.45,7,13.45,2.55,16,14.55), box(13.45,7,13.45,14.55,16,14.55));

    public AnnealingRollBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(APRON, 0).setValue(HOOD,false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, APRON, HOOD);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return state.getValue(HOOD) ? FRAMED : CASE;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var state = defaultBlockState().setValue(FACING, context.getHorizontalDirection());
        return context.getLevel() instanceof ServerLevel server ? apron(server,context.getClickedPos(),state) : state;
    }

    static BlockState apron(ServerLevel level, BlockPos at, BlockState state) {
        var cover = PowerCableBlock.loaded(level,at.above());
        if (cover != null) state = state.setValue(HOOD,cover.getBlock() instanceof CoolingHoodBlock);
        var front = state.getValue(FACING);
        Direction inlet = null;
        for (var side : Direction.Plane.HORIZONTAL) {
            var near = at.relative(side);
            var neighbor = PowerCableBlock.loaded(level,near);
            if (neighbor == null) return state; // retain the last cut at an unloaded chunk edge
            if (!GlassTrain.feeds(level,near,neighbor,side.getOpposite(),null)) continue;
            if (side == front || inlet != null) return state.setValue(APRON,0);
            inlet = side;
        }
        return state.setValue(APRON,inlet == front.getCounterClockWise() ? 1 : inlet == front.getClockWise() ? 2 : 0);
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                              Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        if (side == Direction.UP) return state.setValue(HOOD,neighbor.getBlock() instanceof CoolingHoodBlock);
        return side.getAxis().isHorizontal() && level instanceof ServerLevel server ? apron(server,pos,state) : state;
    }

    static void reseat(ServerLevel level, BlockPos kiln, Direction face) {
        if (!face.getAxis().isHorizontal()) return;
        var at = kiln.relative(face);
        var roll = PowerCableBlock.loaded(level,at);
        if (roll == null || !(roll.getBlock() instanceof AnnealingRollBlock)) return;
        var next = apron(level,at,roll);
        if (next != roll) level.setBlock(at,next,Block.UPDATE_CLIENTS);
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        int entry = state.getValue(APRON);
        return rotate(state, mirror.getRotation(state.getValue(FACING))).setValue(APRON,
                mirror != Mirror.NONE && entry != 0 ? 3-entry : entry);
    }

    static void wake(ServerLevel level, BlockPos pos) {
        var roll = ProcessBuffer.get(level, pos, false);
        if (roll != null && roll.getBlockState().getBlock() instanceof AnnealingRollBlock table
                && roll.hatch != null && roll.hatch.loadedProduct())
            level.scheduleTick(pos, table, PowerWindow.TICKS);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var roll = ProcessBuffer.get(level, pos, false);
        if (roll == null || roll.hatch == null || roll.getBlockState() != state) return;
        if (level.isAreaLoaded(pos, 1)) roll.hatch.flush(level);
        wake(level, pos);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            if (player.isSecondaryUseActive() && MachinePorts.permitted(actor, server, pos)
                    && server.getBlockState(pos) == state) {
                var turn = apron(server,pos,rotate(state, Rotation.CLOCKWISE_90));
                if (server.setBlockAndUpdate(pos, turn)) wake(server, pos);
            } else actor.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var roll = ProcessBuffer.get(level, pos, false);
        var key = "status.veilmatics.annealing_roll.";
        if (roll != null && roll.hatch != null && roll.hatch.loadedProduct()) return Component.translatable(key + "queued");
        return Component.translatable(key + (level.hasNeighborSignal(pos) ? "pause" : "turn"));
    }
}
