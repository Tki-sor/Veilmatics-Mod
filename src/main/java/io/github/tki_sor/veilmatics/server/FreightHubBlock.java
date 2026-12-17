package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Freight from any adjoining feed belt shares the same dispatch cradle
/// as a receiver mounted right above it.
public final class FreightHubBlock extends BaseEntityBlock implements PowerInlet, PowerProbeItem.LocalReadout {
    private static final VoxelShape BED = box(0, 0, 0, 16, 9, 16);

    public FreightHubBlock(Properties properties) { super(properties); }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BED;
    }

    @Override public boolean acceptsPower(BlockState state, Direction face) { return face != Direction.UP; }

    @Override public FreightHubEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FreightHubEntity(pos, state);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState before, boolean moved) {
        FreightHubEntity.changed(level, pos);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        FreightHubEntity.changed(level, pos);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var hub = FreightHubEntity.at(level, pos);
        if (hub != null) hub.step(level);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var hub = FreightHubEntity.at(level, pos);
        return hub == null ? Component.translatable("status.veilmatics.power_probe.unloaded") : hub.status(level);
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                      Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty()) return InteractionResult.PASS;
        boolean collect = player.isSecondaryUseActive();
        if (!TransportBlock.canUseTransport(level, pos, player, collect) || !hit.getBlockPos().equals(pos)
                || !player.getMainHandItem().isEmpty()) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            var hub = FreightHubEntity.at(server, pos);
            if (hub == null || hub.getBlockState() != state) return InteractionResult.FAIL;
            var saved = collect ? hub.reclaim(server) : ItemStack.EMPTY;
            if (!saved.isEmpty()) {
                player.setItemInHand(hand, saved);
                player.sendOverlayMessage(Component.translatable("status.veilmatics.ropeway.recovered",
                        saved.getHoverName(), saved.getCount()));
            } else player.sendOverlayMessage(hub.status(server));
        }
        return InteractionResult.SUCCESS;
    }
}
