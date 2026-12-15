package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.ticks.TickPriority;

/// 机内不存料。每批先为全部原料和产物找好槽位，取到一个电脉冲后才一起交割。
public final class ElectricWorkshopBlock extends Block {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final int INTERVAL = 40;
    /// 两机同时请求同一台发电机时，缺电的一台错开一次冷却再试。
    private static final int RETRY = SteamGeneratorBlock.INTERVAL + 1;
    private final boolean assemblesCells;

    public static ElectricWorkshopBlock electrolysis(BlockBehaviour.Properties properties) {
        return new ElectricWorkshopBlock(properties, false);
    }

    public static ElectricWorkshopBlock assembly(BlockBehaviour.Properties properties) {
        return new ElectricWorkshopBlock(properties, true);
    }

    private ElectricWorkshopBlock(BlockBehaviour.Properties properties, boolean assemblesCells) {
        super(properties);
        this.assemblesCells = assemblesCells;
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
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, INTERVAL);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        String phase = process(level, pos, state.getValue(FACING), true);
        boolean produced = phase.equals("assembly") || phase.equals("etching");
        level.scheduleTick(pos, this, phase.equals("power") ? RETRY : INTERVAL,
                produced ? TickPriority.LOW : TickPriority.NORMAL);
    }

    private String process(ServerLevel level, BlockPos pos, Direction front, boolean run) {
        if (level.hasNeighborSignal(pos)) return "paused";
        BlockPos input = pos.relative(front.getOpposite());
        BlockPos output = pos.relative(front);
        var batch = new Batch(level);
        if (assemblesCells) {
            if (!batch.reserve(input, ContentRegistry.STEEL_PLATE.get(), -2)) return "steel";
            if (!batch.reserve(pos.above(), ContentRegistry.ETCHED_CRYSTAL.get(), -1)) return "crystal";
            if (!batch.reserve(output, ContentRegistry.MOON_CELL.get(), 2)) return "full";
        } else {
            if (!level.getBlockState(pos.below()).is(Blocks.WATER)) return "water";
            if (!batch.reserve(input, Items.COPPER_INGOT, -1)) return "copper";
            if (!batch.reserve(pos.above(), Items.AMETHYST_SHARD, -1)) return "amethyst";
            if (!batch.reserve(output, ContentRegistry.ETCHED_CRYSTAL.get(), 1)) return "full";
            if (!batch.reserve(pos.relative(front.getClockWise()), Items.COPPER_NUGGET, 1)) return "byproduct";
        }
        if (run) {
            if (!PowerCableBlock.draw(level, pos)) return "power";
            batch.changes.forEach(SlotChange::apply);
            if (assemblesCells) FrontierOrders.assembledCells(level);
            else FrontierOrders.etchedCrystal(level);
        } else if (!PowerCableBlock.canDraw(level, pos)) return "power";
        return assemblesCells ? "assembly" : "etching";
    }

    /// 一批料可跨槽，正数入箱，负数出箱。各端口不相邻，两个端口不会连成同一只大箱子。
    private record Batch(ServerLevel level, List<SlotChange> changes) {
        Batch(ServerLevel level) { this(level, new ArrayList<>(5)); }

        boolean reserve(BlockPos pos, Item item, int delta) {
            Container box = MechanicalPressBlock.inventory(level, pos);
            if (box == null) return false;
            var plain = item.getDefaultInstance();
            int empty = -1;
            for (int i = 0; i < box.getContainerSize(); i++) {
                ItemStack stack = box.getItem(i);
                if (stack.isEmpty()) {
                    if (empty < 0) empty = i;
                    continue;
                }
                if (!ItemStack.isSameItemSameComponents(stack, plain)) continue;
                int count = stack.getCount();
                int next = delta < 0 ? Math.max(0, count + delta) : Math.min(box.getMaxStackSize(stack), count + delta);
                if (delta > 0 && next <= count) continue;
                changes.add(new SlotChange(box, i, stack.copyWithCount(next)));
                delta -= next - count;
                if (delta == 0) return true;
            }
            if (delta < 0 || empty < 0) return false;
            changes.add(new SlotChange(box, empty, plain.copyWithCount(delta)));
            return true;
        }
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
            String phase = process(server, pos, state.getValue(FACING), false);
            player.sendOverlayMessage(Component.translatable("status.veilmatics.electric." + phase));
        }
        return InteractionResult.SUCCESS;
    }
}
