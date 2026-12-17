package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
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
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// 发电时优先取内水。燃料仓放蚀刻晶片后保留引水，冷却口接流水或贴调蓄罐。
public final class SteamGeneratorBlock extends Block implements PowerProbeItem.LocalReadout, ProcessBuffer.Host {
    public static final int PULSES_PER_BATCH = 8;
    public static final int INTERVAL = 10;
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty CHARGE = IntegerProperty.create("charge", 0, PULSES_PER_BATCH - 1);
    private static final BooleanProperty CHARCOAL_FIRST = BooleanProperty.create("charcoal_first");
    private static final BooleanProperty DRAIN_ONLY = BooleanProperty.create("drain_only");
    private static final String STATUS = "status.veilmatics.steam_generator.";

    private static final Map<Direction, VoxelShape> OUTLINE = Shapes.rotateHorizontal(Shapes.or(
            box(0,0,0,16,2,16),
            box(8,2,2,16,13,14),
            box(9,13,4,15,15,12),
            box(0,2,1,8,11,15),
            box(3,11,7,6,14,10),
            box(4,12,7,12,14,10)));

    public SteamGeneratorBlock(BlockBehaviour.Properties properties) {
        super(properties.noOcclusion());
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH).setValue(CHARGE, 0)
                .setValue(CHARCOAL_FIRST, false).setValue(DRAIN_ONLY, false));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINE.get(state.getValue(FACING));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, CHARGE, CHARCOAL_FIRST, DRAIN_ONLY);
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

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return state.getValue(CHARGE);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
        if (state.getValue(CHARGE) != 0) ComparatorOutput.update(level, pos, this);
    }

    /// 只查看，不锁定余电或输入。方向从发电机指向负载。
    public static boolean canDraw(ServerLevel level, BlockPos generator, Direction output) {
        return supply(level, generator, output, false);
    }

    /// 负载就绪后调用。只有返回 true 才交付一份电。
    public static boolean draw(ServerLevel level, BlockPos generator, Direction output) {
        return supply(level, generator, output, true);
    }

    static boolean maintenance(BlockState state) { return state.getValue(DRAIN_ONLY); }

    private static boolean supply(ServerLevel level, BlockPos pos, Direction output, boolean commit) {
        return supply(level, pos, output, commit, false) != null;
    }

    /// Replace the head on the existing outlet. A single throttle interlocks
    /// the generator and the steam stage. Neither touches a partly spent
    /// electrical fraction held on the other side of the generator terminals.
    static int admit(ServerLevel level, BlockPos pos, Direction output, boolean commit) {
        return stroke(level, pos, output, commit).joules;
    }

    static SteamMain.Admission stroke(ServerLevel level, BlockPos pos, Direction output, boolean commit) {
        if (!PowerCableBlock.activePosition(level, pos)) return SteamMain.Admission.NONE;
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null || !(state.getBlock() instanceof SteamGeneratorBlock)) return SteamMain.Admission.NONE;
        var boiler = ProcessBuffer.get(level, pos, false);
        if (boiler == null) return SteamMain.Admission.NONE;
        boolean start = state.getValue(CHARGE) == 0;
        boolean high = start || boiler.highSteam();
        boolean wet = boiler.wetSteam();
        var paid = supply(level, pos, output, commit, true);
        if (paid == null) return SteamMain.Admission.NONE;
        if (start) wet = paid.fuel != null && !"recycling".equals(paid.phase);
        return SteamMain.Admission.of(Expansion.delivered(high), commit && wet);
    }

    private static @Nullable Pulse supply(ServerLevel level, BlockPos pos, Direction output, boolean commit, boolean stage) {
        if (!PowerCableBlock.activePosition(level, pos)) return null;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof SteamGeneratorBlock source) || MachinePorts.resolved(level, pos, Role.POWER_OUT, state.getValue(FACING)) != output) return null;
        Pulse pulse = preview(level, pos, state, false);
        if (pulse.next == null) {
            if (commit && !"cooling".equals(pulse.phase)) {
                int mode = switch (pulse.phase) {
                    case "paused", "drained" -> ProcessBuffer.PAUSED;
                    case "no_cooling", "water", "no_water", "no_tank", "no_prime" -> ProcessBuffer.DRY;
                    default -> pulse.phase.contains("water") ? ProcessBuffer.DRY : ProcessBuffer.NO_STOCK;
                };
                Role fault = switch (pulse.phase) {
                    case "no_cooling" -> Role.COOLING;
                    case "no_water", "water", "no_tank", "no_prime" -> Role.WATER;
                    case "no_fuel", "furnace_wait", "cauldron_wait" -> Role.FUEL;
                    default -> null;
                };
                ProcessBuffer.signal(level, pos, mode, 0, false, fault);
            }
            return null;
        }
        if (!commit) return pulse;
        var batchOwner = pulse.fuel == null ? null : ProcessBuffer.get(level, pos, false);

        if (!level.setBlock(pos, pulse.next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return null;
        if (pulse.cauldron != null && (PowerCableBlock.loaded(level, pos) != pulse.next
                || !pulse.cauldron.drain(level, pos, pos.relative(MachinePorts.resolved(level, pos, Role.FUEL, Direction.UP)), pulse.fuel))) {
            restore(level, pos, pulse.next, state);
            return null;
        }
        if (pulse.fuel != null && pulse.water == null && pulse.cauldron == null) {
            if ("recycling".equals(pulse.phase)) {
                if (pulse.fuel.box() instanceof FurnaceBlockEntity f && !FurnaceFuelPort.confirmed(level, pos, f)) {
                    restore(level, pos, pulse.next, state);
                    return null;
                }
                var cold = pos.relative(MachinePorts.resolved(level, pos, Role.COOLING, Direction.DOWN));
                if (!level.getBlockState(cold).is(Blocks.WATER) && !ProcessBuffer.absorb(level, cold)) {
                    restore(level, pos, pulse.next, state);
                    return null;
                }
            } else {
                try (var debit = ProcessBuffer.reserveWater(level, pos, ProcessWater.STEAM_MB)) {
                    if (debit == null || pulse.fuel.box() instanceof FurnaceBlockEntity f && !FurnaceFuelPort.confirmed(level, pos, f)) {
                        restore(level, pos, pulse.next, state);
                        return null;
                    }
                    debit.commit();
                }
            }
        }
        if (pulse.fuel != null && pulse.water != null && pulse.fuel.box() instanceof FurnaceBlockEntity furnace) {
            var tank = confirmDirectStart(level, pos, pulse.next, furnace, pulse.water);
            if (tank == null) {
                restore(level, pos, pulse.next, state);
                return null;
            }
            level.scheduleTick(pos, source, INTERVAL);
            if (pulse.water != null && pulse.water.box() == tank.box() && canReturnFuelBucket(level, furnace, tank, output)) {
                /// 炉底两槽先静默扣除，exchangeOne 写回同一水槽后才通知两端。
                var spent = furnace.removeItemNoUpdate(AbstractFurnaceMenu.FUEL_SLOT);
                if (!spent.isEmpty()) {
                    spent.grow(1);
                    tank = new SlotChange(tank.box(), tank.slot(), spent);
                }
            }
            pulse.fuel.exchangeOne(tank);
        } else {
            level.scheduleTick(pos, source, INTERVAL);
            if (pulse.fuel != null && pulse.fuel.box() instanceof WorkshopHatch.Tray) {
                // A water-container comparator can synchronously dismantle the burner.
                // Commit the fuel before notifying it, so it cannot drop a spent item.
                pulse.fuel.apply();
                if (pulse.water != null) pulse.water.apply();
            } else FurnaceFuelPort.applyInputs(pulse.fuel, pulse.water);
        }
        if (pulse.cauldron != null) pulse.cauldron.publish(level);
        // An inventory or comparator callback can replace a casing. A new
        // boiler at the same coordinates must not inherit our pressure grade.
        if (batchOwner != null && !batchOwner.isRemoved() && TransportBlockEntity.present(level,pos) == batchOwner)
            batchOwner.startBatch(stage, stage && !"recycling".equals(pulse.phase));
        if (!stage && pulse.fuel != null && !"recycling".equals(pulse.phase)) {
            // The boiler saddle follows the casing, not its configurable
            // power lead. The lead may also point straight up or down.
            HeatBridgeBlock.recoverSteam(level, pos, state.getValue(FACING));
            if (batchOwner != null && !batchOwner.isRemoved() && TransportBlockEntity.present(level,pos) == batchOwner)
                BoilerReturn.settle(level, pos, state, batchOwner);
        }
        ProcessBuffer.signal(level, pos, ProcessBuffer.RUNNING, "recycling".equals(pulse.phase) ? 1 : 0, false);
        level.updateNeighbourForOutputSignal(pos, source);
        if (!stage) PlantMilestone.STEAM.earn(level);
        return pulse;
    }

    private static void restore(ServerLevel level, BlockPos pos, BlockState expected, BlockState previous) {
        if (PowerCableBlock.loaded(level, pos) == expected)
            level.setBlock(pos, previous, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
    }

    /// 满锅只抵一桶。先静默换成空锅，顶箱扣料后再通知邻块。
    private record Cauldron(BlockPos pos, BlockState full, ItemStack fuel) {
        boolean drain(ServerLevel level, BlockPos machine, BlockPos above, @Nullable SlotChange selected) {
            if (selected == null || PowerCableBlock.loaded(level, pos) != full) return false;
            var top = selected.box() instanceof WorkshopHatch.Tray ? WorkshopHatch.firebox(level, machine)
                    : MechanicalPressBlock.inventory(level, above);
            if (top == null || selected.slot() >= top.getContainerSize() || top.getItem(selected.slot()) != fuel
                    || fuel.getCount() != selected.replacement().getCount() + 1 || !FurnaceFuelPort.ordinary(fuel))
                return false;
            if (top != selected.box()) {
                if (!(top instanceof CompoundContainer) || !(selected.box() instanceof CompoundContainer pair)) return false;
                var other = ChestBlock.getConnectedBlockPos(above, level.getBlockState(above));
                if (!(TransportBlockEntity.present(level, above) instanceof Container first) || !pair.contains(first)
                        || !(TransportBlockEntity.present(level, other) instanceof Container second) || !pair.contains(second))
                    return false;
            }
            return level.setBlock(pos, Blocks.CAULDRON.defaultBlockState(), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        }

        void publish(ServerLevel level) {
            var empty = Blocks.CAULDRON.defaultBlockState();
            if (PowerCableBlock.loaded(level, pos) != empty) return;
            level.updateNeighborsAt(pos, full.getBlock());
            level.updateNeighbourForOutputSignal(pos, empty.getBlock());
            empty.updateNeighbourShapes(level, pos, UPDATE_CLIENTS);
            level.gameEvent(null, GameEvent.FLUID_PICKUP, pos);
        }
    }

    private record Pulse(String phase, @Nullable BlockState next, @Nullable SlotChange water,
                         @Nullable SlotChange fuel, @Nullable Cauldron cauldron) {
        static Pulse blocked(String phase) {
            return new Pulse(phase, null, null, null, null);
        }

        static Pulse start(ServerLevel level, BlockPos pos, BlockState state, String phase,
                           @Nullable SlotChange water, SlotChange fuel, @Nullable BlockState vessel) {
            if (!ComparatorOutput.canSetItem(level, pos.relative(MachinePorts.resolved(level, pos, Role.FUEL, Direction.UP)), fuel.box(), fuel.slot())) return blocked("unloaded");
            var inlet = pos.relative(MachinePorts.resolved(level, pos, Role.WATER, state.getValue(FACING).getOpposite()));
            Cauldron cauldron = null;
            if (vessel != null) {
                if (!ComparatorOutput.canNotify(level, inlet)) return blocked("unloaded");
                cauldron = new Cauldron(inlet, vessel, fuel.box().getItem(fuel.slot()));
            } else if (water != null && !ComparatorOutput.canSetItem(level, inlet, water.box(), water.slot())) {
                return blocked("unloaded");
            }
            return new Pulse(phase, state.setValue(CHARGE, PULSES_PER_BATCH - 1), water, fuel, cauldron);
        }
    }

    /// 取电和查看状态共用同一份判断。晶片在位时，缺水只暂停，不改烧后箱的水。
    private static Pulse preview(ServerLevel level, BlockPos pos, BlockState state, boolean inspect) {
        if (!level.isAreaLoaded(pos, 2)) return Pulse.blocked("unloaded");
        if (level.hasNeighborSignal(pos)) return Pulse.blocked("paused");
        int charge = state.getValue(CHARGE);
        if (charge == 0 && state.getValue(DRAIN_ONLY)) return Pulse.blocked("drained");
        BlockPos above = pos.relative(MachinePorts.resolved(level, pos, Role.FUEL, Direction.UP));
        Container top = MechanicalPressBlock.inventory(level, above);
        if (top == null && hasBox(level, above)) return Pulse.blocked("unavailable");
        var pocket = WorkshopHatch.firebox(level, pos);
        // A condensing insert is not a fuel supply: if the belt is replaced
        // by a furnace the insert stays installed and charcoal can enter.
        boolean supplied = top != null || pocket != null && !pocket.getItem(0).isEmpty();
        boolean recycle = MechanicalPressBlock.hasModule(top, ContentRegistry.ETCHED_CRYSTAL.get())
                || MechanicalPressBlock.hasModule(pocket, ContentRegistry.ETCHED_CRYSTAL.get());
        if (recycle) {
            BlockPos base = pos.relative(MachinePorts.resolved(level, pos, Role.COOLING, Direction.DOWN));
            if (!PowerCableBlock.activePosition(level, base)) return Pulse.blocked("unloaded");
            if (!level.getBlockState(base).is(Blocks.WATER)) {
                var jacket = ProcessBuffer.cooling(level, base);
                if (jacket == null || !jacket.primed() || charge == 0 && !jacket.canAccept())
                    return Pulse.blocked("no_cooling");
            }
        }

        Container tank = null;
        SlotChange water = null;
        BlockState vessel = null;
        String vesselHint = null;
        boolean onboard = ProcessBuffer.water(level, pos) >= ProcessWater.STEAM_MB;
        if (!onboard && (recycle || charge == 0)) {
            BlockPos inlet = pos.relative(MachinePorts.resolved(level, pos, Role.WATER, state.getValue(FACING).getOpposite()));
            if (!PowerCableBlock.activePosition(level, inlet)) return Pulse.blocked("unloaded");
            tank = MechanicalPressBlock.inventory(level, inlet);
            if (tank == null) {
                var rear = level.getBlockState(inlet);
                if (rear.is(Blocks.CHEST) || WorksCrateBlock.accepts(rear)) return Pulse.blocked("unavailable");
                if (!recycle && supplied && (rear.is(Blocks.WATER_CAULDRON) || rear.is(Blocks.CAULDRON))) {
                    vessel = rear;
                } else if (inspect && !recycle) {
                    if (!supplied && rear.is(Blocks.WATER_CAULDRON)
                            && rear.getValue(LayeredCauldronBlock.LEVEL) == LayeredCauldronBlock.MAX_FILL_LEVEL)
                        vesselHint = "cauldron_top";
                    else if (supplied && (rear.is(Blocks.LAVA_CAULDRON) || rear.is(Blocks.POWDER_SNOW_CAULDRON)))
                        vesselHint = "cauldron_wait";
                }
            }
            water = water(tank);
            if (recycle && water == null) return missingWater(tank, inspect);
        }
        if (level.getBlockTicks().hasScheduledTick(pos, state.getBlock())) return Pulse.blocked("cooling");
        if (charge > 0) {
            return new Pulse(recycle ? "recycling" : "stored", state.setValue(CHARGE, charge - 1), null, null, null);
        }
        if (vesselHint != null) return Pulse.blocked(vesselHint);
        if (vessel != null) {
            if (!vessel.is(Blocks.WATER_CAULDRON)
                    || vessel.getValue(LayeredCauldronBlock.LEVEL) != LayeredCauldronBlock.MAX_FILL_LEVEL)
                return Pulse.blocked("cauldron_wait");
        } else if (!onboard && water == null) return missingWater(tank, inspect);
        if (!supplied && above.equals(pos.above()) && PowerCableBlock.activePosition(level, above) && level.getBlockState(above).is(Blocks.FURNACE)) {
            var furnace = FurnaceFuelPort.above(level, pos);
            if (furnace == null) return Pulse.blocked("unavailable");
            var take = FurnaceFuelPort.reserve(furnace);
            if (take == null) return Pulse.blocked("furnace_wait");
            return Pulse.start(level, pos, state, recycle ? "recycling" : "furnace_ready",
                    recycle ? null : water, take, null);
        }
        // A belt has already handed this piece over. Consume it before starting
        // to pull fuel from storage newly placed against a reassigned socket.
        SlotChange fuel = FurnaceFuelPort.fromBox(pocket, preferredFuel(state));
        if (fuel == null) fuel = FurnaceFuelPort.fromBox(top, preferredFuel(state));
        if (fuel == null) return Pulse.blocked("no_fuel");
        String phase = vessel != null ? "cauldron_ready" : recycle ? "recycling" : "ready";
        return Pulse.start(level, pos, state, phase, recycle ? null : water, fuel, vessel);
    }

    /// 只在玩家查看时区分缺水和退桶堵塞。
    private static Pulse missingWater(@Nullable Container tank, boolean inspect) {
        if (!inspect || tank == null) return Pulse.blocked("no_water");
        var empty = Items.BUCKET.getDefaultInstance();
        boolean hasBucket = false;
        for (int slot = 0; slot < tank.getContainerSize(); slot++) {
            ItemStack stack = tank.getItem(slot);
            if (stack.isEmpty()) return Pulse.blocked("no_water");
            if (ItemStack.isSameItemSameComponents(stack, empty)) hasBucket = true;
        }
        return Pulse.blocked(hasBucket ? "return_bucket" : "water_space");
    }

    /// 顶箱有一半不可读时，不能断言回流晶片已取走。
    private static boolean hasBox(ServerLevel level, BlockPos pos) {
        if (!level.isInWorldBounds(pos)) return false;
        BlockState state = level.getBlockState(pos);
        return state.is(Blocks.CHEST) || WorksCrateBlock.accepts(state);
    }

    private static @Nullable SlotChange water(@Nullable Container tank) {
        SlotChange input = MechanicalPressBlock.findInput(tank, Items.WATER_BUCKET.getDefaultInstance());
        if (input == null || !input.replacement().isEmpty()) return null;
        return new SlotChange(input.box(), input.slot(), Items.BUCKET.getDefaultInstance());
    }

    private static @Nullable SlotChange confirmDirectStart(ServerLevel level, BlockPos pos, BlockState next,
                                                           FurnaceBlockEntity furnace, @Nullable SlotChange water) {
        if (water == null || PowerCableBlock.loaded(level, pos) != next
                || !FurnaceFuelPort.confirmed(level, pos, furnace)) return null;
        var tank = MechanicalPressBlock.inventory(level, pos.relative(MachinePorts.resolved(level, pos, Role.WATER, next.getValue(FACING).getOpposite())));
        if (tank == null || water.slot() >= tank.getContainerSize()) return null;
        /// 大箱每次读取都会重新组合，核对的是同一格里的整桶水。
        var bucket = tank.getItem(water.slot());
        if (bucket != water.box().getItem(water.slot()) || bucket.getCount() != 1
                || !ItemStack.isSameItemSameComponents(bucket, Items.WATER_BUCKET.getDefaultInstance())) return null;
        return new SlotChange(tank, water.slot(), water.replacement());
    }

    /// 桶底锁样滑道优先；烧炭直供也可借泵站现有的侧向退桶线。
    private static boolean canReturnFuelBucket(ServerLevel level, FurnaceBlockEntity furnace, SlotChange tank,
                                                Direction front) {
        int slot = AbstractFurnaceMenu.FUEL_SLOT;
        var spent = furnace.getItem(slot);
        if (spent.getCount() != 1 || !ItemStack.isSameItemSameComponents(spent, tank.replacement())
                || !(tank.box() instanceof BarrelBlockEntity barrel) || barrel.getClass() != BarrelBlockEntity.class
                || barrel.getMaxStackSize(spent) < 2 || !barrel.canPlaceItem(tank.slot(), spent)) return false;
        var input = furnace.getItem(AbstractFurnaceMenu.INGREDIENT_SLOT);
        if (!input.isEmpty() && !input.is(ItemTags.LOGS_THAT_BURN)) return false;
        if (!FurnaceFuelPort.canTakeBelow(furnace, slot, spent)) return false;
        var water = barrel.getBlockPos();
        if (TransportBlockEntity.lockedChute(level, water.below(), Items.BUCKET)) return true;
        return furnace.getItem(AbstractFurnaceMenu.RESULT_SLOT).is(Items.CHARCOAL) && barrel.getLevel() == level
                && water.equals(furnace.getBlockPos().below().relative(front.getOpposite()))
                && sideReturn(level, water, front);
    }

    private static boolean passive(BlockState state) {
        return state.isAir() || state.is(Blocks.WATER)
                || state.getBlock().getClass() == Block.class && state.isSolidRender();
    }

    /// 独立水桶才可多退一只空桶。给料器仍按自己的节拍取货。
    private static boolean sideReturn(ServerLevel level, BlockPos water, Direction front) {
        var inlet = water.relative(front.getOpposite());
        if (!PowerCableBlock.activePosition(level, inlet) || !PowerCableBlock.activePosition(level, water.above())
                || !PowerCableBlock.activePosition(level, water.below()) || !level.getBlockState(water.above()).isAir()
                || !passive(level.getBlockState(water.below()))) return false;
        var feed = level.getBlockState(inlet);
        if (!feed.isAir() && !(feed.is(ContentRegistry.BELT.get()) && feed.getValue(TransportBlock.FACING) == front
                && feed.getValue(TransportBlock.SLOPE) == TransportBlock.Slope.FLAT)) return false;

        Direction outlet = null;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (side.getAxis() == front.getAxis()) continue;
            var port = water.relative(side);
            if (!PowerCableBlock.activePosition(level, port)) return false;
            var state = level.getBlockState(port);
            if (MeteredFeederBlock.drawsEmptyBuckets(state, side)) {
                if (outlet != null || !level.isAreaLoaded(port, 2) || level.hasNeighborSignal(port)) return false;
                outlet = side;
            } else if (!passive(state) && !state.is(ContentRegistry.STOCK_SENSOR.get())) return false;
        }
        if (outlet == null) return false;
        var dest = water.relative(outlet, 2);
        if (!PowerCableBlock.activePosition(level, dest)) return false;
        var state = level.getBlockState(dest);
        if (!WorksCrateBlock.accepts(state)
                || !(MechanicalPressBlock.inventoryAtActivePort(level, dest, state) instanceof BarrelBlockEntity box)
                || box.getClass() != BarrelBlockEntity.class || box.getLevel() != level
                || !dest.equals(box.getBlockPos())) return false;
        var slot = MechanicalPressBlock.bucketSpace(box);
        return slot != null && slot.canSetItem(level, dest);
    }

    private static Item preferredFuel(BlockState state) {
        return state.getValue(CHARCOAL_FIRST) ? Items.CHARCOAL : Items.COAL;
    }

    /// 检修中只转空口，原位保留余电和放电冷却。
    private InteractionResult turn(ServerLevel level, BlockPos pos, BlockState state, Player player,
                                   ItemStack compass, Direction front) {
        if (!player.isAlive() || !mayConfigure(level, pos, player) || player.getMainHandItem() != compass
                || !state.is(this) || PowerCableBlock.loaded(level, pos) != state) return InteractionResult.FAIL;
        var previous = state.getValue(FACING);
        for (var side : Direction.Plane.HORIZONTAL) {
            if (side.getAxis() != previous.getAxis() && side.getAxis() != front.getAxis()) continue;
            var port = pos.relative(side);
            if (!mayConfigure(level, port, player) || !level.getBlockState(port).isAir()) {
                player.sendOverlayMessage(Component.translatable(STATUS + "turn_wait"));
                return InteractionResult.SUCCESS;
            }
        }
        var next = state.setValue(FACING, front);
        if (!level.isAreaLoaded(pos, 2) || !level.setBlock(pos, next, UPDATE_ALL)
                || PowerCableBlock.loaded(level, pos) != next) return InteractionResult.FAIL;
        player.sendOverlayMessage(Component.translatable(STATUS + "turn",
                Component.translatable("hud.veilmatics." + front.getSerializedName())));
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if ((ProcessBuffer.bucket(stack)))
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
        if (hand == InteractionHand.MAIN_HAND && stack.is(Items.COMPASS) && stack.getComponentsPatch().isEmpty()
                && state.getValue(DRAIN_ONLY) && !player.isSecondaryUseActive() && player.getOffhandItem().isEmpty()
                && hit.getBlockPos().equals(pos) && hit.getDirection().getAxis().isHorizontal()
                && hit.getDirection() != state.getValue(FACING) && !WorkshopReach.active(player))
            return level instanceof ServerLevel server ? turn(server, pos, state, player, stack, hit.getDirection())
                    : InteractionResult.SUCCESS;
        if (hand != InteractionHand.MAIN_HAND || player.isSecondaryUseActive() || !FurnaceFuelPort.ordinary(stack))
            return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
        if (!mayConfigure(level, pos, player)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            BlockState current = PowerCableBlock.loaded(server, pos);
            ItemStack held = player.getMainHandItem();
            if (current == null || !current.is(this) || !ItemStack.isSameItemSameComponents(held, stack))
                return InteractionResult.FAIL;
            BlockState next = current.setValue(CHARCOAL_FIRST, held.is(Items.CHARCOAL));
            if (next != current && !server.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE))
                return InteractionResult.FAIL;
            player.sendOverlayMessage(Component.translatable(STATUS + "fuel_first", held.getHoverName()));
        }
        return InteractionResult.SUCCESS;
    }

    private static boolean mayConfigure(Level level, BlockPos pos, Player player) {
        return player.level() == level && !player.isSpectator() && player.mayBuild()
                && player.isWithinBlockInteractionRange(pos, 0.0) && level.mayInteract(player, pos)
                && (!(level instanceof ServerLevel server) || PowerCableBlock.activePosition(server, pos));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!player.isSecondaryUseActive() && player instanceof net.minecraft.server.level.ServerPlayer viewer
                && MachinePortsMenu.open(viewer, pos)) return InteractionResult.SUCCESS;
        boolean toggle = player.isSecondaryUseActive();
        if (toggle && !mayConfigure(level, pos, player)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (toggle) {
                if (!state.is(this) || PowerCableBlock.loaded(server, pos) != state) return InteractionResult.FAIL;
                state = state.cycle(DRAIN_ONLY);
                if (!server.setBlock(pos, state, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return InteractionResult.FAIL;
                if (maintenance(state) && PowerCableBlock.loaded(server, pos) == state
                        && TransportBlockEntity.present(server, pos) instanceof ProcessBuffer buffer
                        && buffer.hatch != null) buffer.hatch.collect(player);
            }
            String phase = inspectionPhase(server, pos, state);
            String key = switch (phase) {
                case "ready", "cauldron_ready", "furnace_ready" -> "action_ready";
                case "recycling" -> "action_recycling";
                case "cooling" -> "action_cooling";
                default -> phase;
            };
            Component status = Component.translatable(STATUS + key);
            if (state.getValue(DRAIN_ONLY) && !phase.equals("drained"))
                status = Component.translatable(STATUS + "drain_only", status);
            else if (toggle && !state.getValue(DRAIN_ONLY))
                status = Component.translatable(STATUS + "resume", status);
            player.sendOverlayMessage(status);
        }
        return InteractionResult.SUCCESS;
    }

    static String inspectionPhase(ServerLevel level, BlockPos pos, BlockState state) {
        return PowerCableBlock.activePosition(level, pos) ? preview(level, pos, state, true).phase : "unloaded";
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!level.isAreaLoaded(pos, 2)) return Component.translatable(STATUS + "unloaded");
        int joules = EnergyBuffer.storedJ(level, pos, state);
        String stored = EngineeringUnits.energy(joules);
        int output = PowerCircuit.actualW(level, pos);
        Component status;
        if (output > 0 && !level.hasNeighborSignal(pos)
                && TransportBlockEntity.present(level, pos) instanceof ProcessBuffer boiler
                && boiler.mode() == ProcessBuffer.RUNNING) {
            String watts = EngineeringUnits.power(output);
            status = boiler.recipe() == 1 ? Component.translatable(STATUS + "recycle_live", watts, stored)
                    : Component.translatable(STATUS + "live", watts, stored,
                            EngineeringUnits.volume(ProcessBuffer.water(level, pos)));
        } else {
            String phase = inspectionPhase(level, pos, state);
            // A fractional charge can still be delivered after the last comparator step.
            if (joules > 0 && phase.equals("drained")) phase = "stored";
            Component reason = Component.translatable(STATUS + phase);
            if (joules > 0 && state.getValue(CHARGE) == 0 && (phase.equals("no_water") || phase.equals("no_fuel")))
                reason = Component.translatable(STATUS + "reserve", reason);
            status = Component.translatable(STATUS + "summary", reason, stored,
                    preferredFuel(state).getDefaultInstance().getHoverName());
        }
        return state.getValue(DRAIN_ONLY) ? Component.translatable(STATUS + "drain_only", status) : status;
    }
}
