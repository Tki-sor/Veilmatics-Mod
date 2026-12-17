package io.github.tki_sor.veilmatics.server;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Passive magazine above a locator. The existing alignment stroke drives
/// the grippers; there is no separate inventory, timer or recipe cache.
public final class AssemblyGantryBlock extends Block implements PowerProbeItem.LocalReadout {
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            box(.25, 0, .25, 2.5, 7, 15.75), box(13.5, 0, .25, 15.75, 7, 15.75),
            box(2.5, 2.5, 11.25, 13.5, 8.5, 15.5), box(2.5, 2.5, 1, 13.5, 4, 3)));

    public AssemblyGantryBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HORIZONTAL_FACING);
    }

    public static @Nullable BlockState fit(Level level, BlockPos pos) {
        var bed = PowerCableBlock.loaded(level, pos.below());
        if (bed == null || !(bed.getBlock() instanceof LocatorTableBlock) || BeltLayout.inHoistWay(level, pos))
            return null;
        return ContentRegistry.ASSEMBLY_GANTRY.get().defaultBlockState()
                .setValue(HORIZONTAL_FACING, bed.getValue(TransferTrayBlock.FACE));
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return fit(context.getLevel(), context.getClickedPos());
    }

    static boolean fits(BlockState head, @Nullable BlockState bed) {
        return bed != null && bed.getBlock() instanceof LocatorTableBlock
                && head.getValue(HORIZONTAL_FACING) == bed.getValue(TransferTrayBlock.FACE);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(HORIZONTAL_FACING));
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return fits(state, level.getBlockState(pos.below()));
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        return side == Direction.DOWN && !fits(state, neighbor) ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(HORIZONTAL_FACING, rotation.rotate(state.getValue(HORIZONTAL_FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(HORIZONTAL_FACING)));
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos.below()) instanceof LocatorTableEntity bed && bed.active(level)
                ? bed.read() : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (player.isSecondaryUseActive() || hand != InteractionHand.MAIN_HAND || stack.is(ContentRegistry.POWER_PROBE.get()))
            return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer) {
            if (!MachinePorts.permitted(viewer, server, pos) || !MachinePorts.permitted(viewer, server, pos.below())
                    || !(server.getBlockEntity(pos.below()) instanceof LocatorTableEntity bed) || !bed.active(server))
                return InteractionResult.FAIL;
            viewer.sendOverlayMessage(bed.loadProgram(server, viewer, stack));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player) || player.isSecondaryUseActive()) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer)
            viewer.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
}
