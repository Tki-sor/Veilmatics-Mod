package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import io.github.tki_sor.veilmatics.server.PowerCableBlock.Finding;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// 供出第一份电时退空匣，剩余四份只记在供电台里。
public final class MoonCellGeneratorBlock extends Block implements PowerProbeItem.LocalReadout, EnergyBuffer.Host {
    public static final int PULSES_PER_CELL = 5;
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty CHARGE = IntegerProperty.create("charge", 0, PULSES_PER_CELL - 1);
    private static final String STATUS = "status.veilmatics.moon_cell_generator.";

    public MoonCellGeneratorBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(CHARGE, 0));
    }

    @Override public MoonArmature newBlockEntity(BlockPos pos, BlockState state) {
        return new MoonArmature(pos, state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, CHARGE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return state.getValue(CHARGE);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
        if (state.getValue(CHARGE) > 0) ComparatorOutput.update(level, pos, this);
    }

    public static boolean canDraw(ServerLevel level, BlockPos pos, Direction output) {
        return canDraw(level, pos, output, pos.relative(output));
    }

    public static boolean draw(ServerLevel level, BlockPos pos, Direction output) {
        return draw(level, pos, output, pos.relative(output));
    }

    /// 测电笔在铜缆上只读可用电源，此时还没有具体负载。
    public static boolean canDraw(ServerLevel level, BlockPos pos, Direction output, @Nullable BlockPos consumer) {
        return supply(level, pos, output, consumer, false, null);
    }

    public static boolean draw(ServerLevel level, BlockPos pos, Direction output, BlockPos consumer) {
        return supply(level, pos, output, consumer, true, null);
    }

    /// 线路已确认电源及其区块。一次预查同时判定能否供电和换匣是否共箱。
    static Finding inspectLoad(ServerLevel level, BlockPos pos, BlockState state, Direction output, BlockPos consumer) {
        if (MachinePorts.resolved(level, pos, Role.POWER_OUT, state.getValue(FACING)) != output) return Finding.UNAVAILABLE;
        Pulse pulse = preview(level, pos, state, consumer, null);
        if (pulse.next != null) return Finding.READY;
        return pulse.phase.equals("shared") ? Finding.SHARED_CELL_BOX : Finding.UNAVAILABLE;
    }

    static boolean supply(ServerLevel level, BlockPos pos, Direction output,
                          @Nullable BlockPos consumer, boolean commit, @Nullable SlotChange plate) {
        boolean success = supplyTerminal(level, pos, output, consumer, commit, plate);
        if (success && commit && level.getBlockEntity(pos) instanceof MoonArmature rotor)
            rotor.deliver(level, level.getGameTime(), io.github.tki_sor.veilmatics.simulation.Electrical.STORAGE_STEP_J);
        return success;
    }

    /// A fractional consumer publishes only what leaves its terminal, not
    /// the whole quantum released internally to meet the current demand.
    static boolean supplyTerminal(ServerLevel level, BlockPos pos, Direction output,
                                  @Nullable BlockPos consumer, boolean commit, @Nullable SlotChange plate) {
        if ((commit && consumer == null) || !PowerCableBlock.activePosition(level, pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof MoonCellGeneratorBlock source) || MachinePorts.resolved(level, pos, Role.POWER_OUT, state.getValue(FACING)) != output) return false;
        Pulse pulse = preview(level, pos, state, consumer, plate);
        if (pulse.next == null) {
            if (commit && level.getBlockEntity(pos) instanceof MoonArmature rotor)
                rotor.hold(level, pulse.refused);
            return false;
        }
        if (!commit) return true;
        if (pulse.hopper != null) {
            if (!pulse.hopper.deliver(level, pos, state, pulse.next)) return false;
        } else {
            if (!level.setBlock(pos, pulse.next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return false;
            level.scheduleTick(pos, source, SteamGeneratorBlock.INTERVAL);
            if (pulse.exchange != null) pulse.exchange.run();
        }
        level.updateNeighbourForOutputSignal(pos, source);
        return true;
    }

    private record Pulse(String phase, @Nullable BlockState next, @Nullable Runnable exchange,
                         @Nullable HopperReturn hopper, @Nullable Direction refused) {
        Pulse(String phase, @Nullable BlockState next, @Nullable Runnable exchange) {
            this(phase, next, exchange, null, null);
        }

        static Pulse refused(String phase, Direction side) { return new Pulse(phase, null, null, null, side); }
        static Pulse blocked(String phase) { return new Pulse(phase, null, null); }
    }

    static String inspectionPhase(ServerLevel level, BlockPos pos, BlockState state) {
        return preview(level, pos, state, null, null).phase;
    }

    private static Pulse preview(ServerLevel level, BlockPos pos, BlockState state, @Nullable BlockPos consumer,
                                 @Nullable SlotChange plate) {
        if (!level.isAreaLoaded(pos, 2)) return Pulse.blocked("unloaded");
        if (level.hasNeighborSignal(pos)) return Pulse.blocked("paused");
        if (level.getBlockTicks().hasScheduledTick(pos, state.getBlock())) return Pulse.blocked("cooling");
        int charge = state.getValue(CHARGE);
        if (charge > 0) return new Pulse("stored", state.setValue(CHARGE, charge - 1), null);

        Direction inlet = MachinePorts.resolved(level, pos, Role.CELL, state.getValue(FACING).getOpposite());
        Direction outlet = MachinePorts.resolved(level, pos, Role.FUEL, Direction.UP);
        BlockPos input = pos.relative(inlet);
        BlockPos output = pos.relative(outlet);
        if (!PowerCableBlock.activePosition(level, input) || !PowerCableBlock.activePosition(level, output)) {
            return Pulse.blocked("unloaded");
        }
        if (MoonCarouselBlock.fitted(level, input)) {
            var stroke = MoonCarouselBlock.prepare(level, input, pos, false);
            return stroke == null ? Pulse.blocked("wheel_wait")
                    : new Pulse("wheel", state.setValue(CHARGE, PULSES_PER_CELL - 1), stroke);
        }
        var top = level.getBlockState(output);
        boolean hopper = top.is(Blocks.HOPPER);
        var rear = hopper ? singleBarrel(level, input) : MechanicalPressBlock.inventory(level, input);
        if (rear == null) return Pulse.blocked(hopper ? "hopper_wait" : "input");
        var charged = state.setValue(CHARGE, PULSES_PER_CELL - 1);
        if (top.isAir()
                && TransportBlockEntity.lockedChute(level, input.below(), ContentRegistry.MOON_CELL.get())) {
            var swap = MoonCellBarrel.plan(level, input, rear);
            if (swap.exchange() == null) {
                return swap.phase().equals("cell_barrel_full") ? Pulse.refused(swap.phase(), inlet) : Pulse.blocked(swap.phase());
            }
            if ((consumer != null && sharesPort(level, input, consumer))
                    || fillsPlateSlot(plate, rear, swap.to())) return Pulse.blocked("shared");
            if (!ComparatorOutput.canNotify(level, input)) return Pulse.blocked("unloaded");
            return new Pulse(swap.phase(), charged, swap.exchange());
        }

        var exchange = new Batch(level);
        if (!exchange.reserve(rear, ContentRegistry.CHARGED_MOON_CELL.get(), -1)) return Pulse.blocked("input");
        if (!hopper && !exchange.reserve(output, ContentRegistry.MOON_CELL.get(), 1)) return Pulse.refused("return", outlet);
        if (consumer != null && (sharesPort(level, input, consumer) || sharesPort(level, output, consumer))) {
            return Pulse.blocked("shared");
        }
        var changes = exchange.changes();
        if (hopper) return HopperReturn.plan(level, input, output, top, changes.getFirst(), charged, outlet);
        var returned = changes.getLast();
        if (fillsPlateSlot(plate, returned.box(), returned.slot())) return Pulse.blocked("shared");
        if (!ComparatorOutput.canMarkChanged(level, input, rear)
                || !ComparatorOutput.canSetItem(level, output, returned.box(), returned.slot())) {
            return Pulse.blocked("unloaded");
        }
        return new Pulse("ready", charged, () -> changes.getFirst().exchangeOne(returned));
    }

    /// 两边都先选第一个空位。压机到出板时会重新选槽，有第二个空位即可共桶。
    private static boolean fillsPlateSlot(@Nullable SlotChange plate, Container box, int slot) {
        if (plate == null || plate.box() != box || plate.slot() != slot) return false;
        for (int i = slot + 1; i < box.getContainerSize(); i++) {
            if (box.getItem(i).isEmpty()) return false;
        }
        return true;
    }

    /// 只交到顶漏斗。侧桶是实物接线，是否以及何时送入由原版漏斗决定。
    private record HopperReturn(SlotChange take, HopperBlockEntity hopper, BlockState top,
                                BarrelBlockEntity target, ItemStack empty) {
        static Pulse plan(ServerLevel level, BlockPos input, BlockPos output, BlockState top,
                          SlotChange take, BlockState charged, Direction outlet) {
            Direction side = top.getValue(HopperBlock.FACING);
            if (!side.getAxis().isHorizontal() || !top.getValue(HopperBlock.ENABLED)) return Pulse.blocked("hopper_wait");
            var destination = output.relative(side);
            if (level.captureBlockSnapshots || Transaction.getLifecycle() != Transaction.Lifecycle.NONE
                    || !PowerCableBlock.activePosition(level, destination)
                    || !ComparatorOutput.canNotify(level, input) || !ComparatorOutput.canNotify(level, output)
                    || !(TransportBlockEntity.present(level, output) instanceof HopperBlockEntity hopper)
                    || hopper.getClass() != HopperBlockEntity.class || hopper.getType() != BlockEntityTypes.HOPPER
                    || hopper.getLevel() != level || !output.equals(hopper.getBlockPos()) || hopper.getBlockState() != top
                    || hopper.getLootTable() != null || hopper.getContainerSize() != HopperBlockEntity.HOPPER_CONTAINER_SIZE)
                return Pulse.blocked("unloaded");
            if (!hopper.isEmpty()) return Pulse.refused("hopper_wait", outlet);
            var target = singleBarrel(level, destination);
            var empty = ContentRegistry.MOON_CELL.get().getDefaultInstance();
            if (target == null || !hopper.canPlaceItem(0, empty) || hopper.getMaxStackSize(empty) < 1
                    || !take.box().canTakeItem(hopper, take.slot(), take.box().getItem(take.slot())))
                return Pulse.blocked("hopper_wait");
            return new Pulse("hopper_ready", charged, null, new HopperReturn(take, hopper, top, target, empty), null);
        }

        boolean deliver(ServerLevel level, BlockPos pos, BlockState state, BlockState charged) {
            var input = pos.relative(MachinePorts.resolved(level, pos, Role.CELL, state.getValue(FACING).getOpposite()));
            var output = pos.relative(MachinePorts.resolved(level, pos, Role.FUEL, Direction.UP));
            var cell = ItemResource.of(ContentRegistry.CHARGED_MOON_CELL.get().getDefaultInstance());
            try (var tx = Transaction.openRoot()) {
                if (VanillaContainerWrapper.of(take.box()).extract(take.slot(), cell, 1, tx) != 1
                        || VanillaContainerWrapper.of(hopper).insert(0, ItemResource.of(empty), 1, tx) != 1) return false;
                int flags = UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE;
                if (PowerCableBlock.loaded(level, pos) != state || !level.setBlock(pos, charged, flags)) return false;
                if (PowerCableBlock.loaded(level, pos) != charged || !PowerCableBlock.activePosition(level, pos)
                        || !level.isAreaLoaded(pos, 2) || level.hasNeighborSignal(pos)
                        || singleBarrel(level, input) != take.box() || !PowerCableBlock.activePosition(level, output)
                        || PowerCableBlock.loaded(level, output) != top || TransportBlockEntity.present(level, output) != hopper
                        || hopper.getBlockState() != top || hopper.getLootTable() != null
                        || singleBarrel(level, output.relative(top.getValue(HopperBlock.FACING))) != target
                        || !ItemStack.matches(take.replacement(), take.box().getItem(take.slot()))
                        || !ItemStack.matches(empty, hopper.getItem(0))) {
                    if (PowerCableBlock.loaded(level, pos) == charged) level.setBlock(pos, state, flags);
                    return false;
                }
                level.scheduleTick(pos, state.getBlock(), SteamGeneratorBlock.INTERVAL);
                tx.commit();
                return true;
            }
        }
    }

    /// 负载在取电前已选好槽位。换匣不能改写这些槽，包含同一只大箱子的另一半。
    private static boolean sharesPort(ServerLevel level, BlockPos box, BlockPos consumer) {
        var neighbor = adjacent(level, box, consumer);
        if (neighbor == null) return false;
        if (!PowerCableBlock.activePosition(level, consumer)) return true;
        var load = PowerCableBlock.loaded(level, consumer);
        if (load == null) return true;
        if (load.is(ContentRegistry.ROCK_CONDENSER.get())) return neighbor.getY() == consumer.getY();
        if (load.is(ContentRegistry.AMETHYST_COLLECTOR.get())) {
            return neighbor.equals(AmethystCollectorBlock.outlet(consumer, load.getValue(AmethystCollectorBlock.INTAKE)));
        }
        if (load.is(ContentRegistry.POWERED_MINE.get())) {
            return neighbor.equals(consumer.relative(load.getValue(PoweredMineBlock.FACING)))
                    || load.getValue(PoweredMineBlock.SORTING) && neighbor.equals(consumer.above());
        }
        if (load.is(ContentRegistry.RIVER_PUMP.get()) || load.is(ContentRegistry.MECHANICAL_PRESS.get())
                || neighbor.getY() == consumer.getY()
                    && (load.is(ContentRegistry.MOON_RESONATOR.get()) || load.is(ContentRegistry.ALLOY_FURNACE.get())
                        || load.is(ContentRegistry.ARCANE_ASSEMBLER.get()))) {
            Direction front = load.getValue(BlockStateProperties.HORIZONTAL_FACING);
            if (neighbor.equals(consumer.relative(front)) || neighbor.equals(consumer.relative(front.getOpposite())))
                return true;
            if (!load.is(ContentRegistry.ARCANE_ASSEMBLER.get())
                    || !ElectricWorkshopBlock.mayUseSideCells(load.getValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE)))
                return false;
            /// 锁芯片不等于四联装。只有单件电装的独立侧桶不参与这批配料。
            if (singleBarrel(level, box) == null) return true;
            var top = singleBarrel(level, consumer.above());
            return top == null || MechanicalPressBlock.hasModule(top, ContentRegistry.MOON_DRIVE.get())
                    || !MechanicalPressBlock.hasModule(top, ContentRegistry.ETCHED_CRYSTAL.get());
        }
        /// 提升机只从下方箱桶取货、向上交货，同层侧箱不占用这两个口。
        if (load.is(ContentRegistry.MECHANICAL_LIFT.get()) && neighbor.getY() == consumer.getY()
                && TransportBlockEntity.present(level, consumer) instanceof TransportBlockEntity lift
                && lift.getBlockState() == load) return false;
        /// 需保护料口的首冲已直接传入压机。普通取力不占用电机同层的侧箱。
        return box.getY() != consumer.getY() || !load.is(ContentRegistry.ELECTRIC_MOTOR.get());
    }

    private static @Nullable BarrelBlockEntity singleBarrel(ServerLevel level, BlockPos port) {
        if (!PowerCableBlock.activePosition(level, port)) return null;
        var state = PowerCableBlock.loaded(level, port);
        if (state == null || !WorksCrateBlock.accepts(state)) return null;
        var box = MechanicalPressBlock.inventoryAtActivePort(level, port, state);
        return box instanceof BarrelBlockEntity barrel && barrel.getClass() == BarrelBlockEntity.class
                && barrel.getLevel() == level && port.equals(barrel.getBlockPos()) ? barrel : null;
    }

    private static @Nullable BlockPos adjacent(ServerLevel level, BlockPos box, BlockPos consumer) {
        if (box.distManhattan(consumer) == 1) return box;
        BlockState state = level.getBlockState(box);
        if (!state.is(Blocks.CHEST) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) return null;
        var other = ChestBlock.getConnectedBlockPos(box, state);
        return other.distManhattan(consumer) == 1 ? other : null;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof BlockItem ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer viewer && MachinePortsMenu.open(viewer, pos)) return InteractionResult.SUCCESS;
        if (level instanceof ServerLevel server) player.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        Direction facing = MachinePorts.resolved(level, pos, Role.POWER_OUT, state.getValue(FACING));
        BlockPos front = pos.relative(facing);
        BlockPos consumer = null;
        if (PowerCableBlock.activePosition(level, front)) {
            BlockState neighbor = level.getBlockState(front);
            if (PowerCableBlock.consumerPort(neighbor, facing.getOpposite())
                    && (!(neighbor.getBlock() instanceof AlloyFurnaceBlock) || AlloyFurnaceBlock.electric(level, front))
                    && (!(neighbor.getBlock() instanceof MoonResonatorBlock) || MoonResonatorBlock.tuned(level, front))) {
                consumer = front;
            }
        }
        int stored = EnergyBuffer.storedJ(level, pos, state);
        String message = stored > 0 && !level.hasNeighborSignal(pos) ? "stored" : preview(level, pos, state, consumer, null).phase;
        return Component.translatable(STATUS + "summary", Component.translatable(STATUS + message),
                EngineeringUnits.energy(stored));
    }
}
