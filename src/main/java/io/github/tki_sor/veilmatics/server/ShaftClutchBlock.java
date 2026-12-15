package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.Drive;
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
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// 占用一节横轴。负载沿轴取力时才读本段的红石信号。
public final class ShaftClutchBlock extends RotatedPillarBlock implements PowerProbeItem.LocalReadout {
    private static final Map<Direction.Axis, VoxelShape> SHAPES =
            Shapes.rotateAllAxis(Shapes.or(box(5, 5, 0, 11, 11, 16), box(3, 3, 5, 13, 13, 11)));

    public ShaftClutchBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.Z));
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return context.getClickedFace().getAxis().isHorizontal() ? super.getStateForPlacement(context) : null;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(AXIS));
    }

    static @Nullable Drive obstruction(ServerLevel level, BlockPos pos, BlockState state, Direction.Axis axis) {
        boolean clutch = state.is(ContentRegistry.SHAFT_CLUTCH.get());
        if (!clutch && !state.is(ContentRegistry.SHAFT.get())) return Drive.NO_SHAFT;
        if (!axis.isHorizontal() || state.getValue(AXIS) != axis) return Drive.MISALIGNED;
        if (!clutch) return null;
        if (!level.isAreaLoaded(pos, 2)) return Drive.UNLOADED;
        return level.hasNeighborSignal(pos) ? Drive.CLUTCH : null;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        return hand == InteractionHand.MAIN_HAND && stack.isEmpty() && player.getOffhandItem().isEmpty()
                ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server) player.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!PowerCableBlock.activePosition(level, pos)) return Component.translatable("status.veilmatics.press.unloaded");
        var stop = obstruction(level, pos, state, state.getValue(AXIS));
        if (stop == null) return Component.translatable("status.veilmatics.shaft_clutch.engaged");
        if (stop == Drive.CLUTCH) return Component.translatable("status.veilmatics.shaft_clutch.open");
        return Component.translatable("status.veilmatics.press." + stop.message);
    }
}
