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
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;


/// The short brass shoe goes towards the die. The other end takes an
/// optional offcut bin; the whole controller can sit under the table.
public final class DieDrumBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    private static final VoxelShape CORE = Shapes.or(
            box(1, 0, 1, 15, 5, 15), box(2, 5, 2, 14, 13, 14));
    private static final VoxelShape[] FORMS = {
            Shapes.or(CORE, box(5, 0, 5, 11, 16, 11)),
            Shapes.or(CORE, box(0, 5, 5, 16, 9, 11)),
            Shapes.or(CORE, box(5, 5, 0, 11, 9, 16))
    };

    public DieDrumBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace().getOpposite();
        BlockPos next = context.getClickedPos().relative(face);
        var level = context.getLevel();
        if (!level.hasChunkAt(next) || !(level.getBlockState(next).getBlock() instanceof JigTableBlock))
            face = context.getHorizontalDirection();
        return defaultBlockState().setValue(FACING, face);
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter getter, BlockPos pos, CollisionContext context) {
        return FORMS[switch (state.getValue(FACING).getAxis()) {
            case Y -> 0;
            case X -> 1;
            case Z -> 2;
        }];
    }

    @Override public DieDrumEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DieDrumEntity(pos, state);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof DieDrumEntity drum ? drum.signal() : 0;
    }

    @Override protected void tick(BlockState state, ServerLevel server, BlockPos pos, RandomSource random) {
        if (server.getBlockEntity(pos) instanceof DieDrumEntity drum) drum.step(server);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                               @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && server.getBlockEntity(pos) instanceof DieDrumEntity drum)
            drum.wake(server, 2);
    }

    @Override public Component readStatus(ServerLevel server, BlockPos pos, BlockState state) {
        return server.getBlockEntity(pos) instanceof DieDrumEntity drum ? drum.read()
                : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos,
                                                           boolean moved) {
        ComparatorOutput.update(level, pos, this);
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                     Player player, InteractionHand hand, BlockHitResult hit) {
        if (held.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!held.is(ContentRegistry.SITE_DOCKET.get()) || player.isSecondaryUseActive()
                || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer) {
            if (held.has(ContentRegistry.PRINT_RUN.get())) {
                viewer.sendOverlayMessage(Component.translatable("screen.veilmatics.kit.run.load"));
                return InteractionResult.SUCCESS;
            }
            var bill = held.get(ContentRegistry.EQUIPMENT_BILL.get());
            if (bill == null || !(server.getBlockEntity(pos) instanceof DieDrumEntity drum)
                    || !drum.allowed(server, viewer)) return InteractionResult.FAIL;
            var tool = viewer.getOffhandItem();
            viewer.sendOverlayMessage(tool.is(ContentRegistry.STOCK_SENSOR_ITEM.get())
                    ? drum.restock(server, viewer, bill)
                    : drum.mount(server, bill, held.has(ContentRegistry.RUN_PAGE.get())
                            || tool.is(ContentRegistry.LOT_GATE_ITEM.get())));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer) {
            if (!(server.getBlockEntity(pos) instanceof DieDrumEntity drum)
                    || !drum.allowed(server, viewer)) return InteractionResult.FAIL;
            viewer.sendOverlayMessage(drum.touch(server, player.isSecondaryUseActive()));
        }
        return InteractionResult.SUCCESS;
    }
}
