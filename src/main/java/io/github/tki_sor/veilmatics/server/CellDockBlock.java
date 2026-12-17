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
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A reversible loading head. Belt direction defines the two ends;
/// polarity defines which cartridge crosses them, never a fixed face.
public final class CellDockBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final BooleanProperty EXPORT_FULL = BooleanProperty.create("export_full");
    private static final VoxelShape SHAPE = Shapes.or(box(0, 0, 0, 16, 7, 16),
            box(3, 7, 3, 13, 10, 13));

    public CellDockBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(EXPORT_FULL, true));
    }

    public static boolean isFull(BlockState state) { return state.getValue(EXPORT_FULL); }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(EXPORT_FULL);
    }

    @Override public CellDockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CellDockEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof CellDockEntity dock ? dock.signal() : 0;
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                              @Nullable Orientation orientation, boolean movedByPiston) {
        if (level instanceof ServerLevel server) server.scheduleTick(pos, this, 1);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof CellDockEntity dock) dock.step(level);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof CellDockEntity dock ? dock.status()
                : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                   Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || stack.getItem() instanceof BlockItem
                || !stack.isEmpty() && !stack.is(ContentRegistry.MOON_CELL.get())
                && !stack.is(ContentRegistry.CHARGED_MOON_CELL.get())) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) {
            if (!(player instanceof ServerPlayer worker) || !MachinePorts.permitted(worker, server, pos)
                    || !TransportBlockEntity.available(server, pos) || !hit.getBlockPos().equals(pos)
                    || !(server.getBlockEntity(pos) instanceof CellDockEntity dock)) return InteractionResult.FAIL;
            dock.use(server, worker, worker.getItemInHand(hand));
        }
        return InteractionResult.SUCCESS;
    }
}
