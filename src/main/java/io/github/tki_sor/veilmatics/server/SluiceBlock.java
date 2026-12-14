package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;

/** 只在水平流动水旁沉积。每秒一步，最后一步与投递同时提交。 */
public final class SluiceBlock extends Block {
    public static final IntegerProperty SECONDS = IntegerProperty.create("seconds", 0, 19);
    public static final IntegerProperty CYCLE = IntegerProperty.create("cycle", 0, 3);
    private static final String STATUS = "status.veilmatics.sluice.";

    public SluiceBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(SECONDS, 0).setValue(CYCLE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SECONDS, CYCLE);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && old.getBlock() != this) {
            server.scheduleTick(pos, this, 20);
        }
    }

    private static boolean flowing(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos neighbor = pos.relative(side);
            if (!MechanicalPressBlock.active(level, neighbor)) continue;
            var fluid = level.getFluidState(neighbor);
            if (fluid.getType() == Fluids.WATER && !fluid.isSource()) return true;
        }
        return false;
    }

    private static Item product(BlockState state) {
        return state.getValue(CYCLE) == 3 ? Items.COPPER_NUGGET : Items.IRON_NUGGET;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.scheduleTick(pos, this, 20);
        if (!flowing(level, pos)) return;
        var output = MechanicalPressBlock.findOutput(level, pos.below(), product(state).getDefaultInstance());
        if (output == null) return;
        boolean ready = state.getValue(SECONDS) == 19;
        BlockState next = state.cycle(SECONDS);
        if (ready) next = next.cycle(CYCLE);
        if (level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE) && ready) {
            output.apply();
        }
    }

    @Override
    protected InteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level,
            BlockPos pos, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof net.minecraft.world.item.BlockItem
                ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server) {
            var nugget = product(state).getDefaultInstance();
            String phase = !flowing(server, pos) ? "water"
                    : MechanicalPressBlock.inventory(server, pos.below()) == null ? "output"
                    : MechanicalPressBlock.findOutput(server, pos.below(), nugget) == null ? "full" : "running";
            player.sendOverlayMessage(Component.translatable(STATUS + "status", nugget.getHoverName(),
                    state.getValue(SECONDS), Component.translatable(STATUS + phase)));
        }
        return InteractionResult.SUCCESS;
    }
}
