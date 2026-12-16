package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A three-port transfer case. Both clutches can ask for work, but only
/// the motor's single physical reserve pays for it. No shadow inventory.
public final class ShaftForkBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty PAWL = IntegerProperty.create("pawl", 0, 2);
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    public static final int BOTH = 0, LEFT = 1, RIGHT = 2;
    private static final String ROOT = "status.veilmatics.shaft_fork.";
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            box(1, 0, 1, 15, 4, 15), box(2, 4, 2, 14, 13, 14),
            box(5, 5, 14, 11, 11, 16), box(0, 5, 5, 16, 11, 11)));

    public ShaftForkBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(PAWL, BOTH).setValue(POWERED, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PAWL, POWERED);
    }

    public static BlockState align(Level level, BlockPos pos, BlockState state, Direction fallback) {
        Direction target = null;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var at = pos.relative(side);
            if (!level.isInWorldBounds(at) || !level.hasChunkAt(at)) continue;
            var driver = level.getBlockState(at);
            var output = driver.getBlock() instanceof SteamEngineBlock
                    ? SteamEngineBlock.output(level, at, driver)
                    : driver.is(ContentRegistry.ELECTRIC_MOTOR.get()) ? driver.getValue(ElectricMotorBlock.FACING) : null;
            if (output != side.getOpposite()) continue;
            if (target != null) return state.setValue(FACING, fallback);
            target = side.getOpposite();
        }
        return state.setValue(FACING, target == null ? fallback : target);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return align(context.getLevel(), context.getClickedPos(), defaultBlockState(),
                context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror reflection) {
        if (reflection == Mirror.NONE) return state;
        int mode = state.getValue(PAWL);
        return state.setValue(FACING, reflection.mirror(state.getValue(FACING)))
                .setValue(PAWL, mode == BOTH ? BOTH : 3 - mode);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    public static boolean outlet(BlockState state, Direction face) {
        return face.getAxis().isHorizontal() && face.getAxis() != state.getValue(FACING).getAxis();
    }

    public static boolean engaged(BlockState state, Direction exit) {
        if (!outlet(state, exit)) return false;
        int bit = exit == state.getValue(FACING).getCounterClockWise() ? LEFT : RIGHT;
        int mode = state.getValue(PAWL);
        return (mode == BOTH || mode == bit) != state.getValue(POWERED);
    }

    private void refresh(Level level, BlockPos pos, BlockState state) {
        if (!(level instanceof ServerLevel server) || !server.isAreaLoaded(pos, 2)) return;
        boolean powered = server.hasNeighborSignal(pos);
        if (state.getValue(POWERED) != powered && level.getBlockState(pos) == state)
            server.setBlock(pos, state.setValue(POWERED, powered), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this)) refresh(level, pos, state);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
            @Nullable Orientation orientation, boolean movedByPiston) {
        refresh(level, pos, state);
    }

    /// Recheck under load as an adjacent chunk may have rejoined without
    /// sending a neighbour change; never sample a dormant boundary.
    static @Nullable BlockState live(ServerLevel level, BlockPos pos, BlockState state) {
        if (!level.isAreaLoaded(pos, 2)) return null;
        boolean powered = level.hasNeighborSignal(pos);
        return state.setValue(POWERED, powered);
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        return hand == InteractionHand.MAIN_HAND && stack.isEmpty()
                ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                        Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (player.level() != level || player.isSpectator() || !player.mayBuild()
                || !player.isWithinBlockInteractionRange(pos, 0.0) || !level.mayInteract(player, pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!PowerCableBlock.activePosition(server, pos) || PowerCableBlock.loaded(server, pos) != state)
                return InteractionResult.FAIL;
            var live = live(server, pos, state);
            if (live == null) return InteractionResult.FAIL;
            Direction front = state.getValue(FACING);
            BlockState next;
            if (player.isSecondaryUseActive()) next = live.setValue(FACING, front.getClockWise());
            else {
                var hitPoint = hit.getLocation();
                var right = front.getClockWise();
                double x = (hitPoint.x - pos.getX() - .5) * right.getStepX()
                        + (hitPoint.z - pos.getZ() - .5) * right.getStepZ();
                int chosen = x < -.07 ? LEFT : x > .07 ? RIGHT : BOTH;
                next = live.setValue(PAWL, live.getValue(PAWL) == chosen ? BOTH : chosen);
            }
            if (next != state) server.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
            player.sendOverlayMessage(readStatus(server, pos, next));
        }
        return InteractionResult.SUCCESS;
    }

    private static Component compass(Direction d) {
        return Component.translatable("hud.veilmatics." + d.getSerializedName());
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        Direction rear = state.getValue(FACING).getOpposite();
        Direction a = rear.getClockWise(), b = a.getOpposite();
        boolean first = engaged(state, a), second = engaged(state, b);
        var result = first == second ? Component.translatable(ROOT + (first ? "both" : "stop"))
                : compass(first ? a : b);
        return Component.translatable(ROOT + (state.getValue(POWERED) ? "red" : "plain"), compass(rear), result);
    }
}
