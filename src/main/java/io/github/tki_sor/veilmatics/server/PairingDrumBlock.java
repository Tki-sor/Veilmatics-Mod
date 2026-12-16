package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.PairIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// The reverse mounting of a splitter. Two opposed belt noses feed a single
/// carrier. Open gearing serves live demand; a fitted index plate enforces a
/// ratio even when one supply runs out.
public final class PairingDrumBlock extends TransportBlock.Horizontal {
    private static final String KEY = "status.veilmatics.pairing_drum.";
    private static final VoxelShape DECK = Block.box(0, 0, 0, 16, 8, 16);
    private static final java.util.Map<Direction, VoxelShape> SHAPE = Shapes.rotateHorizontal(
            Shapes.or(DECK, Block.box(1, 8, 13, 15, 12, 16)));

    public PairingDrumBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE.get(state.getValue(FACING));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                Player player, BlockHitResult hit) {
        return adjust(state, level, pos, player, ItemStack.EMPTY, hit);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || stack.isEmpty() || player.isSecondaryUseActive()
                || !stack.getComponentsPatch().isEmpty() || stack.is(ContentRegistry.POWER_PROBE.get())
                || Math.abs(arm(state, pos, hit)) <= .125)
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        return adjust(state, level, pos, player, stack, hit);
    }

    private static double arm(BlockState state, BlockPos pos, BlockHitResult hit) {
        var brass = state.getValue(FACING).getCounterClockWise();
        var center = hit.getLocation().subtract(net.minecraft.world.phys.Vec3.atCenterOf(pos));
        return center.x * brass.getStepX() + center.z * brass.getStepZ();
    }

    private InteractionResult adjust(BlockState state, Level level, BlockPos pos, Player player,
                                      ItemStack stack, BlockHitResult hit) {
        if (!hit.getBlockPos().equals(pos) || !canUseTransport(level, pos, player, true)
                || !ItemStack.matches(stack, player.getMainHandItem())) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(TransportBlockEntity.present(server, pos) instanceof TransportBlockEntity node)
                    || node.getBlockState() != state) return InteractionResult.FAIL;
            if (stack.isEmpty() && player.isSecondaryUseActive()) {
                node.takeWaitingItem(server, player);
                return InteractionResult.SUCCESS;
            }
            if (node.loadedTray()) {
                player.sendOverlayMessage(Component.translatable(KEY + "busy"));
                return InteractionResult.SUCCESS;
            }
            double offset = arm(state, pos, hit);
            var index = node.indexPlate();
            boolean brass = offset > 0;
            var replacement = Math.abs(offset) <= .125 ? PairIndex.AUTO
                    : stack.isEmpty() ? index.next(brass) : index.set(brass, stack.getCount());
            node.indexPlate(server, replacement);
            player.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof TransportBlockEntity drum)
                || drum.getBlockState() != state)
            return Component.translatable("status.veilmatics.power_probe.unloaded");
        var order = drum.indexPlate();
        var mode = order.automatic() ? Component.translatable(KEY + "auto")
                : Component.translatable(KEY + "ratio", order.brass(), order.enamel(), order.tooth() + 1,
                        order.brass() + order.enamel());
        Component phase;
        if (!level.isAreaLoaded(pos, 1)) phase = Component.translatable("status.veilmatics.power_probe.unloaded");
        else if (level.hasNeighborSignal(pos)) phase = Component.translatable(KEY + "paused");
        else if (drum.loadedTray()) phase = drum.readOutlet(level, state.getValue(FACING));
        else if (order.automatic()) phase = Component.translatable(KEY + "open");
        else phase = Component.translatable(KEY + (order.brassNext() ? "brass" : "enamel"));
        return Component.translatable(KEY + "meter", mode, phase);
    }
}
