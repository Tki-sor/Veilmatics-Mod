package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Playback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A printed trace is a score, never an inventory or executable data. The
/// original stays in the player's hand; only the four bounded levels are copied.
public final class TapeDeckBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final int BARE = 0, READY = 1, RUNNING = 2;
    public static final IntegerProperty MODE = IntegerProperty.create("mode", BARE, RUNNING);
    public static final IntegerProperty GREEN = IntegerProperty.create("green", 0, 3);
    private static final Direction[] PINS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final String[] STATES = {"empty", "ready", "running"};
    private static final VoxelShape CASE = Shapes.or(box(1,0,1,15,6,15), box(1.5,6,2,14.5,8.95,13),
            box(0,1,6,16,5,10), box(6,1,0,10,5,16));

    public TapeDeckBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(MODE, BARE).setValue(GREEN, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MODE, GREEN);
    }

    @Override public TapeDeckEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TapeDeckEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CASE;
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
                                             @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server
                && TransportBlockEntity.present(server, pos) instanceof TapeDeckEntity deck) deck.sense(server);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(level, pos) instanceof TapeDeckEntity deck) deck.advance(level);
    }

    private static Component say(String key, Object... args) {
        return Component.translatable("deck.veilmatics." + key, args);
    }

    private static Component heading(int index) {
        return Component.translatable("chart.veilmatics.pin." + index);
    }

    public static Component glance(BlockState state) { return say(STATES[state.getValue(MODE)]); }

    private static String duration(int ticks) {
        return EngineeringUnits.duration(Electrical.seconds(ticks));
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof TapeDeckEntity deck) || deck.tape().empty())
            return glance(state);
        var tape = deck.tape();
        return say(deck.running() ? "remaining" : "read", heading(state.getValue(GREEN)),
                say("gear." + tape.scale()), duration(deck.running() ? deck.remaining(level.getGameTime()) : tape.ticks()));
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (!held.is(ContentRegistry.TRACE_ROLL.get()))
            return super.useItemOn(held, state, level, pos, player, hand, hit);
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, server, pos)
                || !(TransportBlockEntity.present(server, pos) instanceof TapeDeckEntity deck))
            return InteractionResult.FAIL;
        var actual = actor.getItemInHand(hand);
        if (actual.isEmpty() || !ItemStack.isSameItemSameComponents(held, actual)) return InteractionResult.FAIL;
        var chart = TraceRollItem.read(actual);
        if (chart.blank()) {
            actor.sendOverlayMessage(Component.translatable("chart.veilmatics.blank"));
            return InteractionResult.SUCCESS;
        }
        if (deck.tape().sheet().equals(chart)) {
            return TraceMenu.open(actor, chart) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }
        var next = new Playback(chart, deck.tape().scale());
        if (!deck.fit(server, next, state.getValue(GREEN))) {
            actor.sendOverlayMessage(say("busy"));
            return InteractionResult.SUCCESS;
        }
        server.playSound(null, pos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.BLOCKS, .55f, 1.32f);
        actor.sendOverlayMessage(next.stretched() > 0 ? say("stretch", duration(next.ticks()), next.stretched())
                : say("fitted", chart.changes(), duration(next.ticks())));
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, server, pos)
                || !(TransportBlockEntity.present(server, pos) instanceof TapeDeckEntity deck))
            return InteractionResult.FAIL;
        int green = state.getValue(GREEN);
        int port = index(hit.getDirection());
        if (deck.running()) {
            deck.brake(server);
            actor.sendOverlayMessage(say("brake"));
        } else if (actor.isSecondaryUseActive()) {
            var next = deck.tape().slower();
            if (!deck.fit(server, next, green)) return InteractionResult.FAIL;
            actor.sendOverlayMessage(say("gear." + next.scale()));
        } else if (port >= 0) {
            if (!deck.fit(server, deck.tape(), port)) return InteractionResult.FAIL;
            actor.sendOverlayMessage(say("rotated", heading(port)));
        } else if (deck.tape().empty()) {
            actor.sendOverlayMessage(say("load"));
        } else if (!deck.spin(server)) {
            actor.sendOverlayMessage(say("absent"));
            return InteractionResult.FAIL;
        } else {
            actor.sendOverlayMessage(say("started", duration(deck.tape().ticks())));
        }
        return InteractionResult.SUCCESS;
    }

    private static int index(Direction face) {
        return switch (face) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> -1;
        };
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }

    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction side) {
        return side != null && side.getAxis().isHorizontal();
    }

    private static int drive(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(MODE) == RUNNING && level instanceof Level world && world.hasChunkAt(pos)
                && world.getBlockEntity(pos) instanceof TapeDeckEntity deck ? deck.outputs() : 0;
    }

    @Override protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return Playback.maximum(drive(state, level, pos));
    }

    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction receiver) {
        int port = index(receiver.getOpposite());
        return port < 0 ? 0 : Playback.strength(drive(state, level, pos), port);
    }

    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction receiver) {
        return getSignal(state, level, pos, receiver);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        if (state.getValue(MODE) == RUNNING) changedContacts(level, pos, 0xffff);
    }

    void changedContacts(ServerLevel level, BlockPos pos, int diff) {
        for (int i = 0; i < PINS.length; i++) {
            if (Playback.strength(diff, i) == 0) continue;
            Direction side = PINS[i];
            var output = pos.relative(side);
            if (!level.isLoaded(output)) continue;
            var orientation = ExperimentalRedstoneUtils.initialOrientation(level, side, null);
            level.neighborChanged(output, this, orientation);
            if (level.isAreaLoaded(output, 1))
                level.updateNeighborsAtExceptFromFacing(output, this, side.getOpposite(), orientation);
        }
    }
}
