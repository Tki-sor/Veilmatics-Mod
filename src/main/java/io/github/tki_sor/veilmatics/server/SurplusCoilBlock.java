package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A shunt on a charger, not another source or a second inlet.
/// All six mounts share the same charging path, energy and dispatch priority.
public final class SurplusCoilBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final String STATUS = "status.veilmatics.surplus_coil.";
    private static final Direction[] SIDES = Direction.values();
    private static final VoxelShape[] CASES = {
            box(2, 0, 2, 14, 8, 14), box(2, 8, 2, 14, 16, 14),
            box(2, 2, 0, 14, 14, 8), box(2, 2, 8, 14, 14, 16),
            box(0, 2, 2, 8, 14, 14), box(8, 2, 2, 16, 14, 14)
    };

    public SurplusCoilBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.DOWN).setValue(LIT, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CASES[state.getValue(FACING).get3DDataValue()];
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return layout(context.getLevel(), context.getClickedPos(), context.getClickedFace().getOpposite());
    }

    public BlockState layout(Level level, BlockPos pos, Direction back) {
        if (mount(level, pos.relative(back))) return defaultBlockState().setValue(FACING, back);
        for (var side : SIDES) {
            if (side != back && mount(level, pos.relative(side))) return defaultBlockState().setValue(FACING, side);
        }
        return defaultBlockState().setValue(FACING, back);
    }

    private static boolean mount(Level level, BlockPos origin) {
        var base = PowerCableBlock.loaded(level, origin);
        return base != null && host(base);
    }

    public static boolean host(BlockState base) {
        return base.getBlock() instanceof MoonResonatorBlock || base.getBlock() instanceof PowerAccumulatorBlock;
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                                Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        return side == state.getValue(FACING) && !host(neighbor)
                ? state.setValue(LIT, false) : state;
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    static boolean accepts(BlockState state) {
        return state.getBlock() instanceof RidgeTurbineBlock || state.getBlock() instanceof WindFootBlock || state.getBlock() instanceof SunwellBlock
                || state.getBlock() instanceof HeadRunnerBlock || SpanMastBlock.supplies(state);
    }

    /// Keep the mount mask for the duration of a single host stroke. A pole
    /// can query it again at the far end; do not save it across chunk reloads.
    static int mounts(ServerLevel level, BlockPos host) {
        int mask = 0;
        var cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < SIDES.length; i++) {
            var side = SIDES[i];
            var state = PowerCableBlock.loaded(level, cursor.setWithOffset(host, side));
            if (state != null && state.getBlock() instanceof SurplusCoilBlock
                    && state.getValue(FACING) == side.getOpposite()) mask |= 1 << i;
        }
        return mask;
    }

    static void indicate(ServerLevel level, BlockPos host, int mask) {
        display(level, host, mask, PowerCircuit.actualW(level, host) > 0, 0);
    }

    /// An accumulator can stop scheduling when it reaches the target. Only
    /// its lit coils need a final check after the current input window.
    static void charged(ServerLevel level, BlockPos host, int mask, int duration) {
        display(level, host, mask, true, duration);
    }

    private static void display(ServerLevel level, BlockPos host, int mask, boolean lit, int duration) {
        for (; mask != 0; mask &= mask - 1) {
            var side = SIDES[Integer.numberOfTrailingZeros(mask)];
            var pos = host.relative(side);
            var part = PowerCableBlock.loaded(level, pos);
            if (part != null && part.getBlock() instanceof SurplusCoilBlock
                    && part.getValue(FACING) == side.getOpposite() && part.getValue(LIT) != lit) {
                level.setBlock(pos, part.setValue(LIT, lit), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
                if (duration > 0) level.scheduleTick(pos, part.getBlock(), duration + 1);
            }
        }
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIT)) return;
        var host = pos.relative(state.getValue(FACING));
        var base = PowerCableBlock.loaded(level, host);
        if (base != null && base.getBlock() instanceof MoonResonatorBlock) return;
        int left = base != null && base.getBlock() instanceof PowerAccumulatorBlock
                ? PowerAccumulatorBlock.inputTicks(level, host) : 0;
        if (left > 0) level.scheduleTick(pos, this, left + 1);
        else level.setBlock(pos, state.setValue(LIT, false), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var host = pos.relative(state.getValue(FACING));
        var base = PowerCableBlock.loaded(level, host);
        if (base == null) return Component.translatable(STATUS + "unloaded");
        if (!host(base)) return Component.translatable(STATUS + "mount");
        int watts = base.getBlock() instanceof PowerAccumulatorBlock
                ? PowerAccumulatorBlock.inputW(level, host) : PowerCircuit.actualW(level, host);
        return watts > 0 ? Component.translatable(STATUS + "charging", EngineeringUnits.power(watts))
                : Component.translatable(STATUS + "idle",
                        ((PowerProbeItem.LocalReadout) base.getBlock()).readStatus(level, host, base));
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                          BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) player.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
}
