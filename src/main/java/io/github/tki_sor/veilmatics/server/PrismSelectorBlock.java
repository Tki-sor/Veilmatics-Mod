package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PrismFlight;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A mechanical optical turnout. The first socket is common; the two
/// opposite wings share one moving mirror. No inventory, ticker or separate
/// network. Redstone asks for a route; a paid shipment owns the old bend
/// until the post hands it over, recalls it or loses that line of sight.
public final class PrismSelectorBlock extends PrismMirrorBlock {
    public static final BooleanProperty SECOND = BooleanProperty.create("second");
    public static final BooleanProperty INDEXED = BooleanProperty.create("indexed");
    public static final BooleanProperty WAITING = BooleanProperty.create("waiting");
    private static final String KEY = "status.veilmatics.selector.";
    private static final VoxelShape[] SHAPES = new VoxelShape[Turn.values().length];

    static {
        for (var pair : Turn.values()) {
            SHAPES[pair.ordinal()] = Shapes.or(pair.shape(), pair.other().shape());
        }
    }

    public PrismSelectorBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(SECOND, false).setValue(INDEXED, false).setValue(WAITING, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SECOND, INDEXED, WAITING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FOLD).ordinal()];
    }

    /// Recognize one source and two mutually opposed receiver legs.
    /// A single source and a single sink also give an unambiguous first wing.
    private static @Nullable Turn hub(Level level, BlockPos pos) {
        Direction inlet = null, outlet = null;
        MoonPath origin = null, one = null, two = null;
        for (var side : Direction.values()) {
            var leg = MoonPath.follow(level, pos, side);
            if (!leg.terminal()) continue;
            if (!leg.linked()) {
                if (origin != null) return null;
                origin = leg;
                inlet = side;
            } else if (one == null) {
                one = leg;
                outlet = side;
            } else if (two == null && side == outlet.getOpposite()) {
                two = leg;
            } else return null;
        }
        if (one == null || origin == null || inlet.getAxis() == outlet.getAxis()
                || !origin.joinable(one) || two != null && !origin.joinable(two)) return null;
        return Turn.join(inlet, outlet);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var turn = hub(level, pos);
        if (turn == null) {
            var common = context.getClickedFace().getOpposite();
            var wing = context.getHorizontalDirection();
            turn = Turn.join(common, common.getAxis() == wing.getAxis() ? Direction.UP : wing);
        }
        return defaultBlockState().setValue(FOLD, turn).setValue(SECOND, level.isAreaLoaded(pos, 2) && level.hasNeighborSignal(pos));
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return state.getValue(WAITING) ? 15 : state.getValue(SECOND) ? 10 : 5;
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this)) check(level, pos, state);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
                                             @Nullable Orientation orientation, boolean moved) {
        check(level, pos, state);
    }

    private void check(Level level, BlockPos pos, BlockState state) {
        if (!state.getValue(INDEXED) && level instanceof ServerLevel server
                && (!level.isAreaLoaded(pos, 2) || state.getValue(WAITING)
                || state.getValue(SECOND) != server.hasNeighborSignal(pos))) {
            server.scheduleTick(pos, this, 1);
        }
    }

    private static boolean watching(ServerLevel level, BlockPos pos, Direction side, Direction exit) {
        var trail = MoonPath.follow(level, pos, side);
        if (trail.result() != MoonPath.Result.SEND
                || !(TransportBlockEntity.present(level, trail.stop()) instanceof MoonPostEntity source)
                || !source.laden()) return false;
        // A different paid itinerary that happens to cross our line must not
        // lock us. Match the turn itself, not just the nearby source block.
        var paid = source.flight();
        var cursor = trail.stop().mutable();
        for (int i = 0; i < paid.turns(); i++) {
            cursor.move(MoonPath.ray(paid, i), paid.span(i));
            if (cursor.equals(pos) && MoonPath.ray(paid, i).getOpposite() == side
                    && MoonPath.ray(paid, i + 1) == exit) return true;
        }
        return false;
    }

    private static boolean occupied(ServerLevel level, BlockPos pos, BlockState state) {
        var open = active(state);
        return watching(level, pos, open.first(), open.last()) || watching(level, pos, open.last(), open.first());
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(INDEXED)) return;
        if (!level.isAreaLoaded(pos, 2)) {
            level.scheduleTick(pos, this, 20);
            return;
        }
        boolean alternate = level.hasNeighborSignal(pos);
        boolean wait = alternate != state.getValue(SECOND) && occupied(level, pos, state);
        var replacement = state.setValue(WAITING, wait);
        if (wait) level.scheduleTick(pos, this, 12); // Recall, severed upstream and removed posts.
        else replacement = replacement.setValue(SECOND, alternate);
        if (state != replacement) level.setBlock(pos, replacement, UPDATE_ALL);
    }

    /// The source can be scheduled before the mirror on the same game
    /// tick. Never charge a new ticket against yesterday's branch just
    /// because the redstone update is still queued behind the source.
    static boolean settled(ServerLevel level, BlockPos origin, PrismFlight candidate) {
        if (candidate.turns() == 0) return true;
        var at = origin.mutable();
        for (int i = 0; i < candidate.turns(); i++) {
            at.move(MoonPath.ray(candidate, i), candidate.span(i));
            var state = PowerCableBlock.loaded(level, at);
            if (state == null) return false;
            if (!(state.getBlock() instanceof PrismSelectorBlock fork) || state.getValue(INDEXED)) continue;
            if (!level.isAreaLoaded(at, 2)) return false;
            if (state.getValue(SECOND) != level.hasNeighborSignal(at) || state.getValue(WAITING)) {
                level.scheduleTick(at.immutable(), fork, 1);
                return false;
            }
        }
        return true;
    }

    /// Called once, after the destination actually gained the stack. No
    /// polling, no retargeting in flight, and no index pulse on a recall.
    static void receipt(ServerLevel level, BlockPos origin, PrismFlight paid) {
        if (paid.turns() == 0) return;
        var at = origin.mutable();
        for (int i = 0; i < paid.turns(); i++) {
            Direction in = MoonPath.ray(paid, i);
            at.move(in, paid.span(i));
            var state = PowerCableBlock.loaded(level, at);
            if (state == null || !(state.getBlock() instanceof PrismSelectorBlock) || !level.isAreaLoaded(at, 2)) continue;
            if (active(state).exit(in.getOpposite()) != MoonPath.ray(paid, i + 1)) continue;
            boolean hold = level.hasNeighborSignal(at);
            if (state.getValue(INDEXED) && hold) continue;
            boolean second = state.getValue(INDEXED) ? !state.getValue(SECOND) : hold;
            var next = state.setValue(SECOND, second).setValue(WAITING, false);
            if (state != next) level.setBlock(at.immutable(), next, UPDATE_ALL);
        }
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var open = active(state);
        String reason = state.getValue(WAITING) ? "queued" : state.getValue(INDEXED)
                ? level.isAreaLoaded(pos, 2) && level.hasNeighborSignal(pos) ? "hold" : "index" : "signal";
        return Component.translatable(KEY + reason, side(open.first()), side(open.last()), side(open.last().getOpposite()));
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !held.isEmpty()) return InteractionResult.PASS;
        if (!TransportBlock.canUseTransport(level, pos, player, true) || !pos.equals(hit.getBlockPos()))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (PowerCableBlock.loaded(server, pos) != state || !level.isAreaLoaded(pos, 2))
                return InteractionResult.FAIL;
            if (occupied(server, pos, state)) {
                player.sendOverlayMessage(Component.translatable(KEY + "busy"));
                return InteractionResult.SUCCESS;
            }
            var fitted = state.setValue(WAITING, false);
            if (player.isSecondaryUseActive()) {
                fitted = fitted.cycle(INDEXED);
            } else {
                fitted = fitted.setValue(FOLD, state.getValue(FOLD).fit(hit.getDirection()));
            }
            if (!fitted.getValue(INDEXED)) fitted = fitted.setValue(SECOND, level.hasNeighborSignal(pos));
            if (state != fitted && !level.setBlock(pos, fitted, UPDATE_ALL)) return InteractionResult.FAIL;
            player.sendOverlayMessage(readStatus(server, pos, fitted));
        }
        return InteractionResult.SUCCESS;
    }
}
