package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.BeltCrown.goodBed;

import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// The bed is the only carrier. Its last successful entry is also the turn marker.
public final class MergeGateBlock extends Block implements PowerProbeItem.LocalReadout {
    private static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Mode> MODE = EnumProperty.create("mode", Mode.class);
    private static final String KEY = "status.veilmatics.merge_gate.";
    private static final VoxelShape FRAME = Shapes.or(
            box(1, 0, 1, 4, 4, 4), box(12, 0, 1, 15, 4, 4), box(1, 2, 1, 15, 4, 5),
            box(5, 2, 4, 11, 5, 10));
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(FRAME);

    public enum Mode implements StringRepresentable {
        FAIR, REAR, LEFT, RIGHT;

        @Override public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }

        @Nullable Direction priority(Direction front) {
            return switch (this) {
                case FAIR -> null;
                case REAR -> front.getOpposite();
                case LEFT -> front.getCounterClockWise();
                case RIGHT -> front.getClockWise();
            };
        }
    }

    public MergeGateBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(MODE, Mode.FAIR));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, MODE);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var bed = PowerCableBlock.loaded(level, pos.below());
        if (bed == null || !goodBed(bed) || BeltLayout.inHoistWay(level, pos)) return null;
        return defaultBlockState().setValue(FACING, TransportBlock.output(bed));
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return goodBed(level.getBlockState(pos.below()));
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        if (side != Direction.DOWN) return state;
        return goodBed(neighbor) ? state.setValue(FACING, TransportBlock.output(neighbor)) : Blocks.AIR.defaultBlockState();
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        var mode = state.getValue(MODE);
        return rotate(state, mirror.getRotation(state.getValue(FACING))).setValue(MODE,
                mode == Mode.LEFT ? Mode.RIGHT : mode == Mode.RIGHT ? Mode.LEFT : mode);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                        Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || player.isSecondaryUseActive() && !player.getOffhandItem().isEmpty())
            return InteractionResult.PASS;
        if (player.level() != level || !player.mayBuild() || player.isSpectator()
                || !player.isWithinBlockInteractionRange(pos, 0) || !level.mayInteract(player, pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!TransportBlockEntity.available(server, pos) || server.getBlockState(pos) != state)
                return InteractionResult.FAIL;
            var next = player.isSecondaryUseActive() ? state.setValue(MODE, Mode.FAIR) : state.cycle(MODE);
            if (next != state && !server.setBlockAndUpdate(pos, next)) return InteractionResult.FAIL;
            server.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .36F, .7F + .12F * next.getValue(MODE).ordinal());
            player.sendOverlayMessage(readStatus(server, pos, next));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var from = state.getValue(MODE).priority(state.getValue(FACING));
        if (from == null) return Component.translatable(KEY + "fair");
        return Component.translatable(KEY + "first",
                Component.translatable("machine_ports.veilmatics.world." + from.getSerializedName()));
    }

    enum Turn { NORMAL, WAIT, SHARE, FIRST }

    /// Only compare arrivals, not loads still in transit. No slot is reserved while a lane is empty.
    static Turn turn(ServerLevel level, BlockPos bed, Direction front, Direction entry, Direction last) {
        var head = level.getBlockState(bed.above());
        if (!(head.getBlock() instanceof MergeGateBlock)) return Turn.NORMAL;
        var first = head.getValue(MODE).priority(front);
        if (first == entry) return Turn.FIRST;
        if (first != null && queued(level, bed, first)) return Turn.WAIT;
        var side = last.getAxis().isHorizontal() ? last : front;
        for (side = side.getClockWise(); side != entry; side = side.getClockWise()) {
            if (side != front && side != first && queued(level, bed, side)) return Turn.WAIT;
        }
        return Turn.SHARE;
    }

    /// A switching arm can choose another exit and a roll stand may still need power.
    /// Neither can claim a turn on behalf of a part it has not released.
    private static boolean queued(ServerLevel level, BlockPos bed, Direction side) {
        var at = bed.relative(side);
        if (!TransportBlockEntity.available(level, at)) return false;
        if (level.isEmptyBlock(at)) {
            at = at.below();
            if (!TransportBlockEntity.available(level, at)) return false;
        }
        if (!(TransportBlockEntity.present(level, at) instanceof TransportBlockEntity belt)
                || !belt.waitingForOutput(level.getGameTime())) return false;
        var state = belt.getBlockState();
        var flow = side.getOpposite();
        return state.getBlock() instanceof TransportBlock.Belt && TransportBlock.output(state) == flow
                && ConveyorGeometry.outlet(at, flow, ConveyorGeometry.slope(state)).equals(bed)
                && (goodBed(state) ? !BeltCrown.centered(level, at, state) : level.isEmptyBlock(at.above()));
    }
}
