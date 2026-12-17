package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// The nine physical pockets are the inputs, not a second chest behind the
/// machine. Use the upper lip like a tray; use the lower side to teach the die.
public final class JigTableBlock extends TransferTrayBlock implements PowerInlet, PowerProbeItem.LocalReadout {
    private static final VoxelShape TABLE = Block.box(0, 0, 0, 16, 12, 16);

    public JigTableBlock(Properties properties) { super(properties); }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return TABLE;
    }

    @Override public boolean acceptsPower(BlockState state, Direction side) {
        return side == state.getValue(FACE).getClockWise();
    }

    @Override public JigTableEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new JigTableEntity(pos, state);
    }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof JigTableEntity table ? table.signal() : 0;
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof JigTableEntity table) table.step(level);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                               @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && server.getBlockEntity(pos) instanceof JigTableEntity jig)
            jig.wake(server, 2);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof JigTableEntity table ? table.read()
                : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos,
                                                           boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        MachinePorts.removed(level, pos);
    }

    private static @Nullable JigTableEntity accessible(ServerLevel level, BlockPos pos, Player player) {
        return player.mayBuild() && !player.isSpectator() && player.isWithinBlockInteractionRange(pos, 0)
                && level.mayInteract(player, pos) && level.getBlockEntity(pos) instanceof JigTableEntity table
                && table.active(level) ? table : null;
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                     Player player, InteractionHand hand, BlockHitResult hit) {
        if (held.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (hit.getDirection() == Direction.UP) return super.useItemOn(held, state, level, pos, player, hand, hit);
        if (player.isSecondaryUseActive() || hand != InteractionHand.MAIN_HAND || held.is(ContentRegistry.POWER_PROBE.get()))
            return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer) {
            JigTableEntity table = accessible(server, pos, player);
            if (table == null) return InteractionResult.FAIL;
            viewer.sendOverlayMessage(table.setSample(server, held,
                    viewer.getOffhandItem().is(ContentRegistry.LOT_GATE_ITEM.get())));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (hit.getDirection() == Direction.UP) return super.useWithoutItem(state, level, pos, player, hit);
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer) {
            JigTableEntity table = accessible(server, pos, player);
            if (table == null) return InteractionResult.FAIL;
            if (player.isSecondaryUseActive()) viewer.sendOverlayMessage(table.release(server, viewer));
            else if (table.blank() && !table.isEmpty()) viewer.sendOverlayMessage(table.capture(server));
            else if (!MachinePortsMenu.open(viewer, pos)) viewer.sendOverlayMessage(table.read());
        }
        return InteractionResult.SUCCESS;
    }
}
