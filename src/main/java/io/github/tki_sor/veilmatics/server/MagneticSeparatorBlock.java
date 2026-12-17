package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Wet magnetic separation recovers the conductive dust before the lighter
/// suspended grain settles in the side launder. The liquor and feed are paid
/// only after both outlets can take their own cut.
public final class MagneticSeparatorBlock extends MineralMillBlock {
    public static final int GRAINS = 4, WASH_MB = 500, CYCLE = 100, WORK_J = 10_000;
    public static final int CAPACITY_MB = WASH_MB * 4;
    private static final VoxelShape HOUSING = Block.box(0, 0, 0, 16, 14, 16);
    private static final Cuts SEPARATED = new Cuts(1, Items.REDSTONE, 1, Items.CALCITE, 1);

    public MagneticSeparatorBlock(BlockBehaviour.Properties properties) {
        super(properties, WORK_J, CYCLE, WASH_MB);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return HOUSING;
    }

    @Override public int tankCapacity() { return CAPACITY_MB; }
    @Override boolean accepts(Item material) { return material == Items.SAND; }
    @Override int feedCount() { return GRAINS; }
    @Override Cuts cuts(BlockState state, Item material) { return SEPARATED; }
    @Override int strokeMark(int beforeJ, int endPercent) {
        return Math.clamp(beforeJ * 100 / WORK_J, 0, endPercent);
    }

    @Override void delivered(ServerLevel level, int program) {}

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        if (ProcessBuffer.bucket(stack))
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor) MachinePortsMenu.open(actor, pos);
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var unit = ProcessBuffer.get(level, pos, false);
        return Component.translatable("status.veilmatics.magnetic_separator.read",
                unit == null ? 0 : progress(unit), unit == null ? 0 : unit.waterMb());
    }
}
