package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.YardBeam;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A floodlight doubles as a line-of-sight link across a shop. The mirror
/// can open a gate beyond a road: passers-by are not solid obstacles.
public final class YardLightBlock extends Block implements PowerInlet, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty MODE = IntegerProperty.create("mode", YardBeam.DUSK, YardBeam.CONTACT);
    public static final IntegerProperty STAGE = IntegerProperty.create("stage", 0, YardBeam.LINK);
    private static final Map<Direction, VoxelShape> SHAPE = Shapes.rotateHorizontal(Shapes.or(
            box(2, 0, 2, 14, 3, 14), box(0, 3, 2, 16, 15, 12), box(3, 5, 12, 13, 14, 15)));
    private static final String KEY = "status.veilmatics.yard_light.";

    public YardLightBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(MODE, YardBeam.DUSK).setValue(STAGE, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, MODE, STAGE);
    }

    public static int light(BlockState state) { return YardBeam.brightness(state.getValue(STAGE)); }

    @Override public boolean acceptsPower(BlockState state, Direction face) { return true; }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return orient(context.getLevel(), context.getClickedPos(), defaultBlockState(),
                context.getHorizontalDirection().getOpposite());
    }

    /// Both ends snap to the nearest compatible, already installed partner.
    /// An equally good sight along the player's chosen direction wins a tie.
    public static BlockState orient(Level level, BlockPos pos, BlockState state, Direction preferred) {
        Direction best = preferred;
        int range = YardBeam.REACH + 1;
        boolean mirror = state.getBlock() instanceof Receiver;
        for (var face : Direction.Plane.HORIZONTAL) {
            int d = reach(level, pos, face, mirror);
            if (d > 0 && (d < range || d == range && face == preferred)) {
                range = d;
                best = face;
            }
        }
        return state.setValue(FACING, best);
    }

    /// Positive distance to a matching partner, negative to a blocker, zero
    /// for a clear, unpaired span. Never load the next chunk to look ahead.
    public static int reach(Level level, BlockPos pos, Direction face, boolean mirror) {
        var cursor = pos.mutable();
        for (int d = 1; d <= YardBeam.REACH; d++) {
            cursor.move(face);
            var other = PowerCableBlock.loaded(level, cursor);
            if (other == null || !level.getWorldBorder().isWithinBounds(cursor)) return -d;
            if (other.isAir() || other.is(Blocks.GLASS)) continue;
            if ((mirror ? other.getBlock() instanceof YardLightBlock : other.getBlock() instanceof Receiver)
                    && other.getValue(FACING) == face.getOpposite()
                    && (!(level instanceof ServerLevel server) || PowerCableBlock.activePosition(server, cursor))) {
                return d;
            }
            return -d;
        }
        return 0;
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this) && level instanceof ServerLevel server) wake(server, pos);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos,
            Block block, @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server) wake(server, pos);
    }

    private void wake(ServerLevel level, BlockPos pos) {
        if (!level.getBlockTicks().hasScheduledTick(pos, this)
                && !level.getBlockTicks().willTickThisTick(pos, this)) {
            level.scheduleTick(pos, this, 1);
        }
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
            var next = state.cycle(MODE);
            if (!server.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return InteractionResult.FAIL;
            wake(server, pos);
            server.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .47F, .63F + .14F * next.getValue(MODE));
            player.sendOverlayMessage(mode(next));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean ready = PowerCableBlock.activePosition(level, pos)
                && level.isAreaLoaded(pos, PowerDisconnectBlock.SIGNAL_RADIUS);
        int mode = state.getValue(MODE);
        boolean contact = ready && level.hasNeighborSignal(pos);
        boolean enabled = ready && YardBeam.switched(mode, level.isDarkOutside(), contact);
        // Arm before publishing any light changes so neighbouring components
        // cannot enqueue another energy draw in response to a paid stage.
        if (!ready || enabled || mode == YardBeam.DUSK && !contact)
            level.scheduleTick(pos, this, enabled || !ready ? PowerWindow.TICKS : 40);
        Direction face = state.getValue(FACING);
        int distance = enabled ? reach(level, pos, face, false) : 0;
        int request = YardBeam.demand(distance > 0);
        int paid = enabled ? PowerCableBlock.transfer(level, pos, null, request, request, true) : 0;
        int stage = YardBeam.stage(paid);
        if (PowerCableBlock.loaded(level, pos) != state) return;
        if (stage != state.getValue(STAGE)) {
            if (!level.setBlock(pos, state.setValue(STAGE, stage), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return;
            ComparatorOutput.update(level, pos, this);
        }
        if (distance > 0 && stage == YardBeam.LINK) Receiver.strike(level, pos.relative(face, distance), face);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return Math.min(15, state.getValue(STAGE) * 4);
    }

    private static Component mode(BlockState state) {
        return Component.translatable(KEY + "mode." + state.getValue(MODE));
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var face = state.getValue(FACING);
        int distance = reach(level, pos, face, false);
        String key = distance <= 0 ? "local" : state.getValue(STAGE) == YardBeam.LINK ? "linked" : "aim";
        return Component.translatable(KEY + key, mode(state), EngineeringUnits.power(PowerCircuit.actualW(level, pos)),
                distance);
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE.get(state.getValue(FACING));
    }

    /// No cable, tick entity, hidden network or persistent light column.
    /// The reflector wakes when the projector pays for a link. It keeps
    /// watch only while lit, so unloading or removing the lamp releases
    /// the dry contact even when the projector cannot notify this block.
    public static final class Receiver extends Block implements PowerProbeItem.LocalReadout {
        public static final BooleanProperty LIT = BlockStateProperties.LIT;
        private static final Map<Direction, VoxelShape> FRAME = Shapes.rotateHorizontal(Shapes.or(
                box(3, 0, 3, 13, 3, 14), box(6, 3, 6, 10, 12, 13), box(2, 3, 3, 14, 15, 9)));

        public Receiver(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LIT, false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, LIT);
        }

        public static int light(BlockState state) { return state.getValue(LIT) ? 15 : 0; }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return orient(context.getLevel(), context.getClickedPos(), defaultBlockState(),
                    context.getHorizontalDirection().getOpposite());
        }

        private static void strike(ServerLevel level, BlockPos pos, Direction face) {
            var state = PowerCableBlock.loaded(level, pos);
            if (state == null || !(state.getBlock() instanceof Receiver plate)
                    || state.getValue(FACING) != face.getOpposite() || state.getValue(LIT)) return;
            if (level.setBlockAndUpdate(pos, state.setValue(LIT, true))) {
                level.scheduleTick(pos, plate, PowerWindow.TICKS + 1);
            }
        }

        @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
            if (!old.is(this) && state.getValue(LIT) && level instanceof ServerLevel server)
                server.scheduleTick(pos, this, 1);
        }

        @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            if (!state.getValue(LIT)) return;
            var face = state.getValue(FACING);
            int distance = reach(level, pos, face, true);
            if (distance > 0) {
                var lamp = PowerCableBlock.loaded(level, pos.relative(face, distance));
                if (lamp != null && lamp.getValue(STAGE) == YardBeam.LINK) {
                    level.scheduleTick(pos, this, PowerWindow.TICKS);
                    return;
                }
            }
            level.setBlockAndUpdate(pos, state.setValue(LIT, false));
        }

        @Override protected boolean isSignalSource(BlockState state) { return true; }

        @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                @Nullable Direction direction) {
            return direction == state.getValue(FACING);
        }

        @Override protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) { return light(state); }

        @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
            // The wire on the back queries toward the reflecting surface.
            return direction == state.getValue(FACING) ? light(state) : 0;
        }

        @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
            int distance = reach(level, pos, state.getValue(FACING), true);
            if (distance <= 0) return Component.translatable(KEY + "search");
            return Component.translatable(KEY + (state.getValue(LIT) ? "receive" : "wait"), distance);
        }

        @Override protected BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override protected BlockState mirror(BlockState state, Mirror mirror) {
            return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
        }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return FRAME.get(state.getValue(FACING));
        }
    }
}
