package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.CondensingJacket;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Dissolve sand in pressurized water and grow two thin quartz plates on a seed.
/// Mounting a cold tank seals the return; a hot jacket stalls rather than venting.
public final class CrystalRetortBlock extends Block implements PowerInlet, ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final int WORK_J = CondensingJacket.HEAT_PER_BATCH_J, CYCLE = 80, PLATES = 2;
    public static final int ONCE_MB = ProcessWater.BUCKET_MB, MAKEUP_MB = ONCE_MB / 4;
    public static final int OPEN = 0, REFLUX = 1, PRIME = 2, HOT = 3, CUT = 4;
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            Block.box(0, 0, 0, 16, 3, 16), Block.box(1, 3, 2, 15, 8, 15),
            Block.box(2, 8, 3, 14, 14, 14), Block.box(4, 14, 5, 12, 16, 12),
            Block.box(4, 3, 0, 12, 6, 2)));

    public CrystalRetortBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public boolean acceptsPower(BlockState state, Direction face) { return face == Direction.DOWN; }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var unit = ProcessBuffer.get(level, pos, true);
        if (unit != null && unit.getBlockState() == state && level.isAreaLoaded(pos, 1)) {
            if (unit.hatch != null) unit.hatch.flush(level);
            if (!unit.isRemoved() && level.getBlockState(pos) == state) {
                unit.checkingOutputs = true;
                unit.refused = null;
                try {
                    process(level, pos, state, unit, MachinePorts.resolve(level, pos, state));
                } finally {
                    unit.checkingOutputs = false;
                }
            }
        }
        var live = PowerCableBlock.loaded(level, pos);
        if (live != null && live.is(this)) level.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    static int jacket(ServerLevel level, BlockPos cold) {
        return circuit(ProcessBuffer.cooling(level, cold));
    }

    static int circuit(@Nullable CondensingJacket tank) {
        if (tank == null) return OPEN;
        if (!tank.primed()) return PRIME;
        return tank.canAccept() ? REFLUX : HOT;
    }

    public static int waterCost(int circuit) { return circuit == OPEN ? ONCE_MB : MAKEUP_MB; }

    private static void process(ServerLevel level, BlockPos pos, BlockState state, ProcessBuffer unit, MachinePorts ports) {
        var cold = pos.relative(ports.side(COOLING));
        if (!PowerCableBlock.activePosition(level, cold)) return;
        boolean sealed = level.getBlockState(cold).getBlock() instanceof SurgeTankBlock;
        int circuit = sealed ? REFLUX : OPEN;
        if (level.hasNeighborSignal(pos)) {
            report(level, pos, ports, PAUSED, circuit, null);
            return;
        }
        var plan = new Batch(level);
        Role blocked = reserve(plan, pos, ports);
        if (blocked != null) {
            report(level, pos, ports, blocked == PRODUCT ? JAMMED : NO_STOCK, circuit, blocked);
            return;
        }
        int demand = waterCost(circuit);
        if (unit.waterMb() < demand) {
            report(level, pos, ports, DRY, circuit, WATER);
            return;
        }
        if (sealed) {
            int contact = jacket(level, cold);
            if (contact != REFLUX) {
                report(level, pos, ports, DRY, contact, COOLING);
                return;
            }
        }

        int before = unit.joules();
        var stage = GridWork.advance(level, pos, state, WORK_J, CYCLE);
        if (unit.isRemoved() || !ports.holds(level, pos, state)) return;
        var plate = ContentRegistry.SILICA_PLATE.get();
        if (stage != GridWork.READY) {
            boolean paid = unit.joules() > before;
            if (paid) WorkshopMeter.observe(unit, level.getGameTime(), plate, 0, true);
            report(level, pos, ports, paid ? RUNNING : UNPOWERED, circuit, paid ? null : POWER);
            return;
        }

        /// Drawing power can change a neighbour. Revalidate both input streams,
        /// the outfeed and the condenser before debiting any of them.
        if (level.hasNeighborSignal(pos) || !PowerCableBlock.activePosition(level, cold)
                || sealed != (level.getBlockState(cold).getBlock() instanceof SurgeTankBlock)) return;
        try (var water = ProcessBuffer.reserveWater(level, pos, demand)) {
            if (water == null) return;
            var live = new Batch(level);
            if (reserve(live, pos, ports) != null || unit.isRemoved() || !ports.holds(level, pos, state)
                    || unit.joules() < WORK_J) return;
            if (sealed && !ProcessBuffer.absorb(level, cold)) return;
            GridWork.spend(level, pos, state, WORK_J);
            live.release();
            water.commit();
        }
        PlantMilestone.SILICA.earn(level);
        if (unit.isRemoved() || !ports.holds(level, pos, state)) return;
        WorkshopMeter.observe(unit, level.getGameTime(), plate, PLATES, true);
        report(level, pos, ports, RUNNING, circuit | CUT, null);
    }

    private static @Nullable Role reserve(Batch batch, BlockPos pos, MachinePorts ports) {
        var level = batch.level();
        var rear = pos.relative(ports.side(FEED));
        var side = pos.relative(ports.side(REAGENT));
        var out = pos.relative(ports.side(PRODUCT));
        var sand = WorkshopHatch.input(level, pos, FEED, rear);
        if (sand == null || !ComparatorOutput.canNotify(level, rear) || !batch.reserve(sand, Items.SAND, -1)) return FEED;
        var seed = WorkshopHatch.input(level, pos, REAGENT, side);
        if (seed == null || !ComparatorOutput.canNotify(level, side) || !batch.reserve(seed, Items.AMETHYST_SHARD, -1))
            return REAGENT;
        if (!ComparatorOutput.canNotify(level, out)
                || !batch.publish(pos, PRODUCT, out, ContentRegistry.SILICA_PLATE.get(), PLATES)) return PRODUCT;
        return null;
    }

    private static void report(ServerLevel level, BlockPos pos, MachinePorts ports, int mode,
                               int recipe, @Nullable Role fault) {
        ProcessBuffer.signal(level, pos, mode, recipe, false, CellEnvelope.outlets(ports, false), 0, fault);
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                     Player player, InteractionHand hand, BlockHitResult hit) {
        if (ProcessBuffer.bucket(stack))
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server
                && (player.isSecondaryUseActive() || !MachinePortsMenu.open(actor, pos)))
            actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var cold = pos.relative(MachinePorts.resolve(level, pos, state).side(COOLING));
        int circuit = jacket(level, cold);
        int paid = EnergyBuffer.storedJ(level, pos, state);
        return Component.translatable("status.veilmatics.crystal_retort.read",
                Component.translatable("status.veilmatics.crystal_retort.loop." + circuit),
                EngineeringUnits.volume(ProcessBuffer.water(level, pos)), Math.clamp(paid * 100 / WORK_J, 0, 100));
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
    }
}
