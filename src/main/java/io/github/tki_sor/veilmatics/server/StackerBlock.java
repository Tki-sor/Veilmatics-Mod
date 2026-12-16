package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/// The rack travels above the base. Incoming belts push, outgoing belts pull.
/// Neither operation depends on a particular horizontal side or hard-coded silo.
public final class StackerBlock extends PalletFrameBlock implements PowerInlet, PowerProbeItem.LocalReadout {
    public StackerBlock(Properties properties) { super(properties); }

    @Override public boolean acceptsPower(BlockState state, Direction face) { return true; }

    @Override public StackerEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StackerEntity(pos, state);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof StackerEntity base) base.step(level);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof StackerEntity base ? base.read(level)
                : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!player.mayBuild() || player.isSpectator() || !player.isAlive() || player.level() != level
                || !hit.getBlockPos().equals(pos) || !player.isWithinBlockInteractionRange(pos, 0.0)
                || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server && server.getBlockEntity(pos) instanceof StackerEntity base) {
            if (player.isSecondaryUseActive()) base.reclaim(server, player);
            else if (!player.getOffhandItem().isEmpty()) base.sample(server, player.getOffhandItem());
            else base.resetSample(server);
            player.sendOverlayMessage(base.read(server));
        }
        return InteractionResult.SUCCESS;
    }
}
