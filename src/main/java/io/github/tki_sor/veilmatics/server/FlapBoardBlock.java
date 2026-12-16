package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.EnumMap;
import java.util.Map;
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
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Rear mount and viewer direction are independent: a row of gauges
/// attached underneath a beam can still face the aisle.
public final class FlapBoardBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final EnumProperty<Direction> BACK =
            EnumProperty.create("back", Direction.class, Direction.Plane.HORIZONTAL);
    public static final IntegerProperty PAGE = IntegerProperty.create("page", 0, 3);
    private static final Map<Direction, Map<Direction, VoxelShape>> SHAPES = new EnumMap<>(Direction.class);
    static {
        var body = Shapes.or(box(.5, 0, 1.5, 15.5, 5, 14.5), box(.25, 5, 2, 15.75, 10, 13),
                box(.25, 10, 3, 15.75, 13.5, 9));
        var upper = Shapes.rotateHorizontal(box(6, 11, 2, 10, 16, 4));
        var side = Shapes.rotateHorizontal(box(6, .75, 0, 10, 3.25, 4));
        Shapes.rotateHorizontal(body).forEach((back, casing) -> {
            Map<Direction, VoxelShape> shape = new EnumMap<>(Direction.class);
            side.forEach((face, socket) -> shape.put(face, Shapes.or(casing, socket)));
            shape.put(Direction.DOWN, casing);
            shape.put(Direction.UP, Shapes.or(casing, upper.get(back)));
            SHAPES.put(back, shape);
        });
    }

    public FlapBoardBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.DOWN)
                .setValue(BACK, Direction.NORTH).setValue(PAGE, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, BACK, PAGE);
    }

    @Override public FlapBoardEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FlapBoardEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(BACK)).get(state.getValue(FACING));
    }

    public static boolean accepts(BlockState base) {
        return base.is(ContentRegistry.INDICATOR_ROD.get())
                || base.is(ContentRegistry.SHIFT_CLOCK.get()) || base.is(ContentRegistry.SURGE_TANK.get())
                || base.is(ContentRegistry.TALLY_COUNTER.get()) || base.is(ContentRegistry.DOSE_METER.get())
                || base.is(ContentRegistry.FLOW_VANE.get())
                || base.is(ContentRegistry.STOCK_GATE.get()) || base.is(ContentRegistry.DISPATCH_TABLE.get())
                || base.is(ContentRegistry.DEMAND_WATCH.get()) || base.is(ContentRegistry.WET_TOWER.get())
                || base.is(ContentRegistry.JIG_TABLE.get()) || base.is(ContentRegistry.ROUTE_FLAG.get())
                || base.is(ContentRegistry.RATIO_BALANCE.get())
                || base.is(ContentRegistry.LOT_GATE.get()) || base.is(ContentRegistry.FLAP_BOARD.get());
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var face = context.getClickedFace().getOpposite();
        var back = face.getAxis().isHorizontal() ? face : context.getHorizontalDirection();
        int page = 0;
        var prior = PowerCableBlock.loaded(context.getLevel(), context.getClickedPos().relative(face));
        if (prior != null && prior.is(this)) {
            back = prior.getValue(BACK);
            page = (prior.getValue(PAGE) + 1) & 3;
        }
        return defaultBlockState().setValue(FACING, face).setValue(BACK, back).setValue(PAGE, page);
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)))
                .setValue(BACK, rotation.rotate(state.getValue(BACK)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)))
                .setValue(BACK, mirror.mirror(state.getValue(BACK)));
    }

    @Override protected void tick(BlockState state, ServerLevel server, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(server, pos) instanceof FlapBoardEntity unit) unit.tick(server);
    }

    static Component text(String key, Object... args) {
        return Component.translatable("status.veilmatics.flap_board." + key, args);
    }

    public static Component glance(BlockState state) {
        return text("page", state.getValue(PAGE) + 1);
    }

    @Override public Component readStatus(ServerLevel server, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(server, pos) instanceof FlapBoardEntity board)) return text("empty");
        return text("display", state.getValue(PAGE) + 1, board.status(server));
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, server, pos)
                || !(TransportBlockEntity.present(server, pos) instanceof FlapBoardEntity board))
            return InteractionResult.FAIL;
        var next = actor.isSecondaryUseActive()
                ? state.setValue(BACK, state.getValue(BACK).getClockWise())
                : state.setValue(PAGE, (state.getValue(PAGE) + 1) & 3);
        if (!server.setBlock(pos, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE))
            return InteractionResult.FAIL;
        board.sample(server);
        actor.sendOverlayMessage(readStatus(server, pos, next));
        return InteractionResult.SUCCESS;
    }
}
