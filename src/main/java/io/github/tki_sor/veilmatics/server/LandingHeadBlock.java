package io.github.tki_sor.veilmatics.server;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A one-place landing on the side of a lift. Only the lift can put a parcel
/// onto its forks. It has no independent engine, ticking inventory or item pool.
public final class LandingHeadBlock extends TransportBlock {
    public static final BooleanProperty BYPASS = BlockStateProperties.POWERED;
    public static final BooleanProperty KEYED = BooleanProperty.create("keyed");
    private static final String PREFIX = "status.veilmatics.landing.";
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            box(0, 0, 0, 16, 8, 16), box(0, 8, 6, 3, 14, 16), box(13, 8, 6, 16, 14, 16)));

    public LandingHeadBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(BYPASS, false).setValue(KEYED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, BYPASS, KEYED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    public BlockState previewPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var normal = context.getClickedFace();
        Direction facing = null;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var back = PowerCableBlock.loaded(level, pos.relative(side.getOpposite()));
            if (back == null || !(back.getBlock() instanceof Lift)) continue;
            if (side == normal) {
                facing = side;
                break;
            }
            if (facing == null) facing = side;
            else if (side == context.getHorizontalDirection()) facing = side;
        }
        return defaultBlockState().setValue(FACING, facing == null ? context.getHorizontalDirection() : facing)
                .setValue(BYPASS, powered(level, pos));
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    private static boolean powered(Level level, BlockPos pos) {
        return level.isAreaLoaded(pos, 2) && SignalLanes.held(level, pos);
    }

    @Override
    protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                  @Nullable Direction direction) {
        return direction != null;
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                   @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server) updateBypass(state, server, pos);
    }

    private static void updateBypass(BlockState state, ServerLevel server, BlockPos pos) {
        if (!server.isAreaLoaded(pos, 2)) return;
        boolean bypass = SignalLanes.held(server, pos);
        if (bypass != state.getValue(BYPASS)) server.setBlock(pos, state.setValue(BYPASS, bypass),
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /// An unused landing costs no idle pull or polling. A receipt wakes this block
    /// through the regular transport publication; a full exit retries on the belt clock.
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved) {
        if (previous.is(this) || !(level instanceof ServerLevel server)) return;
        // Let placement publish the new fork geometry to the shaft before changing its state.
        if (powered(server, pos) != state.getValue(BYPASS)) server.scheduleTick(pos, this, 1);
        else if (state.getValue(OCCUPIED)) server.scheduleTick(pos, this, INTERVAL);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        updateBypass(state, level, pos);
        if (!state.getValue(OCCUPIED)) return;
        if (TransportBlockEntity.present(level, pos) instanceof TransportBlockEntity node) {
            node.advance(level, state.getValue(FACING));
            if (!node.isRemoved() && node.getBlockState().getValue(OCCUPIED))
                level.scheduleTick(pos, this, node.nextDelay(level.getGameTime(), INTERVAL));
        } else level.scheduleTick(pos, this, INTERVAL);
    }

    static boolean sample(ItemStack held) {
        return !held.isEmpty() && held.getComponentsPatch().isEmpty();
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty())
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        boolean setting = player.isSecondaryUseActive();
        var held = player.getOffhandItem();
        if (setting && held.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!canUseTransport(level, pos, player, setting)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(TransportBlockEntity.present(server, pos) instanceof TransportBlockEntity node)
                    || node.getBlockState() != state) return InteractionResult.FAIL;
            Component status;
            if (!setting) status = readStatus(server, pos, state);
            else if (state.getValue(OCCUPIED)) status = Component.translatable(PREFIX + "busy");
            else if (!sample(held)) status = Component.translatable(PREFIX + "plain");
            else {
                boolean set = node.filterItem() != held.getItem();
                node.setFilter(set ? held : ItemStack.EMPTY);
                var next = state.setValue(KEYED, set);
                if (state == next) server.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
                else server.setBlock(pos, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                status = set ? Component.translatable(PREFIX + "selected", held.getHoverName())
                        : Component.translatable(PREFIX + "any");
            }
            player.sendOverlayMessage(status);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof TransportBlockEntity node))
            return Component.translatable("status.veilmatics.power_probe.unloaded");
        if (state.getValue(OCCUPIED)) return node.readOutlet(level, state.getValue(FACING));
        var tower = PowerCableBlock.loaded(level, pos.relative(state.getValue(FACING).getOpposite()));
        if (tower == null || !(tower.getBlock() instanceof Lift)) return Component.translatable(PREFIX + "tower");
        if (state.getValue(BYPASS)) return Component.translatable(PREFIX + "bypass");
        var key = node.filterItem();
        if (key == Items.AIR || (key == null && state.getValue(KEYED)))
            return Component.translatable(PREFIX + "invalid");
        if (key == null) return Component.translatable(PREFIX + "any");
        return Component.translatable(PREFIX + "selected", key.getDefaultInstance().getHoverName());
    }
}
