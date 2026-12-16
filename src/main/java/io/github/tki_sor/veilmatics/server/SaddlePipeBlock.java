package io.github.tki_sor.veilmatics.server;

import java.util.function.UnaryOperator;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A gap crossing, not a tee. Each horizontal line has its own glass,
/// pressure and real receipts. Raising one of them never joins the circuits.
/// Air or a missing machine merely closes its respective physical bonnet.
public final class SaddlePipeBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction.Axis> OVER = BlockStateProperties.HORIZONTAL_AXIS;
    public static final int X = bit(Direction.EAST) | bit(Direction.WEST);
    public static final int Z = bit(Direction.SOUTH) | bit(Direction.NORTH);
    private static final VoxelShape OVER_X = shape(true), OVER_Z = shape(false);

    public SaddlePipeBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(OVER, Direction.Axis.X)
                .setValue(PipeBlock.NORTH, false).setValue(PipeBlock.SOUTH, false)
                .setValue(PipeBlock.EAST, false).setValue(PipeBlock.WEST, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OVER, PipeBlock.NORTH, PipeBlock.SOUTH, PipeBlock.EAST, PipeBlock.WEST);
    }

    private static int bit(Direction face) { return 1 << face.ordinal(); }

    public static int passage(@Nullable Direction face) {
        if (face == null || face.getAxis().isVertical()) return 0;
        return face.getAxis() == Direction.Axis.X ? X : Z;
    }

    public static int upper(BlockState state) {
        return state.getValue(OVER) == Direction.Axis.X ? X : Z;
    }

    public static int sockets(BlockState state) {
        int mask = 0;
        for (Direction side : FluidPipeBlock.SIDES)
            if (side.getAxis().isHorizontal() && state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side)))
                mask |= bit(side);
        return mask;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var state = connect(context.getLevel(), context.getClickedPos(), defaultBlockState());
        // Keep a pre-existing straight run on the unobstructed lower bore.
        int sockets = sockets(state);
        int x = Integer.bitCount(sockets & X), z = Integer.bitCount(sockets & Z);
        return state.setValue(OVER, x == z ? context.getHorizontalDirection().getAxis()
                : x > z ? Direction.Axis.Z : Direction.Axis.X);
    }

    static BlockState connect(Level level, BlockPos pos, BlockState state) {
        for (var side : Direction.Plane.HORIZONTAL) {
            var at = pos.relative(side);
            var next = PowerCableBlock.loaded(level, at);
            if (next != null) state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side),
                    FluidPipeBlock.inlet(level, at, next, side.getOpposite()));
        }
        return state;
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                               Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        if (!(level instanceof Level world) || side.getAxis().isVertical()) return state;
        return state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side),
                FluidPipeBlock.inlet(world, other, neighbor, side.getOpposite()));
    }

    private static BlockState map(BlockState state, UnaryOperator<Direction> rotate) {
        Direction axis = state.getValue(OVER) == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
        var result = state.setValue(OVER, rotate.apply(axis).getAxis());
        for (var side : Direction.Plane.HORIZONTAL)
            result = result.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(rotate.apply(side)),
                    state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side)));
        return result;
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return map(state, rotation::rotate); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return map(state, mirror::mirror); }

    private static VoxelShape along(boolean x, double start, double end, double y0, double y1) {
        return x ? box(start,y0,5.6,end,y1,10.4) : box(5.6,y0,start,10.4,y1,end);
    }

    private static VoxelShape shape(boolean x) {
        return Shapes.or(along(!x,0,16,5.6,10.4), along(x,0,2,5.4,11.5), along(x,14,16,5.4,11.5),
                along(x,2,4,6.6,13.7), along(x,12,14,6.6,13.7), along(x,4,12,9,15.25));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(OVER) == Direction.Axis.X ? OVER_X : OVER_Z;
    }

    @Override protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int type, int data) {
        int inlet = data & 7;
        if (inlet >= 6) return false;
        int lane = passage(FluidPipeBlock.SIDES[inlet]);
        // Reject a stale stroke even if the other pair is still intact.
        if (lane == 0 || (sockets(state) & lane) != lane || (type & 63) != (lane ^ (1 << inlet))) return false;
        return GlassPulse.handle(level, pos, type, data, lane == upper(state));
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (!ProcessBuffer.bucket(stack) && !stack.is(Items.LAVA_BUCKET)) return InteractionResult.PASS;
        // Never silently pour a bucket out into the world while trying to pick one of two lines.
        if (player instanceof ServerPlayer actor)
            actor.sendOverlayMessage(Component.translatable("status.veilmatics.saddle.tap"));
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            if (actor.isSecondaryUseActive()) {
                if (level.getBlockState(pos) != state || !MachinePorts.permitted(actor, server, pos))
                    return InteractionResult.FAIL;
                state = state.cycle(OVER);
                if (!server.setBlockAndUpdate(pos, state)) return InteractionResult.FAIL;
            }
            actor.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        int joined = sockets(state);
        return Component.translatable(state.getValue(OVER) == Direction.Axis.X
                ? "status.veilmatics.saddle.x" : "status.veilmatics.saddle.z",
                Integer.bitCount(joined & upper(state)), Integer.bitCount(joined & ~upper(state)));
    }
}
