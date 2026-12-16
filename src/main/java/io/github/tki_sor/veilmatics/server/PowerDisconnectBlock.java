package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// 闸刀断开时两端仍有接头，只有闭合时才能沿轴线送电。
public final class PowerDisconnectBlock extends RotatedPillarBlock implements PowerProbeItem.LocalReadout {
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    public static final BooleanProperty AUTOMATIC = BooleanProperty.create("automatic");
    private static final EnumProperty<Flow> FLOW = EnumProperty.create("flow", Flow.class);
    static final int SIGNAL_RADIUS = 2;
    private static final String STATUS = "status.veilmatics.power_disconnect.";
    private static final Map<Direction.Axis, VoxelShape> SHAPES = Shapes.rotateAllAxis(
            Shapes.or(box(4, 4, 4, 12, 12, 12), box(6, 6, 0, 10, 10, 16)));

    private enum Flow implements StringRepresentable {
        BOTH, POSITIVE, NEGATIVE;

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    public PowerDisconnectBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(OPEN, false).setValue(AUTOMATIC, false).setValue(FLOW, Flow.BOTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(OPEN, AUTOMATIC, FLOW);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(AXIS));
    }

    /// Visible contacts, shared by plain knife switches and thermal cutouts.
    public static boolean gate(BlockState state) {
        return state.getBlock() instanceof PowerDisconnectBlock || state.getBlock() instanceof ThermalBreakerBlock;
    }

    static boolean port(BlockState state, Direction side) {
        return state.getValue(AXIS) == side.getAxis();
    }

    static BlockState layout(BlockState live) {
        var copy = ModuleRule.keep(live, AXIS, AUTOMATIC, FLOW);
        // A manual knife is a setpoint; an automatic knife follows the new circuit.
        return automatic(live) ? copy : copy.setValue(OPEN, live.getValue(OPEN));
    }

    /// Configured forward end, or null on a two-way switch. This is a
    /// direction mark, not a reading of the present redstone or line load.
    public static @Nullable Direction output(BlockState state) {
        return switch (state.getValue(FLOW)) {
            case BOTH -> null;
            case POSITIVE -> state.getValue(AXIS).getPositive();
            case NEGATIVE -> state.getValue(AXIS).getNegative();
        };
    }

    /// 电从输入端送到输出端；从负载寻源时，进闸和出闸都沿相反方向。
    static boolean allowsSearch(BlockState state, Direction upstream) {
        if (!port(state, upstream)) return false;
        if (state.getBlock() instanceof ThermalBreakerBlock) return true;
        Direction output = output(state);
        return output == null || output == upstream.getOpposite();
    }

    private static BlockState point(BlockState state, Direction direction) {
        Flow flow = direction.getAxisDirection() == Direction.AxisDirection.POSITIVE ? Flow.POSITIVE : Flow.NEGATIVE;
        return state.setValue(AXIS, direction.getAxis()).setValue(FLOW, flow);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        Direction output = output(state);
        return output == null ? super.rotate(state, rotation) : point(state, rotation.rotate(output));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        Direction output = output(state);
        return output == null ? state : point(state, mirror.mirror(output));
    }

    static boolean automatic(BlockState state) {
        return state.getBlock() instanceof PowerDisconnectBlock && state.getValue(AUTOMATIC);
    }

    @Override
    protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                  @Nullable Direction direction) {
        return state.getValue(AUTOMATIC) && direction != null;
    }

    /// 缺邻区时保留最后的指示，查路不把未知信号当成无信号。
    private static @Nullable Boolean signal(ServerLevel level, BlockPos pos) {
        return level.isAreaLoaded(pos, SIGNAL_RADIUS) ? level.hasNeighborSignal(pos) : null;
    }

    static boolean closed(ServerLevel level, BlockPos pos, BlockState state) {
        return automatic(state) ? Boolean.FALSE.equals(signal(level, pos)) : !state.getValue(OPEN);
    }

    static void refresh(ServerLevel level, BlockPos pos, BlockState state) {
        if (!automatic(state)) return;
        var open = signal(level, pos);
        if (open != null && !open.equals(state.getValue(OPEN))) {
            level.setBlock(pos, state.setValue(OPEN, open), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        }
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this) && level instanceof ServerLevel server) refresh(server, pos, state);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                   @Nullable Orientation orientation, boolean movedByPiston) {
        if (level instanceof ServerLevel server) refresh(server, pos, state);
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        Direction output = output(state);
        String flow = output == null ? "both" : output.getSerializedName();
        return Component.translatable(STATUS + "flow", gateStatus(level, pos, state),
                Component.translatable(STATUS + "flow." + flow));
    }

    private static Component gateStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!state.getValue(AUTOMATIC)) {
            return Component.translatable(STATUS + (state.getValue(OPEN) ? "open" : "closed"));
        }
        var open = signal(level, pos);
        if (open == null) return Component.translatable(STATUS + "auto_wait");
        return Component.translatable(STATUS + (open ? "auto_open" : "auto_closed"));
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || player.isSecondaryUseActive()
                || !stack.is(ContentRegistry.ARCANE_CHIP.get()) || !stack.getComponentsPatch().isEmpty())
            return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
        if (player.level() != level || player.isSpectator() || !player.mayBuild()
                || !player.isWithinBlockInteractionRange(pos, 0.0) || !level.mayInteract(player, pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!PowerCableBlock.activePosition(server, pos)
                    || !ItemStack.isSameItemSameComponents(stack, player.getMainHandItem())) return InteractionResult.FAIL;
            BlockState current = PowerCableBlock.loaded(server, pos);
            if (current == null || !current.is(this)) return InteractionResult.FAIL;
            BlockState next = current.cycle(FLOW);
            if (!server.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return InteractionResult.FAIL;
            player.sendOverlayMessage(readStatus(server, pos, next));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!player.mayBuild() || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        boolean changeMode = player.isSecondaryUseActive();
        if (changeMode && (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty())) {
            return InteractionResult.PASS;
        }
        if (level instanceof ServerLevel server) {
            if (changeMode) {
                var open = signal(server, pos);
                var next = state.cycle(AUTOMATIC);
                if (open != null) next = next.setValue(OPEN, open);
                int flags = open == null ? UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE : UPDATE_ALL;
                if (!server.setBlock(pos, next, flags)) return InteractionResult.FAIL;
            } else if (!state.getValue(AUTOMATIC)
                    && !server.setBlock(pos, state.cycle(OPEN), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) {
                return InteractionResult.FAIL;
            }
            var current = server.getBlockState(pos);
            if (current.is(this)) player.sendOverlayMessage(readStatus(server, pos, current));
        }
        return InteractionResult.SUCCESS;
    }
}
