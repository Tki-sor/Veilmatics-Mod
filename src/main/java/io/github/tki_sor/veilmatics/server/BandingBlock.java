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
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import net.minecraft.world.level.redstone.Orientation;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/// Belts, chutes and power may approach from any free face. A plain crate
/// cannot indicate direction, so only those use the two roller ends.
public final class BandingBlock extends BaseEntityBlock implements PowerInlet, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final Map<Direction, VoxelShape> SHAPE = Shapes.rotateAll(Shapes.or(
            box(1, 0, 0, 15, 6, 16), box(0, 5, 4, 4, 15, 12),
            box(12, 5, 4, 16, 15, 12), box(4, 13, 5, 12, 16, 11)));

    public BandingBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter getter, BlockPos pos, CollisionContext context) {
        return SHAPE.get(state.getValue(FACING));
    }

    @Override public boolean acceptsPower(BlockState state, Direction side) { return true; }

    @Override public BandingEntity newBlockEntity(BlockPos pos, BlockState state) { return new BandingEntity(pos, state); }

    @Override protected void tick(BlockState state, ServerLevel server, BlockPos pos, RandomSource random) {
        if (server.getBlockEntity(pos) instanceof BandingEntity press) press.step(server);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                   @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && server.getBlockEntity(pos) instanceof BandingEntity press)
            press.nearby(server);
    }

    @Override public Component readStatus(ServerLevel server, BlockPos pos, BlockState state) {
        return server.getBlockEntity(pos) instanceof BandingEntity press ? press.read(server)
                : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || stack.is(ContentRegistry.POWER_PROBE.get())
                || !stack.isEmpty() && (player.isSecondaryUseActive() || !ParcelItem.loose(stack)))
            return InteractionResult.PASS;
        if (!player.mayBuild() || player.isSpectator() || !player.isAlive() || player.level() != level
                || !hit.getBlockPos().equals(pos) || !player.isWithinBlockInteractionRange(pos, 0.0)
                || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server && server.getBlockEntity(pos) instanceof BandingEntity press) {
            if (player.isSecondaryUseActive()) press.reclaim(server, player);
            else press.choose(server, stack);
            player.sendOverlayMessage(press.read(server));
        }
        return InteractionResult.SUCCESS;
    }
}
