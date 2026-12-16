package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.ShiftBook;
import java.util.EnumMap;
import net.minecraft.core.registries.BuiltInRegistries;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A minute hand and a quota hand share one physical dial. The contact
/// directed at the instrumented machine never emits: only the opposite
/// jack sends the completed verdict, so there is no direct feedback.
public final class ShiftClockBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final IntegerProperty MARK = IntegerProperty.create("mark", ShiftBook.IDLE, ShiftBook.LOST);
    private static final String STATUS = "status.veilmatics.shift_clock.";
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);
    static {
        var body = Shapes.or(box(1, 0, 2, 15, 4, 14), box(3, 4, 3, 13, 10, 13),
                box(1, 8, 2, 15, 14, 14));
        Shapes.rotateAll(box(6, 5, 0, 10, 11, 5)).forEach(
                (facing, socket) -> SHAPES.put(facing, Shapes.or(body, socket)));
    }

    public ShiftClockBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.DOWN).setValue(MARK, ShiftBook.IDLE));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, MARK);
    }

    @Override public ShiftClockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ShiftClockEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    static int station(BlockState state) {
        if (state.is(ContentRegistry.MECHANICAL_PRESS.get())) return ShiftBook.PRESSED;
        if (state.is(ContentRegistry.ALLOY_FURNACE.get())) return ShiftBook.ALLOY;
        if (state.is(ContentRegistry.ELECTROLYSIS_CELL.get())) return ShiftBook.BATH;
        if (state.is(ContentRegistry.ARCANE_ASSEMBLER.get())) return ShiftBook.ASSEMBLY;
        return 0;
    }

    public static boolean accepts(BlockState state) { return station(state) != 0; }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved) {
        if (level instanceof ServerLevel server && previous.is(this) && state.getValue(FACING) != previous.getValue(FACING)) {
            if (signal(previous) != 0) {
                ring(server, pos, previous.getValue(FACING));
                ring(server, pos, state.getValue(FACING));
            }
            server.scheduleTick(pos, this, 1);
        }
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
                                              @Nullable Orientation orientation, boolean moved) {
        if (state.getValue(MARK) == ShiftBook.RUN && level instanceof ServerLevel server
                && TransportBlockEntity.present(server, pos) instanceof ShiftClockEntity clock)
            clock.checkContact(server);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(level, pos) instanceof ShiftClockEntity unit) unit.tick(level);
    }

    static Component text(String key, Object... args) { return Component.translatable(STATUS + key, args); }

    public static Component glance(BlockState state) { return text("mark." + state.getValue(MARK)); }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof ShiftClockEntity unit)
                || unit.book().mark() == ShiftBook.IDLE) return text("hint");
        var shift = unit.book();
        var id = unit.product();
        var name = id == null ? text("waiting") : BuiltInRegistries.ITEM.getOptional(id)
                .map(item -> item.getDefaultInstance().getHoverName()).orElse(text("waiting"));
        return text("read", glance(state), EngineeringUnits.duration(Electrical.seconds(shift.age())),
                name, shift.count(), shift.goal(), shift.other(), EngineeringUnits.energy(shift.joules()));
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, server, pos)
                || !(TransportBlockEntity.present(server, pos) instanceof ShiftClockEntity unit))
            return InteractionResult.FAIL;
        if (unit.book().running() && actor.isSecondaryUseActive()) unit.stop(server);
        else if (unit.book().mark() == ShiftBook.IDLE || actor.isSecondaryUseActive()) {
            int goal = unit.book().goal() > 0 ? unit.book().goal() : 20;
            if (!unit.start(server, goal)) {
                actor.sendOverlayMessage(text("absent"));
                return InteractionResult.FAIL;
            }
        }
        actor.sendOverlayMessage(readStatus(server, pos, unit.getBlockState()));
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || held.isEmpty() || held.is(ContentRegistry.POWER_PROBE.get())
                || held.getItem() instanceof net.minecraft.world.item.BlockItem || player.isSecondaryUseActive())
            return super.useItemOn(held, state, level, pos, player, hand, hit);
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, server, pos)
                || !(TransportBlockEntity.present(server, pos) instanceof ShiftClockEntity unit))
            return InteractionResult.FAIL;
        int goal = Math.clamp(actor.getMainHandItem().getCount(), 1, ShiftBook.MAX_GOAL);
        if (!unit.book().running() && !unit.start(server, goal)) {
            actor.sendOverlayMessage(text("absent"));
            return InteractionResult.FAIL;
        }
        actor.sendOverlayMessage(readStatus(server, pos, unit.getBlockState()));
        return InteractionResult.SUCCESS;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof ShiftClockEntity unit ? unit.progress() : 0;
    }

    int signal(BlockState state) {
        return switch (state.getValue(MARK)) {
            case ShiftBook.MET -> 15;
            case ShiftBook.SHORT -> 7;
            default -> 0;
        };
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }
    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction direction) {
        return direction == state.getValue(FACING);
    }
    @Override protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return signal(state);
    }
    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return direction == state.getValue(FACING) ? ownSignal(state, level, pos) : 0;
    }
    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return getSignal(state, level, pos, direction);
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        if (signal(state) != 0) ring(level, pos, state.getValue(FACING));
        ComparatorOutput.updateTransport(level, pos, this);
    }

    void ring(ServerLevel level, BlockPos pos, Direction contact) {
        var toward = contact.getOpposite();
        var rear = pos.relative(toward);
        if (!level.isLoaded(rear)) return;
        var orientation = ExperimentalRedstoneUtils.initialOrientation(level, toward, null);
        level.neighborChanged(rear, this, orientation);
        if (level.isAreaLoaded(rear, 1)) level.updateNeighborsAtExceptFromFacing(rear, this, contact, orientation);
    }
}
