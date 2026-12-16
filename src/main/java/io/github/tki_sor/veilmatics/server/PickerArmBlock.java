package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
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


/// The turntable accepts a sample on its jaws, a six-face port profile
/// on its base and a physical teaching point from the next tray touched.
public final class PickerArmBlock extends BaseEntityBlock implements PowerInlet, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Shapes.or(
            box(1, 0, 1, 15, 6, 15), box(4, 6, 4, 12, 11, 12));

    public PickerArmBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace().getOpposite();
        var target = context.getLevel().getBlockState(context.getClickedPos().relative(face));
        if (face.getAxis().isVertical() || !WorksCrateBlock.dock(target)
                && !(target.getBlock() instanceof PalletRackBlock || target.getBlock() instanceof TransportBlock.Belt))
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
        return SHAPE;
    }

    @Override public boolean acceptsPower(BlockState state, Direction side) { return side == state.getValue(FACING).getClockWise(); }

    @Override public PickerArmEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PickerArmEntity(pos, state);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof PickerArmEntity table ? table.output() : 0;
    }

    @Override protected void tick(BlockState state, ServerLevel server, BlockPos pos, RandomSource random) {
        if (server.getBlockEntity(pos) instanceof PickerArmEntity table) table.step(server);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                   @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && server.getBlockEntity(pos) instanceof PickerArmEntity table)
            table.wake(server, 2);
    }

    @Override public Component readStatus(ServerLevel server, BlockPos pos, BlockState state) {
        return server.getBlockEntity(pos) instanceof PickerArmEntity table ? table.read()
                : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos,
                                                           boolean moved) {
        MachinePorts.removed(level, pos);
        ComparatorOutput.update(level, pos, this);
    }

    // Never retain a player, a dimension or a world past departure. A
    // replacement arm at the same coordinates is not the selected equipment.
    private record Lesson(WeakReference<PickerArmEntity> arm, long expires) {}
    private static final Map<ServerPlayer, Lesson> lessons = new WeakHashMap<>();

    private static boolean permitted(ServerLevel level, ServerPlayer player, BlockPos pos) {
        return player.mayBuild() && !player.isSpectator() && player.isWithinBlockInteractionRange(pos, 0)
                && level.mayInteract(player, pos);
    }

    static boolean learn(ServerLevel server, Player actor, TransferTrayEntity tray, int slot) {
        if (!(actor instanceof ServerPlayer player) || !MachineHints.handsEmpty(player)) return false;
        Lesson lesson = lessons.remove(player);
        if (lesson == null || lesson.expires < server.getGameTime()) return false;
        PickerArmEntity arm = lesson.arm.get();
        if (arm == null || !arm.active(server)) return false;
        var pos = arm.getBlockPos();
        if (!permitted(server, player, pos) || !permitted(server, player, tray.getBlockPos())
                || !tray.active(server)) return true;
        var ports = MachinePorts.resolve(server, pos, arm.getBlockState());
        boolean feeds = pos.relative(ports.side(Role.FEED)).equals(tray.getBlockPos());
        boolean fills = pos.relative(ports.side(Role.PRODUCT)).equals(tray.getBlockPos());
        if (feeds == fills || feeds && tray instanceof JigTableEntity) {
            player.sendOverlayMessage(Component.translatable(PickerArmEntity.KEY + "wrong_tray"));
            return true;
        }
        arm.teach(server, feeds ? Role.FEED : Role.PRODUCT, slot);
        player.sendOverlayMessage(arm.setting());
        return true;
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (player.isSecondaryUseActive() || hand != InteractionHand.MAIN_HAND
                || stack.is(ContentRegistry.POWER_PROBE.get()) || !PickerRoute.matches(stack, stack.getItem()))
            return InteractionResult.PASS;
        if (player instanceof ServerPlayer viewer && level instanceof ServerLevel server) {
            if (!permitted(server, viewer, pos) || !(server.getBlockEntity(pos) instanceof PickerArmEntity arm)
                    || !arm.active(server)) return InteractionResult.FAIL;
            lessons.remove(viewer);
            arm.tune(server, arm.pattern() == stack.getItem() ? net.minecraft.world.item.Items.AIR : stack.getItem());
            viewer.sendOverlayMessage(arm.setting());
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer viewer) || !(level instanceof ServerLevel server))
            return InteractionResult.SUCCESS;
        if (!permitted(server, viewer, pos) || !(server.getBlockEntity(pos) instanceof PickerArmEntity arm)
                || !arm.active(server)) return InteractionResult.FAIL;
        Lesson old = lessons.remove(viewer);
        if (!player.isSecondaryUseActive()) {
            if (!MachinePortsMenu.open(viewer, pos)) viewer.sendOverlayMessage(arm.read());
        } else if (arm.reclaim(server, viewer)) {
            viewer.sendOverlayMessage(Component.translatable(PickerArmEntity.KEY + "recovered"));
        } else if (old != null && old.arm.get() == arm && old.expires >= server.getGameTime()) {
            arm.reset(server);
            viewer.sendOverlayMessage(arm.setting());
        } else {
            lessons.put(viewer, new Lesson(new WeakReference<>(arm), server.getGameTime() + 200));
            viewer.sendOverlayMessage(Component.translatable(PickerArmEntity.KEY + "teach"));
        }
        return InteractionResult.SUCCESS;
    }
}
