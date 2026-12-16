package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.FirstOut;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A four-way first-out indicator. A raised scarlet flag takes precedence
/// over every waiting amber flag. The bell has a different pitch on each side.
public final class CallBoardBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    private static final String STATUS = "status.veilmatics.call_board.";
    static final int MISSED = 6;
    private static final Direction[] TAPS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final float[] NOTES = {.70710677f, .8908987f, 1.059463f, 1.4142135f};
    private static final List<IntegerProperty> WINDOWS = List.of(
            IntegerProperty.create("north", 0, 3), IntegerProperty.create("east", 0, 3),
            IntegerProperty.create("south", 0, 3), IntegerProperty.create("west", 0, 3));
    public static final BooleanProperty DAMPED = BooleanProperty.create("damped");
    private static final VoxelShape FRAME = Shapes.or(box(1, 0, 1, 15, 5, 15),
            box(3, 5, 3, 13, 12, 13), box(6, 12, 6, 10, 15.5, 10),
            box(0, 1, 5, 16, 6.75, 11), box(5, 1, 0, 11, 6.75, 16));
    private static final VoxelShape[][] ACTIVE = new VoxelShape[5][16];
    static {
        ACTIVE[0][0] = FRAME;
        for (int i = 1; i < ACTIVE[0].length; i++) {
            int bit = Integer.lowestOneBit(i);
            ACTIVE[0][i] = Shapes.or(ACTIVE[0][i ^ bit], vane(Integer.numberOfTrailingZeros(bit), 10.5));
        }
        for (int call = 1; call <= FirstOut.LINES; call++) {
            var raised = vane(call - 1, 15.25);
            for (int i = 0; i < ACTIVE[0].length; i++) ACTIVE[call][i] = Shapes.or(ACTIVE[0][i], raised);
        }
    }

    private static VoxelShape vane(int side, double height) {
        return switch (side) {
            case 0 -> box(5, 5, 0, 11, height, 2.25);
            case 1 -> box(13.75, 5, 5, 16, height, 11);
            case 2 -> box(5, 5, 13.75, 11, height, 16);
            default -> box(0, 5, 5, 2.25, height, 11);
        };
    }

    public CallBoardBlock(Properties properties) {
        super(properties);
        BlockState initial = defaultBlockState().setValue(DAMPED, false);
        for (var window : WINDOWS) initial = initial.setValue(window, FirstOut.DARK);
        registerDefaultState(initial);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DAMPED);
        for (var window : WINDOWS) builder.add(window);
    }

    @Override public CallBoardEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CallBoardEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int mask = 0;
        for (int i = 0; i < FirstOut.LINES; i++) {
            int flap = state.getValue(WINDOWS.get(i));
            if (flap == FirstOut.WAIT) mask |= 1 << i;
        }
        return ACTIVE[first(state)][mask];
    }

    // Moving flags are not a way to lift or trap a passing player.
    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                                        CollisionContext context) {
        return FRAME;
    }

    static Direction direction(int line) { return TAPS[line]; }

    static int first(BlockState state) {
        for (int i = 0; i < FirstOut.LINES; i++) if (state.getValue(WINDOWS.get(i)) == FirstOut.LEAD) return i + 1;
        return 0;
    }

    public static int light(BlockState state) { return first(state) == 0 ? 0 : 8; }

    private static Component line(int call) {
        return Component.translatable("factory.veilmatics.side." + direction(call - 1).getSerializedName());
    }

    public static Component glance(BlockState state) {
        int call = first(state);
        if (call > 0) return Component.translatable(STATUS + "first", line(call), call);
        for (var window : WINDOWS) if (state.getValue(window) == FirstOut.SEEN)
            return Component.translatable(STATUS + "seen");
        return Component.translatable(STATUS + "idle");
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
                                               @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && TransportBlockEntity.present(server, pos) instanceof CallBoardEntity board)
            board.sample(server);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(level, pos) instanceof CallBoardEntity board) board.tick(level);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved) {
        if (!previous.is(this) && level instanceof ServerLevel server) server.scheduleTick(pos, this, 1);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                          Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer actor) {
            if (!MachinePorts.permitted(actor, server, pos)
                    || !(TransportBlockEntity.present(server, pos) instanceof CallBoardEntity board))
                return InteractionResult.FAIL;
            if (actor.isSecondaryUseActive()) {
                var next = state.cycle(DAMPED);
                if (!server.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return InteractionResult.FAIL;
                actor.sendOverlayMessage(Component.translatable(STATUS + (next.getValue(DAMPED) ? "quiet" : "sound")));
            } else {
                var before = board.calls();
                if (board.answer(server)) {
                    actor.sendOverlayMessage(Component.translatable(STATUS + "answered",
                            line(before.call()), reason(before), board.calls().waiting()));
                } else actor.sendOverlayMessage(readStatus(server, pos, state));
            }
        }
        return InteractionResult.SUCCESS;
    }

    private static Component reason(FirstOut reg) {
        int code = reg.stamp(reg.call() - 1);
        if (code == MISSED) return Component.translatable("status.veilmatics.gap_watch.late");
        if (code > 0) for (var flag : LineSemaphoreBlock.Flag.values()) if (flag.signal() == code) return flag.label();
        return Component.translatable(STATUS + "contact");
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof CallBoardEntity board)) return getName();
        var reg = board.calls();
        if (reg.call() == 0) return reg.levels() != 0 ? Component.translatable(STATUS + "held",
                Integer.bitCount(reg.levels())) : Component.translatable(STATUS + "idle");
        return Component.translatable(STATUS + (reg.live(reg.call() - 1) ? "live" : "cleared"),
                line(reg.call()), reason(reg), reg.waiting());
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return first(state);
    }
    @Override protected boolean isSignalSource(BlockState state) { return true; }
    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction direction) {
        return direction != null && direction.getAxis().isHorizontal();
    }
    @Override protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return first(state) == 0 ? 0 : 15;
    }
    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        // Only the roof is a signal outlet. The four taps must not feed one another.
        return direction == Direction.DOWN ? ownSignal(state, level, pos) : 0;
    }

    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return 0;
    }

    void publish(ServerLevel level, BlockPos pos, BlockState state, FirstOut calls) {
        var next = state;
        for (int i = 0; i < FirstOut.LINES; i++) next = next.setValue(WINDOWS.get(i), calls.shutter(i));
        if (next == state || !level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return;
        int old = first(state), call = first(next);
        if (old == call) return;
        if (call != 0 && !next.getValue(DAMPED))
            level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, .55f, NOTES[call - 1]);
        if (old == 0 || call == 0) notifyRoof(level, pos);
        ComparatorOutput.updateTransport(level, pos, this);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        if (first(state) > 0) notifyRoof(level, pos);
        ComparatorOutput.updateTransport(level, pos, this);
    }

    private void notifyRoof(ServerLevel level, BlockPos pos) {
        var above = pos.above();
        if (level.isLoaded(above))
            level.neighborChanged(above, this, ExperimentalRedstoneUtils.initialOrientation(level, Direction.UP, null));
    }
}
