package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import io.github.tki_sor.veilmatics.simulation.thermal.AlloyFurnaceRule;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// 按进料与成品接口取铁板、送钢板。炉热用完后先取满桥余热，再用芯片电热或燃料。
public final class AlloyFurnaceBlock extends Block implements PowerProbeItem.LocalReadout, ProcessBuffer.Host {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty PROGRESS = IntegerProperty.create("progress", 0, AlloyFurnaceRule.STEPS - 1);
    public static final IntegerProperty HEAT = IntegerProperty.create("heat", 0, AlloyFurnaceRule.PLATES_PER_FUEL);
    private static final BooleanProperty RECOVERED = BooleanProperty.create("recovered");
    private static final BooleanProperty BACKUP_FUEL = BooleanProperty.create("backup_fuel");
    private static final String STATUS = "status.veilmatics.alloy_furnace.";

    private static final Map<Direction, VoxelShape> OUTLINE = Shapes.rotateHorizontal(Shapes.or(
            box(0, 0, 0, 16, 9, 16),
            box(0, 9, 0, 4, 12, 16),
            box(12, 9, 0, 16, 12, 16),
            box(1, 12, 1, 3, 15, 5),
            box(2, 9, 7, 14, 15, 13),
            box(12, 12, 12, 16, 16, 16)));

    public AlloyFurnaceBlock(BlockBehaviour.Properties properties) {
        super(properties.noOcclusion());
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH).setValue(PROGRESS, 0).setValue(HEAT, 0)
                .setValue(RECOVERED, false).setValue(BACKUP_FUEL, false));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINE.get(state.getValue(FACING));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PROGRESS, HEAT, RECOVERED, BACKUP_FUEL);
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
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    /// 比较器直接读出余热可交付的钢板数，暂停时数值保持不变。
    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return state.getValue(HEAT);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
        if (state.getValue(HEAT) != 0) ComparatorOutput.update(level, pos, this);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && old.getBlock() != this) {
            server.scheduleTick(pos, this, AlloyFurnaceRule.STEP_TICKS);
        }
    }

    private static boolean loaded(ServerLevel level, BlockPos pos) {
        return PowerCableBlock.activePosition(level, pos) && level.isAreaLoaded(pos, 2);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.scheduleTick(pos, this, AlloyFurnaceRule.STEP_TICKS);
        if (!loaded(level, pos)) return;
        var buffer = ProcessBuffer.get(level, pos, false);
        if (buffer != null && buffer.hatch != null) buffer.hatch.flush(level);
        if (PowerCableBlock.loaded(level, pos) != state) return;
        if (SignalLanes.held(level, pos)) {
            ProcessBuffer.signal(level, pos, ProcessBuffer.PAUSED, 0, false);
            return;
        }

        Direction front = state.getValue(FACING);
        var batch = new AlloyFurnaceRule(state.getValue(PROGRESS), state.getValue(HEAT));
        var outlet = pos.relative(MachinePorts.resolved(level, pos, Role.PRODUCT, front));
        var inlet = pos.relative(MachinePorts.resolved(level, pos, Role.FEED, front.getOpposite()));
        SlotChange output = output(level, pos, outlet);
        if (output != null && !output.canSetItem(level, outlet)) output = null;
        SlotChange plate = output != null && batch.needsPlate() ? plate(level, pos, inlet) : null;
        if (plate != null && !plate.canSetItem(level, inlet)) plate = null;
        boolean needsHeat = output != null && batch.needsFuel() && (!batch.needsPlate() || plate != null);
        var bridge = needsHeat ? HeatBridgeBlock.preheat(level, pos, front) : null;
        var top = needsHeat && bridge == null ? MechanicalPressBlock.inventory(level, fuelPort(level, pos)) : null;
        boolean useElectric = needsHeat && bridge == null && heater(level, pos, top) == Heater.CHIP;
        boolean cooled = output != null && batch.withinQuenchWindow() && (useElectric || batch.canQuench());
        boolean pipesReady = cooled && pipedQuench(level, pos);
        SlotChange bucket = cooled && !pipesReady ? quenchWater(level, pos) : null;
        boolean wet = pipesReady || bucket != null;
        int credit = 0;
        boolean powered = false;
        if (useElectric) {
            int before = EnergyBuffer.storedJ(level, pos, state);
            int threshold = batch.thresholdJ(wet);
            if (before < threshold) GridWork.advance(level, pos, state, Electrical.HEATING_J, batch.electricTicks(wet));
            if (PowerCableBlock.loaded(level, pos) != state) return;
            credit = EnergyBuffer.storedJ(level, pos, state);
            powered = credit >= threshold;
            if (!powered && (credit > before || !state.getValue(BACKUP_FUEL))) {
                ProcessBuffer.signal(level, pos, ProcessBuffer.UNPOWERED, 1, false);
                return;
            }
            // A generator can share the very same storage used by a neighbouring machine.
            // Re-resolve its stock after the electrical hand-off before touching the billet.
            if (credit != before) {
                output = output(level, pos, outlet);
                if (output == null || !output.canSetItem(level, outlet)) return;
                if (batch.needsPlate()) {
                    plate = plate(level, pos, inlet);
                    if (plate == null || !plate.canSetItem(level, inlet)) return;
                }
            }
        }
        SlotChange fuel = needsHeat && bridge == null && !powered ? fuel(level, pos, top) : null;
        if (fuel != null && !fuel.canSetItem(level, fuelPort(level, pos))) fuel = null;
        if (needsHeat && bridge == null && !powered && fuel == null && plate != null && top == null)
            fuel = FurnaceFuelPort.reserve(directFurnace(level, pos));
        var heated = bridge != null ? new AlloyFurnaceRule(batch.progress(), 1) : batch;
        boolean canFinish = batch.canQuench() || powered && batch.progress() + 1 == AlloyFurnaceRule.STEPS / 2;
        boolean piped = canFinish && pipesReady;
        SlotChange water = canFinish ? bucket : null;
        var next = powered ? batch.electric(credit, wet)
                : piped || water != null ? batch.quench() : heated.next(output != null, plate != null, fuel != null);
        if (next == heated) {
            int mode = output == null ? ProcessBuffer.JAMMED
                    : useElectric ? ProcessBuffer.UNPOWERED : ProcessBuffer.NO_STOCK;
            Role fault = mode != ProcessBuffer.NO_STOCK ? null
                    : batch.needsPlate() && plate == null ? Role.FEED : Role.FUEL;
            ProcessBuffer.signal(level, pos, mode, useElectric ? 1 : 0, false, fault);
            return;
        }

        boolean recovered = bridge != null || !batch.needsPlate() && state.getValue(RECOVERED);
        BlockState updated = state.setValue(PROGRESS, next.progress()).setValue(HEAT, next.heat())
                .setValue(RECOVERED, recovered && next.progress() != 0);
        if (bridge != null) {
            if (!bridge.begin(level, pos, updated)) return;
        } else if (!level.setBlock(pos, updated, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return;
        if (fuel != null && fuel.box() instanceof FurnaceBlockEntity furnace) {
            var billet = confirmDirectStart(level, pos, updated, furnace, plate);
            if (billet == null) {
                if (PowerCableBlock.loaded(level, pos) == updated)
                    level.setBlock(pos, state, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
                return;
            }
            var bucketBarrel = returnFuelBucket(level, pos, furnace);
            fuel.exchangeOne(billet);
            if (bucketBarrel != null) bucketBarrel.setChanged();
        } else if (fuel != null && fuel.box() instanceof WorkshopHatch.Tray) {
            // A callback on the external stock can dismantle the furnace.
            // Settle the on-board fuel first so it cannot drop a second time.
            fuel.apply();
            if (plate != null) plate.apply();
        } else {
            FurnaceFuelPort.applyInputs(fuel, plate);
        }
        if (next.progress() == 0) {
            FrontierOrders.FactoryReceipt receipt = null;
            if (piped) {
                if (PowerCableBlock.loaded(level, pos) != updated) return;
                try (var debit = ProcessBuffer.reserveWater(level, pos, ProcessWater.TEMPER_MB)) {
                    var destination = output(level, pos, outlet);
                    if (debit == null || destination == null || !destination.canSetItem(level, outlet)
                            || quenchTank(level, pos) == null) {
                        level.setBlock(pos, state, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
                        return;
                    }
                    output = destination;
                    receipt = FrontierOrders.quenchReceipt(level, null, destination);
                    debit.commit();
                }
            } else if (water != null) {
                if (PowerCableBlock.loaded(level, pos) != updated) return;
                var live = quenchWater(level, pos);
                output = output(level, pos, outlet);
                if (output == null || !output.canSetItem(level, outlet) || live == null
                        || !(live.box() instanceof BarrelBlockEntity tank)
                        || tank != water.box() || live.slot() != water.slot()) {
                    level.setBlock(pos, state, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
                    return;
                }
                /// 先静默退桶，让两端比较器都只看到已交付的钢板。
                receipt = FrontierOrders.quenchReceipt(level, live, output);
                tank.setItem(live.slot(), live.replacement(), true);
            }
            if (powered) GridWork.spend(level, pos, updated, Electrical.HEATING_J);
            output.apply();
            if (water != null) water.box().setChanged();
            if (receipt != null) receipt.confirm(level);
            FrontierOrders.alloyPlate(level);
            if (!recovered && !piped && water == null) HeatBridgeBlock.recover(level, pos, front);
        }
        // Only the paid stroke moves the workpiece. Never tell the client that
        // a quench happened until the water AND the plate have changed hands.
        if (PowerCableBlock.loaded(level, pos) == updated) {
            // A chip, a heat bridge and a water bucket can all affect the same billet.
            // Count only the finished plate, after its actual transfer has succeeded.
            if (buffer != null) WorkshopMeter.observe(buffer, level.getGameTime(),
                    ContentRegistry.STEEL_PLATE.get(), next.progress() == 0 ? 1 : 0, powered);
            ProcessBuffer.signal(level, pos, ProcessBuffer.RUNNING, powered ? 1 : recovered ? 2 : 0,
                    next.progress() == 0 && (piped || water != null));
        }
        if (bridge != null) level.updateNeighbourForOutputSignal(bridge.pos(), bridge.state().getBlock());
        if (next.heat() != batch.heat()) level.updateNeighbourForOutputSignal(pos, this);
    }

    private static @Nullable SlotChange confirmDirectStart(ServerLevel level, BlockPos pos, BlockState updated,
                                                           FurnaceBlockEntity furnace, @Nullable SlotChange reserved) {
        if (reserved == null || PowerCableBlock.loaded(level, pos) != updated
                || !FurnaceFuelPort.confirmed(level, pos, furnace)) return null;
        Direction front = updated.getValue(FACING);
        if (output(level, pos, pos.relative(MachinePorts.resolved(level, pos, Role.PRODUCT, front))) == null) return null;
        var live = plate(level, pos, pos.relative(MachinePorts.resolved(level, pos, Role.FEED, front.getOpposite())));
        if (live == null || live.slot() != reserved.slot()
                || live.box().getItem(live.slot()) != reserved.box().getItem(reserved.slot())) return null;
        return live;
    }

    /// 只在顶炉交木炭时顺退空桶。
    private static @Nullable BarrelBlockEntity returnFuelBucket(ServerLevel level, BlockPos pos,
                                                                 FurnaceBlockEntity furnace) {
        if (!furnace.getItem(AbstractFurnaceMenu.RESULT_SLOT).is(Items.CHARCOAL)) return null;
        var input = furnace.getItem(AbstractFurnaceMenu.INGREDIENT_SLOT);
        if (!input.isEmpty() && !input.is(ItemTags.LOGS_THAT_BURN)) return null;
        return FurnaceFuelPort.returnBucketSilently(level, pos, furnace);
    }

    private static @Nullable SlotChange plate(ServerLevel level, BlockPos pos, BlockPos inlet) {
        var sheet = ContentRegistry.IRON_PLATE.get().getDefaultInstance();
        var onBoard = MechanicalPressBlock.findInput(WorkshopHatch.reserve(level, pos, Role.FEED), sheet);
        return onBoard != null ? onBoard : MechanicalPressBlock.findInput(level, inlet, sheet);
    }

    private static BlockPos fuelPort(ServerLevel level, BlockPos pos) {
        return pos.relative(MachinePorts.resolved(level, pos, Role.FUEL, Direction.UP));
    }

    /// Direct extraction takes a vanilla furnace's bottom slot. Remote inventory ports can
    /// be turned freely, but turning a port must never grant access through a furnace's side.
    private static @Nullable FurnaceBlockEntity directFurnace(ServerLevel level, BlockPos pos) {
        return fuelPort(level, pos).equals(pos.above()) ? FurnaceFuelPort.above(level, pos) : null;
    }

    private static @Nullable Container quenchTank(ServerLevel level, BlockPos pos) {
        var cooling = pos.relative(MachinePorts.resolved(level, pos, Role.COOLING, Direction.DOWN));
        var tank = MechanicalPressBlock.inventory(level, cooling);
        var module = WorkshopHatch.reserve(level, pos, Role.COOLING);
        var chip = ContentRegistry.ARCANE_CHIP.get();
        boolean installed = MechanicalPressBlock.hasModule(module, chip);
        if (tank instanceof BarrelBlockEntity barrel && WorksCrateBlock.accepts(barrel.getBlockState())
                && (installed || MechanicalPressBlock.hasModule(tank, chip))) return tank;
        // A fitted controller can temper directly from the on-board water
        // supply. No empty bucket or crate is required on the cooling port.
        return installed ? module : null;
    }

    static boolean pipedQuench(ServerLevel level, BlockPos pos) {
        return ProcessBuffer.water(level, pos) >= ProcessWater.TEMPER_MB && quenchTank(level, pos) != null;
    }

    private static @Nullable SlotChange quenchWater(ServerLevel level, BlockPos pos) {
        var tank = quenchTank(level, pos);
        if (tank == null) return null;
        var water = MechanicalPressBlock.findInput(tank, Items.WATER_BUCKET.getDefaultInstance());
        if (water == null || !water.replacement().isEmpty()) return null;
        return new SlotChange(tank, water.slot(), Items.BUCKET.getDefaultInstance());
    }

    static boolean electric(ServerLevel level, BlockPos pos) {
        return heater(level, pos) == Heater.CHIP;
    }

    enum Heater { CHIP, NO_CHIP, UNAVAILABLE }

    static Heater heater(ServerLevel level, BlockPos pos) {
        return heater(level, pos, MechanicalPressBlock.inventory(level, fuelPort(level, pos)));
    }

    private static Heater heater(ServerLevel level, BlockPos pos, @Nullable Container box) {
        if (MechanicalPressBlock.hasModule(WorkshopHatch.firebox(level, pos), ContentRegistry.ARCANE_CHIP.get()))
            return Heater.CHIP;
        if (box != null) {
            return MechanicalPressBlock.hasModule(box, ContentRegistry.ARCANE_CHIP.get())
                    ? Heater.CHIP : Heater.NO_CHIP;
        }
        BlockPos top = fuelPort(level, pos);
        if (!level.isInWorldBounds(top)) return Heater.NO_CHIP;
        var state = PowerCableBlock.loaded(level, top);
        return state == null || state.is(Blocks.CHEST) || WorksCrateBlock.accepts(state)
                ? Heater.UNAVAILABLE : Heater.NO_CHIP;
    }

    private static @Nullable SlotChange fuel(ServerLevel level, BlockPos pos, @Nullable Container box) {
        var onBoard = FurnaceFuelPort.fromBox(WorkshopHatch.firebox(level, pos), Items.COAL);
        return onBoard != null ? onBoard : FurnaceFuelPort.fromBox(box, Items.COAL);
    }

    private static @Nullable SlotChange output(ServerLevel level, BlockPos pos, BlockPos outlet) {
        var plate = ContentRegistry.STEEL_PLATE.get();
        var receiver = WorkshopHatch.output(level, pos, Role.PRODUCT, outlet, plate);
        return MechanicalPressBlock.findOutput(receiver, plate.getDefaultInstance());
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if ((ProcessBuffer.bucket(stack)))
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
        return stack.getItem() instanceof BlockItem ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                              Player player, BlockHitResult hit) {
        if (!player.isSecondaryUseActive() && MachineHints.handsEmpty(player) &&
                player instanceof net.minecraft.server.level.ServerPlayer actor && MachinePortsMenu.open(actor, pos))
            return InteractionResult.SUCCESS;
        if (player.isSecondaryUseActive() && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()) {
            if (!player.mayBuild() || player.isSpectator() || !player.isWithinBlockInteractionRange(pos, 0.0))
                return InteractionResult.FAIL;
            if (level instanceof ServerLevel server) {
                if (player.level() != server || !PowerCableBlock.activePosition(server, pos)
                        || !server.mayInteract(player, pos)) return InteractionResult.FAIL;
                BlockState current = PowerCableBlock.loaded(server, pos);
                if (current == null || !current.is(this)) return InteractionResult.FAIL;
                BlockState next = current.cycle(BACKUP_FUEL);
                if (!server.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return InteractionResult.FAIL;
                player.sendOverlayMessage(Component.translatable(STATUS
                        + (next.getValue(BACKUP_FUEL) ? "backup_on" : "backup_off")));
            }
            return InteractionResult.SUCCESS;
        }
        if (level instanceof ServerLevel server) player.sendOverlayMessage(summary(server, pos, state, true));
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return summary(level, pos, state, false);
    }

    private static Component summary(ServerLevel level, BlockPos pos, BlockState state, boolean inspectSupply) {
        Component phase = Component.translatable(STATUS + phase(level, pos, state, inspectSupply));
        var summary = Component.translatable(STATUS + "summary", phase, state.getValue(HEAT), state.getValue(PROGRESS));
        int credit = EnergyBuffer.storedJ(level, pos, state);
        if (credit > 0) summary.append(" · ").append(Component.translatable(STATUS + "prepaid",
                EngineeringUnits.energy(credit), EngineeringUnits.energy(Electrical.HEATING_J)));
        if (state.getValue(BACKUP_FUEL)) summary.append(" · ").append(Component.translatable(STATUS + "backup_tag"));
        return summary;
    }

    private static String phase(ServerLevel level, BlockPos pos, BlockState state, boolean inspectSupply) {
        if (!loaded(level, pos)) return "unloaded";
        if (SignalLanes.held(level, pos)) return "paused";
        Direction front = state.getValue(FACING);
        BlockPos outlet = pos.relative(MachinePorts.resolved(level, pos, Role.PRODUCT, front));
        var output = output(level, pos, outlet);
        if (output == null) {
            var endpoint = TransportBlockEntity.present(level, outlet);
            return WorkshopHatch.reserve(level, pos, Role.PRODUCT) != null
                    || endpoint instanceof TransportBlockEntity || endpoint instanceof ProcessBuffer
                    || MechanicalPressBlock.inventory(level, outlet) != null ? "output_full" : "outlet";
        }
        if (!output.canSetItem(level, outlet)) return "unloaded";
        var batch = new AlloyFurnaceRule(state.getValue(PROGRESS), state.getValue(HEAT));
        if (batch.canQuench() && (pipedQuench(level, pos) || quenchWater(level, pos) != null)) return "quench_ready";
        boolean idle = batch.needsPlate();
        if (idle) {
            var inlet = pos.relative(MachinePorts.resolved(level, pos, Role.FEED, front.getOpposite()));
            var plate = plate(level, pos, inlet);
            if (plate == null) return "no_input";
            if (!plate.canSetItem(level, inlet)) return "unloaded";
        }
        if (!idle && state.getValue(RECOVERED)) return "bridge_working";
        if (state.getValue(HEAT) == 0 && HeatBridgeBlock.preheat(level, pos, front) != null) return "bridge_ready";
        var top = MechanicalPressBlock.inventory(level, fuelPort(level, pos));
        Heater mode = heater(level, pos, top);
        if (mode == Heater.UNAVAILABLE && state.getValue(HEAT) == 0) return "unavailable";
        if (mode == Heater.CHIP) {
            if (state.getValue(HEAT) > 0) return "electric_hot";
            if (PowerCircuit.actualW(level, pos) > 0) return "electric_working";
            if (!inspectSupply) return "electric_local";
            boolean wet = batch.withinQuenchWindow() && (pipedQuench(level, pos) || quenchWater(level, pos) != null);
            if (EnergyBuffer.storedJ(level, pos, state) >= batch.thresholdJ(wet)
                    || GridWork.available(level, pos, state, Electrical.HEATING_J, batch.electricTicks(wet))) return "electric_ready";
            if (!state.getValue(BACKUP_FUEL)) return "electric_wait";
            var backup = fuel(level, pos, top);
            if (backup == null) return "backup_empty";
            return backup.canSetItem(level, fuelPort(level, pos)) ? "backup_ready" : "unloaded";
        }
        if (state.getValue(HEAT) == 0 && top == null && idle && fuel(level, pos, top) == null) {
            var furnace = directFurnace(level, pos);
            if (furnace != null) return FurnaceFuelPort.available(furnace) ? "furnace_ready" : "furnace_wait";
        }
        if (state.getValue(HEAT) == 0) {
            var coal = fuel(level, pos, top);
            if (coal == null) return "no_fuel";
            if (!coal.canSetItem(level, fuelPort(level, pos))) return "unloaded";
        }
        return idle ? "ready" : "working";
    }
}
