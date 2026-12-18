package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import static io.github.tki_sor.veilmatics.simulation.DemandWatch.percent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Passive, top-clipped instrument. The copper pickup is never a conductor:
/// putting one over a junction cannot join two independent circuits.
public final class DemandWatchBlock extends Block implements EntityBlock, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> OUTPUT = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty TRIPPED = BlockStateProperties.POWERED;
    private static final String KEY = "status.veilmatics.demand_watch.";
    private static final VoxelShape BODY = Shapes.or(box(4,0,4,12,4,12), box(1,4,1,15,11,15));

    public DemandWatchBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(OUTPUT, Direction.NORTH).setValue(TRIPPED, false));
    }

    @Override public DemandDial newBlockEntity(BlockPos pos, BlockState state) {
        return new DemandDial(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(OUTPUT, TRIPPED);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(OUTPUT, context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(OUTPUT, rotation.rotate(state.getValue(OUTPUT)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(OUTPUT)));
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level instanceof ServerLevel server && TransportBlockEntity.present(server, pos) instanceof DemandDial dial
                ? dial.watch().comparator() : 0;
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }

    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction direction) {
        return direction == state.getValue(OUTPUT).getOpposite();
    }

    @Override protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(TRIPPED) ? 15 : 0;
    }

    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return direction == state.getValue(OUTPUT).getOpposite() ? ownSignal(state, level, pos) : 0;
    }

    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return getSignal(state, level, pos, direction);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        if (state.getValue(TRIPPED)) notifyLine(level, pos, state);
        ComparatorOutput.updateTransport(level, pos, this);
    }

    static void notifyLine(ServerLevel level, BlockPos pos, BlockState state) {
        var side = state.getValue(OUTPUT);
        var pin = pos.relative(side);
        if (!level.isLoaded(pin)) return;
        var orientation = ExperimentalRedstoneUtils.initialOrientation(level, side, null);
        level.neighborChanged(pin, state.getBlock(), orientation);
        if (level.isAreaLoaded(pin, 1)) level.updateNeighborsAtExceptFromFacing(pin, state.getBlock(), side.getOpposite(), orientation);
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                     Player player, InteractionHand hand, BlockHitResult hit) {
        if (!PaperCopy.plain(held) && !(held.getItem() instanceof DemandSlipItem))
            return super.useItemOn(held, state, level, pos, player, hand, hit);
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer viewer) || !MachinePorts.permitted(viewer, server, pos)
                || !level.isAreaLoaded(pos, 2)
                || !(TransportBlockEntity.present(server, pos) instanceof DemandDial dial)) return InteractionResult.FAIL;
        var sheet = viewer.getItemInHand(hand);
        var traced = DemandSlipItem.read(sheet);
        if (traced != null) {
            var support = PowerCableBlock.loaded(server, pos.below());
            if (support == null || (traced.reserve() ? !DemandDial.storage(support)
                    : !dial.connected(support))) {
                viewer.sendOverlayMessage(Component.translatable(KEY + (traced.reserve() ? "storage_only" : "cable_only")));
                return InteractionResult.SUCCESS;
            }
            // Never import a synthetic output state or a foreign peak.
            dial.setNotch(server, traced.pin());
            viewer.sendOverlayMessage(readStatus(server, pos, state));
            return InteractionResult.SUCCESS;
        }
        if (DemandDial.shaft(PowerCableBlock.loaded(server, pos.below()))) {
            viewer.sendOverlayMessage(Component.translatable(KEY + "shaft_paper"));
            return InteractionResult.SUCCESS;
        }
        var tape = dial.print(server);
        if (tape == null) viewer.sendOverlayMessage(Component.translatable(KEY + "wait"));
        else if (sheet.getItem() instanceof DemandSlipItem && viewer.hasInfiniteMaterials()) {
            viewer.setItemInHand(hand, DemandSlipItem.copy(tape));
            viewer.sendOverlayMessage(DemandSlipItem.caption(tape));
        } else if (PaperCopy.issue(viewer, hand, DemandSlipItem.copy(tape)))
            viewer.sendOverlayMessage(DemandSlipItem.caption(tape));
        else viewer.sendOverlayMessage(Component.translatable(KEY + (PaperCopy.plain(sheet) ? "full" : "blank")));
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer viewer) || !(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!MachinePorts.permitted(viewer, server, pos) || !level.isAreaLoaded(pos, 2)
                || !(level.getBlockEntity(pos) instanceof DemandDial dial)) return InteractionResult.FAIL;
        dial.tap(server, player.isSecondaryUseActive());
        viewer.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof DemandDial dial)) return getName();
        var below = PowerCableBlock.loaded(level, pos.below());
        var watch = dial.watch();
        if (DemandDial.shaft(below)) {
            int watts = dial.shaftWatts();
            if (watts < 0) return Component.translatable(KEY + "shaft_detached");
            return Component.translatable(KEY + (watch.shed() ? "shaft_high" : "shaft_read"),
                    EngineeringUnits.power(watts), EngineeringUnits.power(watch.peak()),
                    EngineeringUnits.power(watch.threshold()));
        }
        if (DemandDial.storage(below)) {
            if (!watch.reserve() || watch.incomplete()) return Component.translatable(KEY + "checking");
            String tap = below.getBlock() instanceof PowerAccumulatorBlock ? "bank"
                    : below.getBlock() instanceof SwitchyardBlock && !(below.getBlock() instanceof SwitchyardBlock.Cell) ? "yard" : "cell";
            return Component.translatable(KEY + tap, percent(watch.reading()), percent(watch.peak()))
                    .append(Component.translatable(KEY + (watch.shed() ? "release" : "protect"),
                            percent(watch.threshold()) + (watch.shed() ? 10 : 0)));
        }
        if (watch.reserve()) return Component.translatable(KEY + "checking");
        var trip = EngineeringUnits.power(watch.threshold());
        var peak = EngineeringUnits.power(watch.peak());
        if (below != null && Conduits.is(below) && dial.contact() > 0 && dial.pickup() == null)
            return Component.translatable(KEY + "missing");
        if (below == null || !dial.connected(below))
            return Component.translatable(KEY + "off", peak, trip);
        var load = Component.literal(EngineeringUnits.power(watch.watts()));
        var wire = dial.pickup();
        if (wire != null) {
            var band = Component.translatable(KEY + (wire.y() < 8 ? "bottom" : wire.y() > 8 ? "top" : "middle"));
            var local = Component.empty();
            if (wire.z() != 8) local.append(Component.translatable("factory.veilmatics.side." + (wire.z() < 8 ? "north" : "south")));
            if (wire.x() != 8) local.append(Component.translatable("factory.veilmatics.side." + (wire.x() < 8 ? "west" : "east")));
            if (wire.x() != 8 || wire.z() != 8) band.append(" ").append(local);
            load = band.append("  ").append(load);
        }
        if (below.getBlock() instanceof WireBridgeBlock)
            load = Component.translatable("status.veilmatics.wire_bridge." + WireBridgeBlock.rail(below, false).getSerializedName())
                    .append(" ").append(load);
        return Component.translatable(KEY + (watch.shed() ? "high" : "read"), load, peak, trip);
    }
}
