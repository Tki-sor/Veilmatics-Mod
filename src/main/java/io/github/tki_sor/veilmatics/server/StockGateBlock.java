package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.TriState;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/// A mechanical escapement: one brass jaw against a store, the other five faces
/// are available to adjacent pickups. No new inventory and no powered route.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class StockGateBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> SOURCE = BlockStateProperties.FACING;
    private static final VoxelShape BODY = Shapes.or(
            box(0, 0, 0, 16, 7, 16), box(2, 7, 2, 14, 12, 14));

    public StockGateBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(SOURCE, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SOURCE);
    }

    public static boolean storage(BlockState state) {
        return WorksCrateBlock.dock(state) || state.is(Blocks.CHEST);
    }

    public static boolean attaches(ItemStack held) {
        return held.is(ContentRegistry.STOCK_GATE_ITEM.get()) || held.is(ContentRegistry.RESTOCK_GAUGE_ITEM.get());
    }

    public static boolean accepts(ItemStack held, BlockState base) {
        return held.is(ContentRegistry.RESTOCK_GAUGE_ITEM.get()) ? WorksCrateBlock.accepts(base)
                : held.is(ContentRegistry.STOCK_GATE_ITEM.get()) && storage(base);
    }

    /// A deliberate attachment should fit the gate, gauge or optical terminal, not open the box.
    /// Let vanilla check the hit, placement, inventory and permissions in the normal item path.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fit(PlayerInteractEvent.RightClickBlock event) {
        boolean post = event.getItemStack().is(ContentRegistry.MOON_POST_ITEM.get());
        if (event.getHand() != InteractionHand.MAIN_HAND || !(post || attaches(event.getItemStack()))
                || !event.getUseBlock().isDefault() || event.getUseItem().isFalse() || event.getFace() == null
                || !event.getItemStack().getComponentsPatch().isEmpty()) return;
        var player = event.getEntity();
        var level = event.getLevel();
        var store = event.getPos();
        if (player.isSpectator() || !player.mayBuild() || !player.isWithinBlockInteractionRange(store, 0.0)
                || !level.mayInteract(player, store)) return;
        var backing = PowerCableBlock.loaded(level, store);
        if (backing == null || !(post ? MoonPostBlock.store(backing) : accepts(event.getItemStack(), backing))) return;
        var seat = store.relative(event.getFace());
        var free = PowerCableBlock.loaded(level, seat);
        if (free != null && free.isAir() && level.mayInteract(player, seat)) event.setUseBlock(TriState.FALSE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var inlet = context.getClickedFace().getOpposite();
        var behind = context.getLevel().getBlockState(context.getClickedPos().relative(inlet));
        if (!storage(behind)) inlet = context.getHorizontalDirection();
        return defaultBlockState().setValue(SOURCE, inlet);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(SOURCE, rotation.rotate(state.getValue(SOURCE)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(SOURCE)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY;
    }

    @Override
    public StockGateEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StockGateEntity(pos, state);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof StockGateEntity gate) gate.refresh(level, false);
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof StockGateEntity gate ? gate.read(level)
                : Component.translatable("status.veilmatics.stock_gate.blank");
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || stack.is(ContentRegistry.POWER_PROBE.get())
                || !stack.isEmpty() && (player.isSecondaryUseActive() || !stack.getComponentsPatch().isEmpty()))
            return InteractionResult.PASS;
        if (!player.mayBuild() || player.isSpectator() || !player.isWithinBlockInteractionRange(pos, 0.0)
                || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (player.level() != level || !player.isAlive() || !hit.getBlockPos().equals(pos)
                    || !(server.getBlockEntity(pos) instanceof StockGateEntity gate)) return InteractionResult.FAIL;
            if (player.isSecondaryUseActive() && stack.isEmpty()) {
                Direction face = hit.getDirection();
                if (face != state.getValue(SOURCE) && server.setBlock(pos, state.setValue(SOURCE, face), Block.UPDATE_ALL))
                    gate.reorient(server);
            } else gate.select(server, stack);
            player.sendOverlayMessage(gate.read(server));
        }
        return InteractionResult.SUCCESS;
    }
}
