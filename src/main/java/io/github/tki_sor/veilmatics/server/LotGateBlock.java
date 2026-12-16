package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.LotTicket;
import io.github.tki_sor.veilmatics.simulation.ShiftBook;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import org.jspecify.annotations.Nullable;

/// A one-place positive stop. The conveyor's own cargo slot is the entire
/// escrow: closing the blade never pretends the last item has been accepted.
public final class LotGateBlock extends TransportBlock.Horizontal {
    private static final String KEY = "status.veilmatics.lot_gate.";
    private static final java.util.Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            Block.box(0, 0, 0, 16, 8, 16), Block.box(11.5, 8, 2, 16, 11.5, 14),
            Block.box(0, 8, 2, 2.5, 10, 14)));

    public LotGateBlock(Properties properties) { super(properties); }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof TransportBlockEntity gate
                && gate.getBlockState().getBlock() == this ? gate.ticket().signal() : 0;
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        ComparatorOutput.updateTransport(level, pos, this);
    }

    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                              @Nullable Direction side) {
        return side != null && side.getAxis() == state.getValue(FACING).getClockWise().getAxis();
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                              @Nullable Orientation orientation, boolean moved) {
        super.neighborChanged(state, level, pos, block, orientation, moved);
        if (level instanceof ServerLevel server) listen(server, pos, state);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // The scheduled sample also catches an existing signal at placement
        // and a once-unloaded side coming into range. Short pulses use the
        // synchronous hook above, not an eight-tick polling window.
        listen(level, pos, state);
        if (level.getBlockState(pos).getBlock() == this) super.tick(state, level, pos, random);
    }

    private static void listen(ServerLevel server, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(server, pos) instanceof TransportBlockEntity gate)
                || gate.getBlockState() != state || !server.isAreaLoaded(pos, 2)) return;
        Direction a = state.getValue(FACING).getClockWise(), b = a.getOpposite();
        boolean high = server.getSignal(pos.relative(a), a) > 0 || server.getSignal(pos.relative(b), b) > 0;
        var live = gate.ticket();
        if (live.high() != high) gate.ticket(server, live.rail(high));
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                          Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        return operate(state, level, pos, player, ItemStack.EMPTY, hit);
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                   Player player, InteractionHand hand, BlockHitResult hit) {
        boolean card = stack.is(ContentRegistry.SHIFT_CARD.get());
        if (hand != InteractionHand.MAIN_HAND || stack.isEmpty() || player.isSecondaryUseActive()
                || stack.is(ContentRegistry.POWER_PROBE.get())
                || !card && (wheel(state, pos, hit) == 0 || !stack.getComponentsPatch().isEmpty()))
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        return operate(state, level, pos, player, stack, hit);
    }

    /// On the east side of the north-facing machine the operator looks west.
    /// Hundreds are on the left (inlet); units are on the right (blade).
    private static int wheel(BlockState state, BlockPos pos, BlockHitResult hit) {
        Direction front = state.getValue(FACING);
        var center = hit.getLocation().subtract(net.minecraft.world.phys.Vec3.atCenterOf(pos));
        Direction right = front.getClockWise();
        double side = center.x * right.getStepX() + center.z * right.getStepZ();
        double along = center.x * front.getStepX() + center.z * front.getStepZ();
        if (side < 3.5 / 16 || center.y < -0.001 || Math.abs(along) > 6.01 / 16) return 0;
        return along > 2. / 16 ? 1 : along < -2. / 16 ? 100 : 10;
    }

    private InteractionResult operate(BlockState state, Level level, BlockPos pos, Player player,
                                       ItemStack held, BlockHitResult hit) {
        if (!hit.getBlockPos().equals(pos) || !canUseTransport(level, pos, player, true)
                || !ItemStack.matches(held, player.getMainHandItem())) return InteractionResult.FAIL;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(TransportBlockEntity.present(server, pos) instanceof TransportBlockEntity gate)
                || gate.getBlockState() != state) return InteractionResult.FAIL;
        var order = gate.ticket();
        int place = wheel(state, pos, hit);
        if (held.isEmpty() && player.isSecondaryUseActive()) {
            if (order.open()) gate.ticket(server, order.lever());
            if (gate.loadedTray()) {
                gate.takeWaitingItem(server, player);
                return InteractionResult.SUCCESS;
            }
            if (!order.open()) gate.program(server, order.preset(order.goal()), null);
        } else if (held.isEmpty() && place == 0) {
            gate.ticket(server, order.lever());
        } else if (order.open() || gate.loadedTray()) {
            player.sendOverlayMessage(Component.translatable(KEY + "busy"));
            return InteractionResult.SUCCESS;
        } else if (held.isEmpty()) {
            gate.ticket(server, order.wheel(place));
        } else if (held.is(ContentRegistry.SHIFT_CARD.get())) {
            var card = ShiftCardItem.read(held);
            if (card == null || !card.valid() || card.product().equals(ShiftCardItem.NONE)
                    || BuiltInRegistries.ITEM.getOptional(card.product()).orElse(Items.AIR) == Items.AIR) {
                player.sendOverlayMessage(Component.translatable(KEY + "blank"));
                return InteractionResult.SUCCESS;
            }
            int missing = shortfall(card);
            if (missing <= 0) {
                player.sendOverlayMessage(Component.translatable(KEY + "met"));
                return InteractionResult.SUCCESS;
            }
            gate.program(server, order.preset(missing), card.product());
        } else {
            gate.program(server, order.preset(held.getCount()), BuiltInRegistries.ITEM.getKey(held.getItem()));
        }
        player.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    public static int shortfall(ShiftCardItem.Card card) {
        int missing = card.at(ShiftBook.TARGET);
        for (int i = 0; i < ShiftBook.BINS; ++i) missing -= card.at(ShiftBook.PIECES + i);
        return Math.max(0, missing);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof TransportBlockEntity gate) || gate.getBlockState() != state)
            return Component.translatable("status.veilmatics.power_probe.unloaded");
        var order = gate.ticket();
        var sample = gate.filterItem();
        var material = sample == null ? Component.translatable(KEY + "any") : sample.getDefaultInstance().getHoverName();
        Component phase;
        if (sample == Items.AIR) phase = Component.translatable(KEY + "blank");
        else if (order.complete()) phase = Component.translatable(KEY + "done");
        else if (order.paused()) phase = Component.translatable(KEY + "hold");
        else if (!order.open()) phase = Component.translatable(KEY + "ready");
        else if (gate.loadedTray()) phase = gate.readOutlet(level, state.getValue(FACING));
        else phase = Component.translatable(KEY + "feed");
        return Component.translatable(KEY + "count", material, order.shipped(), order.goal(), phase);
    }
}
