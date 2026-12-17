package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.MineCycle;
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

import static io.github.tki_sor.veilmatics.server.PoweredMineBlock.SORTING_ROUTE;

public final class RiffleBlock extends MineralMillBlock {
    public static final int WORK_J = 2000, WASH_MB = 250, CYCLE = 40;
    public static final int IRON = 1, COPPER = 2, WHITE = 8, CRUSHED = 16;
    public static final int RICH = 11, TAIL = 3;
    private static final String KEY = "status.veilmatics.riffle_table.";
    private static final VoxelShape BED = Block.box(0, 0, 0, 16, 13, 16);

    public RiffleBlock(BlockBehaviour.Properties properties) {
        super(properties, WORK_J, CYCLE, WASH_MB);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(SORTING_ROUTE, PoweredMineBlock.SortingRoute.DEFAULT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SORTING_ROUTE);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return BED;
    }

    static boolean ferrous(Item material) {
        return material == Items.RAW_IRON || material == ContentRegistry.CRUSHED_IRON.get();
    }

    static boolean cuprous(Item material) {
        return material == Items.RAW_COPPER || material == ContentRegistry.CRUSHED_COPPER.get();
    }

    @Override boolean accepts(Item material) { return ferrous(material) || cuprous(material); }

    public static int yieldOf(boolean primary, boolean crushed) {
        return crushed ? (primary ? RICH : TAIL) : (primary ? MineCycle.MAIN_NUGGETS : MineCycle.SECONDARY_NUGGETS);
    }

    @Override Cuts cuts(BlockState state, Item material) {
        boolean iron = ferrous(material);
        boolean crushed = material != Items.RAW_IRON && material != Items.RAW_COPPER;
        boolean white = state.getValue(SORTING_ROUTE).ironFirst(iron);
        int program = (iron ? IRON : COPPER) | (white ? WHITE : 0) | (crushed ? CRUSHED : 0);
        return new Cuts(program, white ? Items.IRON_NUGGET : Items.COPPER_NUGGET, yieldOf(white == iron, crushed),
                white ? Items.COPPER_NUGGET : Items.IRON_NUGGET, yieldOf(white != iron, crushed));
    }

    @Override void delivered(ServerLevel level, int program) {
        if ((program & CRUSHED) != 0) PlantMilestone.WASHED.earn(level);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        if (ProcessBuffer.bucket(stack))
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer actor) || !(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!player.isSecondaryUseActive()) {
            MachinePortsMenu.open(actor, pos);
            return InteractionResult.SUCCESS;
        }
        if (!MachinePorts.permitted(actor, server, pos) || level.getBlockState(pos) != state) return InteractionResult.FAIL;
        var next = state.cycle(SORTING_ROUTE);
        if (!level.setBlock(pos, next, UPDATE_ALL)) return InteractionResult.FAIL;
        player.sendOverlayMessage(route(next));
        return InteractionResult.SUCCESS;
    }

    private static Component route(BlockState state) {
        return Component.translatable(KEY + state.getValue(SORTING_ROUTE).getSerializedName());
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var tank = ProcessBuffer.get(level, pos, false);
        return Component.translatable(KEY + "read", route(state), tank == null ? 0 : tank.waterMb(),
                tank == null ? 0 : progress(tank));
    }
}
