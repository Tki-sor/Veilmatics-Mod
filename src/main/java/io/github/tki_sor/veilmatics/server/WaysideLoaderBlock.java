package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.RailBill;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A mechanical brake mounted on an existing terminal, never on the rail.
/// A detector pulse wakes the brake. The chest cart remains a vanilla entity.
public final class WaysideLoaderBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty RESERVE = IntegerProperty.create("reserve", 0, 5);
    private static final VoxelShape FRAME = box(1, 0, 1, 15, 10, 15);
    private static final String KEY = "status.veilmatics.wayside_loader.";

    public WaysideLoaderBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(RESERVE, 2));
    }

    /// Zero means no reserve. In either direction the threshold belongs to
    /// the depot: a collecting car leaves this many, deliveries top up to it.
    public static int reserve(BlockState state) {
        return RailBill.reserve(state.getValue(RESERVE));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, RESERVE);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return FRAME;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var lower = context.getLevel().getBlockState(context.getClickedPos().below());
        var direction = lower.getBlock() instanceof ShuttleDockBlock ? lower.getValue(ShuttleDockBlock.FACING)
                : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING, direction);
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    static void wake(ServerLevel server, BlockPos head, int delay) {
        var state = PowerCableBlock.loaded(server, head);
        if (state != null && state.getBlock() instanceof WaysideLoaderBlock block
                && !server.getBlockTicks().hasScheduledTick(head, block))
            server.scheduleTick(head, block, delay);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server) wake(server, pos, 1);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        if (TransportBlockEntity.present(level, pos.below()) instanceof ShuttleDockEntity dock)
            dock.returnToTerminal(level);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos,
            Block block, @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server) wake(server, pos, 1);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(level, pos.below()) instanceof ShuttleDockEntity dock) {
            int delay = dock.wayside(level, state);
            if (delay > 0) wake(level, pos, delay);
        }
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos.below()) instanceof ShuttleDockEntity base))
            return Component.translatable(KEY + "mount");
        if (base.face() != state.getValue(FACING)) return Component.translatable(KEY + "align");
        int amount = reserve(state);
        Component mode = amount == 0 ? Component.translatable(KEY + "all")
                : Component.translatable(KEY + (base.limit() == 0 ? "top_up" : "keep"), amount);
        return Component.translatable(KEY + "reading", mode, base.readout());
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty()) return InteractionResult.PASS;
        if (!TransportBlock.canUseTransport(level, pos, player, true) || !hit.getBlockPos().equals(pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(TransportBlockEntity.present(server, pos.below()) instanceof ShuttleDockEntity base))
                player.sendOverlayMessage(Component.translatable(KEY + "mount"));
            else {
                int next = Math.floorMod(state.getValue(RESERVE) + (player.isSecondaryUseActive() ? -1 : 1), 6);
                var changed = state.getValue(FACING) == base.face() ? state.setValue(RESERVE, next)
                        : state.setValue(FACING, base.face());
                if (level.setBlockAndUpdate(pos, changed)) {
                    wake(server, pos, 1);
                    player.sendOverlayMessage(readStatus(server, pos, changed));
                }
            }
        }
        return InteractionResult.SUCCESS;
    }
}
