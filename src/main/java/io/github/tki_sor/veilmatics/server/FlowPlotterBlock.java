package io.github.tki_sor.veilmatics.server;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Six pens on a common drum. A live view is always a one-shot copy: the
/// paper screen has no controls capable of addressing a block or a player.
public final class FlowPlotterBlock extends PipePickupBlock {
    private static final Map<Direction, VoxelShape> BODY = Shapes.rotateAll(Shapes.or(
            box(4.5, 5.5, 0, 11.5, 10.5, 2.5), box(.8, 1, 1.2, 15.2, 15, 7.4),
            box(1.6, 2, 7.4, 14.4, 14, 9.2)));

    public FlowPlotterBlock(Properties settings) { super(settings); }

    @Override public FlowPlotter newBlockEntity(BlockPos pos, BlockState state) {
        return new FlowPlotter(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return BODY.get(state.getValue(FACING));
    }

    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                             @Nullable Direction direction) {
        return direction != null && direction != state.getValue(FACING).getOpposite();
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
                                             @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && !state.getValue(POWERED)
                && TransportBlockEntity.present(server, pos) instanceof FlowPlotter plotter)
            plotter.trigger(server);
    }

    public static Component text(String key, Object... args) {
        return Component.translatable("status.veilmatics.flow_plotter." + key, args);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return LoomGauge.label(level, pos, state, TransportBlockEntity.present(level, pos) instanceof FlowPlotter plotter
                ? plotter.status(level) : text("none"));
    }

    private static @Nullable FlowPlotter local(ServerPlayer actor, ServerLevel level, BlockPos pos,
                                               BlockState state, BlockHitResult hit) {
        return hit.getBlockPos().equals(pos) && MachinePorts.permitted(actor, level, pos)
                && TransportBlockEntity.present(level, pos) instanceof FlowPlotter plotter
                && plotter.getBlockState() == state ? plotter : null;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer actor))
            return InteractionResult.SUCCESS;
        var unit = local(actor, server, pos, state, hit);
        if (unit == null) return InteractionResult.FAIL;
        if (actor.isSecondaryUseActive()) actor.sendOverlayMessage(unit.turn(server));
        else {
            var sheet = unit.snapshot(server);
            if (sheet == null) actor.sendOverlayMessage(unit.status(server));
            else if (!FlowChartMenu.open(actor, sheet)) return InteractionResult.FAIL;
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (!PaperCopy.plain(held)) return super.useItemOn(held, state, level, pos, player, hand, hit);
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer actor))
            return InteractionResult.SUCCESS;
        var unit = local(actor, server, pos, state, hit);
        if (unit == null) return InteractionResult.FAIL;
        var sheet = unit.snapshot(server);
        if (sheet == null) actor.sendOverlayMessage(unit.status(server));
        else if (PaperCopy.issue(actor, hand, FlowChartItem.paper(sheet))) actor.sendOverlayMessage(text("ink"));
        else actor.sendOverlayMessage(text("space"));
        return InteractionResult.SUCCESS;
    }
}
