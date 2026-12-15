package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.press.PressRule;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// 两个轴口分别朝正面和顺时针相邻面，传动方向不限。
public final class ShaftElbowBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            box(3, 3, 3, 13, 13, 13), box(5, 5, 0, 11, 11, 3), box(13, 5, 5, 16, 11, 11)));

    public ShaftElbowBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        /// 镜像会反转两口的顺序，因此由原来的第二口确定新的正面。
        if (mirror == Mirror.NONE) return state;
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING).getClockWise()));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    /// 两侧各留至少一节横轴，弯头也占一节长度。
    static @Nullable Direction turn(BlockState state, Direction travel, int distance, int previousTurn) {
        if (previousTurn != 0 || distance <= 1 || distance >= PressRule.MAX_SHAFTS) return null;
        return otherPort(state.getValue(FACING), travel.getOpposite());
    }

    public static @Nullable Direction otherPort(Direction first, Direction entry) {
        Direction second = first.getClockWise();
        if (entry == first) return second;
        return entry == second ? first : null;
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
        Direction first = state.getValue(FACING);
        return Component.translatable("status.veilmatics.shaft_elbow.ports",
                Component.translatable("hud.veilmatics." + first.getSerializedName()),
                Component.translatable("hud.veilmatics." + first.getClockWise().getSerializedName()));
    }
}
