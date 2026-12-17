package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// The jaws point to the watched bin; they never consume a sample or
/// occupy the face where the delivery belt enters the bin.
public final class RestockGaugeBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    private static final VoxelShape[] SHAPES = {
            Block.box(1, 0, 2, 15, 5, 14), Block.box(1, 11, 2, 15, 16, 14),
            Block.box(1, 2, 0, 15, 14, 5), Block.box(1, 2, 11, 15, 14, 16),
            Block.box(0, 2, 1, 5, 14, 15), Block.box(11, 2, 1, 16, 14, 15)
    };

    public RestockGaugeBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.DOWN));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var state = aim(level, pos, defaultBlockState(), context.getClickedFace().getOpposite());
        var base = PowerCableBlock.loaded(level, pos.relative(state.getValue(FACING)));
        return base != null && WorksCrateBlock.accepts(base) ? state : null;
    }

    public static BlockState aim(Level level, BlockPos pos, BlockState shell, Direction manual) {
        Direction sole = null;
        for (var towards : Direction.values()) {
            var other = PowerCableBlock.loaded(level, pos.relative(towards));
            if (other == null || !WorksCrateBlock.accepts(other)) continue;
            if (towards == manual) return shell.setValue(FACING, manual);
            if (sole != null) return shell.setValue(FACING, manual);
            sole = towards;
        }
        return shell.setValue(FACING, sole == null ? manual : sole);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES[state.getValue(FACING).get3DDataValue()];
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override public RestockGaugeEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RestockGaugeEntity(pos, state);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof RestockGaugeEntity meter) meter.sample(level);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof RestockGaugeEntity meter ? meter.signal() : 0;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof RestockGaugeEntity meter ? meter.readout(level)
                : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        boolean ticket = stack.getItem() instanceof KitDocketItem && !player.isSecondaryUseActive();
        if (hand != InteractionHand.MAIN_HAND || stack.getItem() instanceof PowerProbeItem
                || !ticket && !stack.isEmpty() && (player.isSecondaryUseActive() || !stack.isComponentsPatchEmpty()
                    || CraneManifest.article(stack) != stack.getItem())) return InteractionResult.PASS;
        if (!TransportBlock.canUseTransport(level, pos, player, true) || !hit.getBlockPos().equals(pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(level.getBlockEntity(pos) instanceof RestockGaugeEntity meter) || meter.getBlockState() != state
                    || !ItemStack.matches(stack, player.getMainHandItem())) return InteractionResult.FAIL;
            if (ticket) {
                var bill = stack.get(ContentRegistry.EQUIPMENT_BILL.get());
                var batch = bill == null ? null : RestockSet.from(bill, 1);
                if (batch == null) {
                    player.sendOverlayMessage(Component.translatable("status.veilmatics.restock_gauge.oversize"));
                    return InteractionResult.FAIL;
                }
                meter.prime(batch);
                meter.publish(server);
            } else meter.adjust(server, stack, player.isSecondaryUseActive());
            player.sendOverlayMessage(meter.readout(server));
        }
        return InteractionResult.SUCCESS;
    }
}
