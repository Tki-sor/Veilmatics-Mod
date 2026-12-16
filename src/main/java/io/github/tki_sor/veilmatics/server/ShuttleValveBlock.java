package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import java.util.function.UnaryOperator;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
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

/// A double-acting spool. All three ferrules stay mounted even when an arm is
/// shut. Only the open pair participates in the pipe graph, in either direction.
/// The block state is the single source of truth for both its bore and its shell.
public final class ShuttleValveBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> COMMON = EnumProperty.create("common", Direction.class);
    public static final EnumProperty<Direction> REST = EnumProperty.create("rest", Direction.class);
    public static final EnumProperty<Direction> SHIFT = EnumProperty.create("shift", Direction.class);
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final VoxelShape[] BODY = shapes();

    public ShuttleValveBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(COMMON, Direction.SOUTH)
                .setValue(REST, Direction.NORTH).setValue(SHIFT, Direction.EAST).setValue(POWERED, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(COMMON, REST, SHIFT, POWERED);
    }

    private static int bit(Direction side) { return 1 << side.ordinal(); }

    public static int sockets(BlockState state) {
        return bit(state.getValue(COMMON)) | bit(state.getValue(REST)) | bit(state.getValue(SHIFT));
    }

    public static Direction selected(BlockState state) {
        return state.getValue(state.getValue(POWERED) ? SHIFT : REST);
    }

    /// Assigning either throw to C gives the player a positive stop (a 2/2 valve).
    public static int passage(BlockState state) {
        Direction c = state.getValue(COMMON), port = selected(state);
        return c == port ? 0 : bit(c) | bit(port);
    }

    public static boolean passes(BlockState state, Direction side) {
        return (passage(state) & bit(side)) != 0;
    }

    static MachinePorts ports(BlockState state) {
        return new MachinePorts(PortStencil.VALVE, Direction.NORTH, 0)
                .with(Role.WATER, state.getValue(COMMON))
                .with(Role.PRODUCT, state.getValue(REST))
                .with(Role.BYPRODUCT, state.getValue(SHIFT));
    }

    public static MachinePorts reverse(MachinePorts ports) {
        return ports.with(Role.PRODUCT, ports.side(Role.BYPRODUCT)).with(Role.BYPRODUCT, ports.side(Role.PRODUCT));
    }

    static boolean wire(ServerLevel level, BlockPos pos, BlockState state, MachinePorts ports) {
        var next = state.setValue(COMMON, ports.side(Role.WATER))
                .setValue(REST, ports.side(Role.PRODUCT)).setValue(SHIFT, ports.side(Role.BYPRODUCT));
        return next == state || level.setBlock(pos, next, Block.UPDATE_ALL);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction front = context.getHorizontalDirection();
        var level = context.getLevel();
        var here = context.getClickedPos();
        var face = context.getClickedFace();
        var back = here.relative(face.getOpposite());
        // Point C at the actual pipe if this is a splice. A standing installation
        // still follows the player, and vertical trunks leave B at the operator's side.
        Direction through = level.hasChunkAt(back) && FluidPipeBlock.inlet(level, back, level.getBlockState(back), face)
                ? face : front;
        Direction bypass = through.getAxis().isVertical() ? front.getOpposite() : through.getClockWise();
        return defaultBlockState().setValue(COMMON, through.getOpposite()).setValue(REST, through)
                .setValue(SHIFT, bypass).setValue(POWERED, level.hasNeighborSignal(here));
    }

    private static VoxelShape[] shapes() {
        var arm = new VoxelShape[] {
                box(4.5, 0, 4.5, 11.5, 3, 11.5), box(4.5, 13, 4.5, 11.5, 16, 11.5),
                box(4.5, 4.5, 0, 11.5, 11.5, 3), box(4.5, 4.5, 13, 11.5, 11.5, 16),
                box(0, 4.5, 4.5, 3, 11.5, 11.5), box(13, 4.5, 4.5, 16, 11.5, 11.5)
        };
        var parts = new VoxelShape[64];
        parts[0] = Shapes.or(box(3, 3, 3, 13, 13, 13), box(4.5, 13, 3, 11.5, 15, 4.5));
        for (int i = 1; i < parts.length; i++)
            if (Integer.bitCount(i) <= 3)
                parts[i] = Shapes.or(parts[i & (i - 1)], arm[Integer.numberOfTrailingZeros(i)]);
        return parts;
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return BODY[sockets(state)];
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return map(state, rotation::rotate); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return map(state, mirror::mirror); }

    private static BlockState map(BlockState state, UnaryOperator<Direction> rotate) {
        return state.setValue(COMMON, rotate.apply(state.getValue(COMMON)))
                .setValue(REST, rotate.apply(state.getValue(REST)))
                .setValue(SHIFT, rotate.apply(state.getValue(SHIFT)));
    }

    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction toward) {
        return toward != null;
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this)) checkPilot(level, pos, state);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
                                             @Nullable Orientation orientation, boolean moved) {
        checkPilot(level, pos, state);
    }

    private void checkPilot(Level level, BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server && server.hasNeighborSignal(pos) != state.getValue(POWERED))
            server.scheduleTick(pos, this, 1);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean shifted = level.hasNeighborSignal(pos);
        if (shifted != state.getValue(POWERED))
            level.setBlock(pos, state.setValue(POWERED, shifted), Block.UPDATE_ALL);
    }

    @Override protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int type, int data) {
        // A spool may have moved between committing a stroke and flushing the event.
        int inlet = data & 7;
        return inlet < 6 && ((type & 63) | (1 << inlet)) == passage(state)
                && GlassPulse.handle(level, pos, type, data);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            if (actor.isSecondaryUseActive()) {
                if (!MachinePorts.permitted(actor, server, pos) || !reverse(ports(state)).write(server, pos, state))
                    return InteractionResult.FAIL;
                actor.sendOverlayMessage(readStatus(server, pos, server.getBlockState(pos)));
            } else MachinePortsMenu.open(actor, pos);
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return setting(state);
    }

    public static Component setting(BlockState state) {
        String key = "machine_ports.veilmatics.world.";
        boolean energized = state.getValue(POWERED);
        var seat = Component.literal(energized ? "B" : "A");
        if (passage(state) == 0) return Component.translatable("shuttle.veilmatics.stop", seat);
        return Component.translatable("shuttle.veilmatics.link", seat,
                Component.translatable(key + state.getValue(COMMON).getName()),
                Component.translatable(key + selected(state).getName()));
    }
}
