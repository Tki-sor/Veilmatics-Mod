package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.HydraulicLift;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A frame attaches straight up from the pump. Trays point away from their mast,
/// so two branches that touch at the tip cannot share their return water.
public class HoistFrameBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final BooleanProperty END = BooleanProperty.create("end");
    public static final PlantShape RIG = new PlantShape(HydraulicLift.HEIGHT * (1 + HydraulicLift.PER_TIER),
            HydraulicLift.HEIGHT, state -> state.getBlock() instanceof HydroHoistBlock,
            state -> state.getBlock() instanceof HoistFrameBlock, HoistFrameBlock::joint);
    private static final VoxelShape MAST = box(1, 0, 1, 15, 16, 15);

    public HoistFrameBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(END, true));
    }

    static boolean mast(@Nullable BlockState state) {
        return state != null && state.getBlock() instanceof HoistFrameBlock && !(state.getBlock() instanceof Tray);
    }

    private static boolean joint(BlockState a, Direction side, BlockState b) {
        if (a.getBlock() instanceof HydroHoistBlock) return side == Direction.UP && mast(b);
        if (side.getAxis().isVertical()) return mast(a) && mast(b);
        if (a.getBlock() instanceof Balance) return mast(b) && a.getValue(Tray.FACING) == side.getOpposite();
        if (b.getBlock() instanceof Balance) return mast(a) && b.getValue(Tray.FACING) == side;
        if (mast(a)) return Tray.follows(b, side);
        if (mast(b)) return Tray.follows(a, side.getOpposite());
        var face = a.getValue(Tray.FACING);
        return side.getAxis() == face.getAxis() && Tray.follows(b, face);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(END);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return MAST;
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return preview(context.getLevel(), context.getClickedPos(), context.getClickedFace());
    }

    public @Nullable BlockState preview(Level level, BlockPos pos, Direction preferred) {
        for (int i = 1; i <= HydraulicLift.HEIGHT; i++) {
            var below = PowerCableBlock.loaded(level, pos.below(i));
            if (below == null) return null;
            if (below.getBlock() instanceof HydroHoistBlock)
                return defaultBlockState().setValue(END, !mast(PowerCableBlock.loaded(level, pos.above())));
            if (!mast(below)) return null;
        }
        return null;
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos otherPos, BlockState other, RandomSource random) {
        if (side == Direction.DOWN && !mast(other) && !(other.getBlock() instanceof HydroHoistBlock))
            return Blocks.AIR.defaultBlockState();
        return side == Direction.UP ? state.setValue(END, !mast(other)) : state;
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this) || this instanceof Tray && state.getValue(Tray.FACING) != old.getValue(Tray.FACING))
            RIG.changed(level, pos);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        RIG.changed(level, pos);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            var owner = RIG.read(server, pos).owner();
            if (player.isSecondaryUseActive() || owner == null || !MachinePortsMenu.open(actor, owner))
                actor.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var owner = RIG.read(level, pos).owner();
        var base = owner == null ? null : PowerCableBlock.loaded(level, owner);
        if (base != null && base.getBlock() instanceof HydroHoistBlock pump)
            return pump.readStatus(level, owner, base);
        return Component.translatable(HydroHoistBlock.KEY + "support");
    }

    /// A guided weight hangs directly from one tier. Never cantilever it on a return tray.
    public static final class Balance extends Tray {
        private static final VoxelShape RAIL = box(1, 0, 1, 15, 16, 15);

        public Balance(Properties properties) { super(properties); }

        @Override public @Nullable BlockState preview(Level level, BlockPos pos, Direction preferred) {
            if (preferred.getAxis().isHorizontal() && mast(PowerCableBlock.loaded(level, pos.relative(preferred.getOpposite()))))
                return defaultBlockState().setValue(FACING, preferred);
            Direction chosen = null;
            for (var side : Direction.Plane.HORIZONTAL) {
                if (!mast(PowerCableBlock.loaded(level, pos.relative(side.getOpposite())))) continue;
                if (chosen != null) return null;
                chosen = side;
            }
            return chosen == null ? null : defaultBlockState().setValue(FACING, chosen);
        }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return RAIL;
        }

        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                BlockPos pos, Direction side, BlockPos otherPos, BlockState other, RandomSource random) {
            return side == state.getValue(FACING).getOpposite() && !mast(other) ? Blocks.AIR.defaultBlockState() : state;
        }
    }

    public static class Tray extends HoistFrameBlock {
        public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
        private static final VoxelShape LONG = box(2, 2, 0, 14, 13, 16);
        private static final VoxelShape WIDE = box(0, 2, 2, 16, 13, 14);

        public Tray(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, END);
        }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return state.getValue(FACING).getAxis() == Direction.Axis.X ? WIDE : LONG;
        }

        static boolean follows(@Nullable BlockState state, Direction face) {
            return state != null && state.getBlock() instanceof Tray && !(state.getBlock() instanceof Balance)
                    && state.getValue(FACING) == face;
        }

        private static boolean supported(Level level, BlockPos pos, Direction side) {
            for (int i = 1; i <= HydraulicLift.REACH; i++) {
                var back = PowerCableBlock.loaded(level, pos.relative(side.getOpposite(), i));
                if (mast(back)) return true;
                if (!follows(back, side)) break;
            }
            return false;
        }

        @Override public @Nullable BlockState preview(Level level, BlockPos pos, Direction preferred) {
            Direction side = preferred.getAxis().isHorizontal() && supported(level, pos, preferred) ? preferred : null;
            if (side == null) for (var face : Direction.Plane.HORIZONTAL) {
                if (!supported(level, pos, face)) continue;
                if (side != null) return null;
                side = face;
            }
            if (side == null) return null;
            return defaultBlockState().setValue(FACING, side)
                    .setValue(END, !follows(PowerCableBlock.loaded(level, pos.relative(side)), side));
        }

        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                BlockPos pos, Direction side, BlockPos otherPos, BlockState other, RandomSource random) {
            var face = state.getValue(FACING);
            if (side == face.getOpposite() && !mast(other) && !follows(other, face))
                return Blocks.AIR.defaultBlockState();
            return side == face ? state.setValue(END, !follows(other, face)) : state;
        }

        @Override protected BlockState rotate(BlockState state, Rotation turn) {
            return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
        }

        @Override protected BlockState mirror(BlockState state, Mirror mirror) {
            return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
        }
    }
}
