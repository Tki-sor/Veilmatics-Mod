package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.SpanLoss;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Two straight runs through one cell. AXIS is the blank face pair, not
/// the wire direction. A feed entering on X may leave only on X.
/// Only the two little gauges are persisted; charge is not stored here.
public final class WireBridgeBlock extends RotatedPillarBlock implements PowerProbeItem.LocalReadout {
    private static final String KEY = "status.veilmatics.wire_bridge.";
    public static final IntegerProperty OVER = IntegerProperty.create("over", 0, 4);
    public static final IntegerProperty UNDER = IntegerProperty.create("under", 0, 4);
    private static final Direction[] SIDES = Direction.values();
    private static final VoxelShape EAST = box(0, 6, 6, 16, 10, 10);
    private static final VoxelShape SOUTH = box(6, 6, 0, 10, 10, 16);
    private static final VoxelShape RISER = box(6, 0, 6, 10, 16, 10);
    private static final Map<Direction.Axis, VoxelShape> BODIES = Map.of(
            Direction.Axis.Y, Shapes.or(EAST, SOUTH, box(2, 4, 3, 14, 14, 13)),
            Direction.Axis.Z, Shapes.or(EAST, RISER, box(2, 3, 2, 14, 13, 12)),
            Direction.Axis.X, Shapes.or(SOUTH, RISER, box(4, 3, 2, 14, 13, 14)));

    public WireBridgeBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.Y).setValue(OVER, 0).setValue(UNDER, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(OVER, UNDER);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODIES.get(state.getValue(AXIS));
    }

    public static boolean allows(BlockState state, Direction face) {
        return state.getValue(AXIS) != face.getAxis();
    }

    public static Direction.Axis rail(BlockState state, boolean lower) {
        var normal = state.getValue(AXIS);
        if (lower) return normal == Direction.Axis.Y ? Direction.Axis.Z : Direction.Axis.Y;
        return normal == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
    }

    public static boolean lower(BlockState state, Direction side) {
        return side.getAxis() == rail(state, true);
    }

    /// Prefer existing contacts to player facing. On an empty site lay
    /// the bridge flat; when clipping onto one riser use an east-west arch.
    public static BlockState align(Level level, BlockPos pos, BlockState state) {
        int x = 0, y = 0, z = 0;
        var probe = new BlockPos.MutableBlockPos();
        for (var side : SIDES) {
            probe.setWithOffset(pos, side);
            var other = PowerCableBlock.loaded(level, probe);
            if (other == null || !PowerCableBlock.connects(level, probe, side, other)) continue;
            switch (side.getAxis()) {
                case X -> x++;
                case Y -> y++;
                case Z -> z++;
            }
        }
        var blank = y <= x && y <= z ? Direction.Axis.Y : z <= x ? Direction.Axis.Z : Direction.Axis.X;
        return state.setValue(AXIS, blank);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return align(context.getLevel(), context.getClickedPos(), defaultBlockState());
    }

    private static int signal(BlockState state) {
        return Math.min(15, 2 * (state.getValue(OVER) + state.getValue(UNDER)));
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return signal(state);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (signal(state) != 0) ComparatorOutput.update(level, pos, this);
    }

    static void paid(ServerLevel level, BlockPos pos, BlockState state) {
        if (!level.getBlockTicks().hasScheduledTick(pos, state.getBlock()))
            level.scheduleTick(pos, state.getBlock(), 1);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int over = SpanLoss.band(PowerCircuit.laneW(level, pos, false));
        int under = SpanLoss.band(PowerCircuit.laneW(level, pos, true));
        var next = state.setValue(OVER, over).setValue(UNDER, under);
        if (next != state && level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)
                && signal(next) != signal(state)) ComparatorOutput.update(level, pos, this);
        if (over + under > 0) level.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    private static Component axis(BlockState state, boolean lower) {
        return Component.translatable(KEY + rail(state, lower).getSerializedName());
    }

    public static Component reading(BlockState state, int over, int under) {
        return Component.translatable(KEY + "load", axis(state, false), EngineeringUnits.power(over),
                axis(state, true), EngineeringUnits.power(under));
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return reading(state, PowerCircuit.laneW(level, pos, false), PowerCircuit.laneW(level, pos, true));
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty() && player.isSecondaryUseActive())
            return InteractionResult.PASS;
        if (player.level() != level || !player.mayBuild() || player.isSpectator()
                || !player.isWithinBlockInteractionRange(pos, 0.0) || !level.mayInteract(player, pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!PowerCableBlock.activePosition(server, pos) || PowerCableBlock.loaded(server, pos) != state)
                return InteractionResult.FAIL;
            if (PowerCircuit.actualW(server, pos) + PowerCircuit.laneW(server, pos, true) > 0) {
                player.sendOverlayMessage(Component.translatable(KEY + "busy"));
                return InteractionResult.SUCCESS;
            }
            var next = state.cycle(AXIS).setValue(OVER, 0).setValue(UNDER, 0);
            if (server.setBlock(pos, next, UPDATE_ALL)) {
                server.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, .35f, 1.5f);
                player.sendOverlayMessage(Component.translatable(KEY + "plane", axis(next, false), axis(next, true)));
            }
        }
        return InteractionResult.SUCCESS;
    }
}
