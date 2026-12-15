package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import io.github.tki_sor.veilmatics.simulation.thermal.AlloyFurnaceRule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/// 后方进铁板，顶部进煤或木炭，正面出钢板。红石信号暂停整炉。
public final class AlloyFurnaceBlock extends Block {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty PROGRESS = IntegerProperty.create("progress", 0, AlloyFurnaceRule.STEPS - 1);
    public static final IntegerProperty HEAT = IntegerProperty.create("heat", 0, AlloyFurnaceRule.PLATES_PER_FUEL);
    private static final String STATUS = "status.veilmatics.alloy_furnace.";

    public AlloyFurnaceBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH).setValue(PROGRESS, 0).setValue(HEAT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PROGRESS, HEAT);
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
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    /// 比较器直接读出余热可交付的钢板数，暂停时数值保持不变。
    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return state.getValue(HEAT);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(HEAT) != 0) level.updateNeighbourForOutputSignal(pos, this);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && old.getBlock() != this) {
            server.scheduleTick(pos, this, AlloyFurnaceRule.STEP_TICKS);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.scheduleTick(pos, this, AlloyFurnaceRule.STEP_TICKS);
        if (level.hasNeighborSignal(pos)) return;

        Direction front = state.getValue(FACING);
        var batch = new AlloyFurnaceRule(state.getValue(PROGRESS), state.getValue(HEAT));
        SlotChange output = output(level, pos.relative(front));
        SlotChange plate = output != null && batch.needsPlate() ? plate(level, pos.relative(front.getOpposite())) : null;
        SlotChange fuel = output != null && batch.needsFuel() && (!batch.needsPlate() || plate != null)
                ? fuel(level, pos.above()) : null;
        var next = batch.next(output != null, plate != null, fuel != null);
        if (next == batch) return;

        BlockState updated = state.setValue(PROGRESS, next.progress()).setValue(HEAT, next.heat());
        if (!level.setBlock(pos, updated, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return;
        if (plate != null) plate.apply();
        if (fuel != null) fuel.apply();
        if (next.progress() == 0) {
            output.apply();
            FrontierOrders.alloyPlate(level);
        }
        if (next.heat() != batch.heat()) level.updateNeighbourForOutputSignal(pos, this);
    }

    private static SlotChange plate(ServerLevel level, BlockPos pos) {
        return MechanicalPressBlock.findInput(level, pos, ContentRegistry.IRON_PLATE.get().getDefaultInstance());
    }

    private static SlotChange fuel(ServerLevel level, BlockPos pos) {
        SlotChange coal = MechanicalPressBlock.findInput(level, pos, Items.COAL.getDefaultInstance());
        return coal != null ? coal : MechanicalPressBlock.findInput(level, pos, Items.CHARCOAL.getDefaultInstance());
    }

    private static SlotChange output(ServerLevel level, BlockPos pos) {
        return MechanicalPressBlock.findOutput(level, pos, ContentRegistry.STEEL_PLATE.get().getDefaultInstance());
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof BlockItem ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                              Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server) {
            Component phase = Component.translatable(STATUS + phase(server, pos, state));
            player.sendOverlayMessage(Component.translatable(STATUS + "summary", phase, state.getValue(HEAT),
                    state.getValue(PROGRESS)));
        }
        return InteractionResult.SUCCESS;
    }

    private static String phase(ServerLevel level, BlockPos pos, BlockState state) {
        if (level.hasNeighborSignal(pos)) return "paused";
        Direction front = state.getValue(FACING);
        BlockPos outlet = pos.relative(front);
        if (output(level, outlet) == null) {
            return MechanicalPressBlock.inventory(level, outlet) == null ? "outlet" : "output_full";
        }
        boolean idle = state.getValue(PROGRESS) == 0;
        if (idle && plate(level, pos.relative(front.getOpposite())) == null) return "no_input";
        if (state.getValue(HEAT) == 0 && fuel(level, pos.above()) == null) return "no_fuel";
        return idle ? "ready" : "working";
    }
}
