package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PumpStroke;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.ticks.TickPriority;
import org.jspecify.annotations.Nullable;

/// 只认脚下河面所在的群系、高度和水源状态。装桶不移除水源。
public final class RiverPumpBlock extends Block implements PowerProbeItem.LocalReadout, HydraulicDrive.Host {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final int INTERVAL = PowerWindow.TICKS;
    private static final String STATUS = "status.veilmatics.river_pump.";

    /// A flanged foot, two unequal piston banks and the shaft boss. The open shoulders are not a full cube.
    private static final java.util.Map<Direction, VoxelShape> SHELL = Shapes.rotateHorizontal(Shapes.or(
            box(1, 0, 1, 15, 4, 15), box(1, 4, 4, 9, 14, 12), box(9, 4, 4, 15, 10, 12),
            box(5, 5, 0, 11, 11, 4), box(5, 5, 12, 11, 11, 16), box(9, 10, 5, 14, 15, 11)));

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHELL.get(state.getValue(FACING));
    }

    public RiverPumpBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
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
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, INTERVAL);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Phase phase = cycle(level, pos, state, Intent.FILL, null);
        HydraulicDrive.publish(level, pos, state, switch (phase) {
            case READY, LIFTING -> ProcessBuffer.RUNNING;
            case HEIGHT, RIVER, SOURCE, SHORE, ARTIFICIAL, LOW_FLOW, WORLD -> ProcessBuffer.DRY;
            case CLUTCH, AXIS, POWER -> ProcessBuffer.UNPOWERED;
            case PIPE_FULL, PIPE_LIMIT, FULL, OUTPUT_WATER, TWIN_FULL, TWIN_MIXED,
                 SHARED_WATER, QUENCH_WATER -> ProcessBuffer.JAMMED;
            case INPUT, INPUT_WATER, BUCKET, SHARED_BUCKET, QUENCH_BUCKET -> ProcessBuffer.NO_STOCK;
            case PAUSED -> ProcessBuffer.PAUSED;
            default -> ProcessBuffer.IDLE;
        });
        if (phase == Phase.WORLD) return;
        level.scheduleTick(pos, this, INTERVAL,
                phase == Phase.READY ? TickPriority.LOW : TickPriority.NORMAL);
    }

    private enum Intent { LOCAL, PREVIEW, FILL }

    private enum Phase {
        WORLD, UNLOADED, PAUSED, HEIGHT, RIVER, SOURCE, SHORE, ARTIFICIAL, LOW_FLOW, INPUT, BUCKET, INPUT_WATER,
        OUTLET, FULL, OUTPUT_WATER, SHARED_BUCKET, SHARED_WATER, QUENCH_BUCKET, QUENCH_WATER,
        TWIN_WAIT, TWIN_VIEW, TWIN_LOCAL, TWIN_MIXED, TWIN_FULL, CLUTCH, AXIS, POWER, READY, WATER_DRIVE, PLANNED,
        LIFTING, PIPE_FULL, PIPE_LIMIT, PIPE_DRY, PIPE_READY, SETPOINT;

        Component message(ServerLevel level) {
            String phase = name().toLowerCase(Locale.ROOT);
            if (this == CLUTCH || this == AXIS) {
                return Component.translatable("status.veilmatics.press." + phase).append(" · ")
                        .append(Component.translatable("status.veilmatics.power_probe.unavailable"));
            }
            String key = STATUS + phase;
            return this == HEIGHT ? Component.translatable(key, waterY(level)) : Component.translatable(key);
        }

        Component hint(ServerLevel level) {
            return switch (this) {
                case READY, WATER_DRIVE, CLUTCH, AXIS -> Component.translatable(STATUS + "action_" + name().toLowerCase(Locale.ROOT));
                default -> message(level);
            };
        }
    }

    private static BlockPos river(ServerLevel l,BlockPos p){
        return p.relative(MachinePorts.resolved(l,p,Role.MEDIUM,Direction.DOWN));
    }

    private static int bucketFromRiver(ServerLevel l,BlockPos p,Runnable deposit){
        return RiverReach.draw(l,river(l,p),1000,true,n->{deposit.run();return 1000;});
    }

    private static int waterY(ServerLevel level) {
        return level.getSeaLevel() - 1;
    }

    private static @Nullable Phase obstruction(ServerLevel level, BlockPos pos, BlockPos intake, BlockPos outlet) {
        if (!InlandLakes.waterWorld(level)) return Phase.WORLD;
        BlockPos water = pos.relative(MachinePorts.resolved(level, pos, Role.MEDIUM, Direction.DOWN));
        if (!PowerCableBlock.activePosition(level, water) || !PowerCableBlock.activePosition(level, intake)
                || !PowerCableBlock.activePosition(level, outlet) || !level.isAreaLoaded(pos, 2)) return Phase.UNLOADED;
        if (level.hasNeighborSignal(pos)) return Phase.PAUSED;
        var basin=InlandLakes.lookup(level,water);
        if(basin.pending())return Phase.SHORE;
        if(basin.artificial())return Phase.ARTIFICIAL;
        if(basin.pool()!=null)return null;
        if (water.getY() != waterY(level)) return Phase.HEIGHT;
        var biome = level.getBiome(water);
        if (!biome.is(Biomes.RIVER) && !biome.is(Biomes.FROZEN_RIVER)) return Phase.RIVER;
        BlockState source = level.getBlockState(water);
        if (!source.is(Blocks.WATER) || !source.getFluidState().isSource()) return Phase.SOURCE;
        return null;
    }

    private static Phase cycle(ServerLevel level, BlockPos pos, BlockState pump, Intent intent, @Nullable Player viewer) {
        var ports = MachinePorts.resolve(level, pos, pump);
        Direction front = ports.side(Role.PRODUCT);
        BlockPos intake = pos.relative(ports.side(Role.FEED));
        BlockPos outlet = pos.relative(front);
        var blocked = obstruction(level, pos, intake, outlet);
        if (blocked != null) return blocked;
        var back = level.getBlockState(intake);
        var port = level.getBlockState(outlet);
        if (Conduits.is(port) || port.getBlock() instanceof FluidPipeBlock || port.getBlock() instanceof SaddlePipeBlock
                || port.getBlock() instanceof ShuttleValveBlock
                || port.getBlock() instanceof ProcessBuffer.Host)
            return supplyLine(level, pos, pump, intent, ports, intake, outlet);
        if (back.isAir() && WorksCrateBlock.accepts(port))
            return sharedTank(level, pos, pump, intake, outlet, intent);
        if (!WorksCrateBlock.accepts(back)) return Phase.INPUT;
        if (TransportBlockEntity.paired(port)) return twinTank(level, pos, pump, intake, outlet, intent, viewer);
        if (!WorksCrateBlock.accepts(port)) return Phase.OUTLET;
        var rear = MechanicalPressBlock.inventory(level, intake);
        if (rear == null) return Phase.INPUT;
        SlotChange take = MechanicalPressBlock.findInput(rear, Items.BUCKET.getDefaultInstance());
        if (take == null) {
            return intent != Intent.FILL && waterBuckets(rear) > 0 ? Phase.INPUT_WATER : Phase.BUCKET;
        }
        var forward = MechanicalPressBlock.inventory(level, outlet);
        if (forward == null) return Phase.OUTLET;
        SlotChange fill = MechanicalPressBlock.findOutput(forward, Items.WATER_BUCKET.getDefaultInstance());
        if (fill == null) {
            return intent != Intent.FILL && waterBuckets(forward) == forward.getContainerSize()
                    ? Phase.OUTPUT_WATER : Phase.FULL;
        }
        if (intent == Intent.LOCAL) return Phase.PLANNED;
        if (!ComparatorOutput.canMarkChanged(level, intake, rear)
                || !ComparatorOutput.canSetItem(level, outlet, forward, fill.slot())) return Phase.UNLOADED;
        if(RiverReach.available(level,river(level,pos))<1000)return Phase.LOW_FLOW;
        var power = drive(level, pos, pump, intent, Electrical.PUMP_J);
        if (intent != Intent.FILL || power != Phase.READY) return power;
        if (MechanicalPressBlock.inventory(level, intake) != take.box()) return Phase.INPUT;
        if (MechanicalPressBlock.inventory(level, outlet) != fill.box()) return Phase.OUTLET;
        ItemStack live = take.box().getItem(take.slot());
        if (!ItemStack.isSameItemSameComponents(live, Items.BUCKET.getDefaultInstance())) return Phase.BUCKET;
        if (!fill.box().getItem(fill.slot()).isEmpty()) return Phase.FULL;
        if(bucketFromRiver(level,pos,()->take.exchangeOne(fill))!=1000)return Phase.LOW_FLOW;
        GridWork.spend(level, pos, pump, Electrical.PUMP_J);
        FrontierOrders.waterDelivered(level);
        return Phase.READY;
    }

    private static Phase supplyLine(ServerLevel level, BlockPos pos, BlockState pump, Intent intent,
                                     MachinePorts ports, BlockPos intake, BlockPos outlet) {
        Direction face = ports.side(Role.PRODUCT).getOpposite();
        var line = FluidLine.makeup(level, outlet, face);
        if (line.exhausted()) return Phase.PIPE_LIMIT;
        if (line.capacity() == 0) return Phase.PIPE_DRY;
        if(line.room()==0)return line.holding()?Phase.SETPOINT:Phase.PIPE_FULL;
        var wet=river(level,pos);int available=RiverReach.available(level,wet);
        if(available==0)return Phase.LOW_FLOW;
        var target=PumpStroke.into(Math.min(line.room(),available));
        if (intent == Intent.LOCAL) return Phase.PIPE_READY;
        var stage = drive(level, pos, pump, intent, target.joules());
        if (intent != Intent.FILL) return stage == Phase.READY ? Phase.PIPE_READY : stage;
        if (stage != Phase.READY && stage != Phase.POWER) return stage;
        int held = EnergyBuffer.storedJ(level, pos, pump);
        if (held < Electrical.PUMP_J_PER_MB || !ports.holds(level, pos, pump)
                || obstruction(level, pos, intake, outlet) != null) return Phase.POWER;
        // Taking power can light the attached boiler and change which tank needs water.
        var liveLine=FluidLine.makeup(level,outlet,face);
        int delivered=RiverReach.draw(level,wet,target.lifted(held),false,n->liveLine.supply(n,null));
        if (delivered <= 0) return line.holding() ? Phase.SETPOINT : Phase.PIPE_FULL;
        GridWork.spend(level, pos, pump, delivered * Electrical.PUMP_J_PER_MB);
        FrontierOrders.waterDelivered(level);
        return Phase.READY;
    }

    private static Phase drive(ServerLevel level, BlockPos pos, BlockState state, Intent intent, int targetJ) {
        int held = EnergyBuffer.storedJ(level, pos, state);
        if (held >= targetJ) return Phase.READY;
        var ports = MachinePorts.resolve(level, pos, state);
        var shaft = MechanicalPressBlock.waterShaft(level, pos, ports.side(Role.SHAFT));
        boolean mechanical = shaft == MechanicalPressBlock.Drive.RUNNING;
        if (mechanical && intent == Intent.PREVIEW) return Phase.WATER_DRIVE;
        int rated = Electrical.PUMP_J * INTERVAL / ProcessWater.PUMP_TICKS;
        int request = Math.min(targetJ - held, rated);
        int paid = mechanical ? request : PowerCableBlock.transfer(level, pos, ports.side(Role.POWER), request,
                rated, intent == Intent.FILL);
        if (intent != Intent.FILL) {
            if (paid > 0) return Phase.READY;
            if (shaft == MechanicalPressBlock.Drive.CLUTCH) return Phase.CLUTCH;
            if (shaft == MechanicalPressBlock.Drive.MISALIGNED) return Phase.AXIS;
            return Phase.POWER;
        }
        if (paid <= 0 || !EnergyBuffer.storeJ(level, pos, state, held + paid)) return Phase.POWER;
        if (mechanical) HydraulicDrive.drivenBy(level, pos, ports.side(Role.SHAFT));
        return held + paid >= targetJ ? Phase.READY : paid < request ? Phase.POWER : Phase.LIFTING;
    }

    /// 两台泵共用蓄水箱，各自只取自己的空桶和动力。
    private static Phase twinTank(ServerLevel level, BlockPos pos, BlockState pump, BlockPos intake,
                                  BlockPos outlet, Intent intent, @Nullable Player viewer) {
        if (level.getBlockState(pos) != pump) return Phase.TWIN_WAIT;
        var front = MachinePorts.resolve(level, pos, pump).side(Role.PRODUCT);
        var tank = TwinTank.at(level, intake, outlet, front);
        if (tank == null) return Phase.TWIN_WAIT;
        if (intent == Intent.LOCAL) return Phase.TWIN_LOCAL;
        if (intent == Intent.PREVIEW && !tank.visible(level, viewer)) return Phase.TWIN_VIEW;
        var take = MechanicalPressBlock.findInput(tank.rear, Items.BUCKET.getDefaultInstance());
        if (take == null) return intent == Intent.PREVIEW && waterBuckets(tank.rear) > 0 ? Phase.INPUT_WATER : Phase.BUCKET;
        int slot = tank.waterSlot();
        if (slot == TwinTank.MIXED) return Phase.TWIN_MIXED;
        if (slot < 0) return Phase.TWIN_FULL;
        var target = tank.chest.target(slot);
        var fill = new SlotChange(target, tank.chest.localSlot(slot), Items.WATER_BUCKET.getDefaultInstance());
        var bucket = tank.rear.getItem(take.slot());
        int count = bucket.getCount();
        if (!tank.ready(level, take, bucket, target, fill)) return Phase.UNLOADED;
        if(RiverReach.available(level,river(level,pos))<1000)return Phase.LOW_FLOW;
        var power = drive(level, pos, pump, intent, Electrical.PUMP_J);
        if (intent != Intent.FILL || power != Phase.READY) return power;

        var blocked = obstruction(level, pos, intake, outlet);
        if (blocked != null) return blocked;
        /// 纯水是开批条件。供电的锅炉可能刚在别的槽退桶，本批只复核预留槽。
        if (level.getBlockState(pos) != pump || !tank.equals(TwinTank.at(level, intake, outlet, front))
                || tank.rear.getItem(take.slot()) != bucket || bucket.getCount() != count
                || !tank.ready(level, take, bucket, target, fill)) return Phase.TWIN_WAIT;
        if(bucketFromRiver(level,pos,()->take.exchangeOne(fill))!=1000)return Phase.LOW_FLOW;
        GridWork.spend(level, pos, pump, Electrical.PUMP_J);
        FrontierOrders.waterDelivered(level);
        return Phase.READY;
    }

    private record TwinTank(BarrelBlockEntity rear, BarrelBlockEntity partnerRear, PairedChest chest) {
        private static final int MIXED = -2;

        static @Nullable TwinTank at(ServerLevel level, BlockPos intake, BlockPos outlet, Direction front) {
            var state = level.getBlockState(outlet);
            if (!TransportBlockEntity.paired(state) || state.getValue(ChestBlock.FACING).getAxis() != front.getAxis()
                    || !(MechanicalPressBlock.inventoryAtActivePort(level, outlet, state) instanceof CompoundContainer pair))
                return null;
            var other = ChestBlock.getConnectedBlockPos(outlet, state);
            var opposite = front.getOpposite();
            var partner = other.relative(opposite);
            if (!PowerCableBlock.activePosition(level, partner)) return null;
            var pump = level.getBlockState(partner);
            if (!pump.is(ContentRegistry.RIVER_PUMP.get()) || pump.getValue(FACING) != front) return null;
            var rear = barrel(level, intake);
            var partnerRear = barrel(level, partner.relative(opposite));
            var chest = PairedChest.at(level, outlet, state, pair);
            return rear == null || partnerRear == null || chest == null ? null : new TwinTank(rear, partnerRear, chest);
        }

        private static @Nullable BarrelBlockEntity barrel(ServerLevel level, BlockPos pos) {
            if (!PowerCableBlock.activePosition(level, pos)) return null;
            var state = level.getBlockState(pos);
            return WorksCrateBlock.accepts(state)
                    && MechanicalPressBlock.inventoryAtActivePort(level, pos, state) instanceof BarrelBlockEntity barrel
                    && barrel.getClass() == BarrelBlockEntity.class && barrel.getLevel() == level
                    && barrel.getBlockPos().equals(pos) ? barrel : null;
        }

        boolean visible(ServerLevel level, @Nullable Player viewer) {
            if (viewer == null || viewer.level() != level || !viewer.isAlive() || viewer.isSpectator()) return false;
            return chest.canOpenBoth(level, viewer) && viewer.isWithinBlockInteractionRange(rear.getBlockPos(), 0.0)
                    && level.mayInteract(viewer, rear.getBlockPos()) && rear.canOpen(viewer);
        }

        int waterSlot() {
            int empty = -1;
            int size = chest.first().getContainerSize() + chest.second().getContainerSize();
            for (int i = 0; i < size; i++) {
                var stack = chest.target(i).getItem(chest.localSlot(i));
                if (stack.isEmpty()) {
                    if (empty < 0) empty = i;
                } else if (!stack.is(Items.WATER_BUCKET) || stack.getCount() != 1
                        || !stack.getComponentsPatch().isEmpty()) return MIXED;
            }
            return empty;
        }

        boolean ready(ServerLevel level, SlotChange take, ItemStack bucket, ChestBlockEntity target, SlotChange fill) {
            return !bucket.isEmpty() && bucket.is(Items.BUCKET) && bucket.getComponentsPatch().isEmpty()
                    && target.getItem(fill.slot()).isEmpty()
                    && rear.canTakeItem(target, take.slot(), bucket) && target.canPlaceItem(fill.slot(), fill.replacement())
                    && ComparatorOutput.canNotify(level, rear.getBlockPos()) && fill.canSetItem(level, target.getBlockPos());
        }
    }

    /// 后方留空时，同向锅炉优先用一只桶。炉底浸淬另须一枚留在原槽的魔导芯片。
    private static Phase sharedTank(ServerLevel level, BlockPos pos, BlockState pump, BlockPos intake,
                                    BlockPos outlet, Intent intent) {
        Direction front = MachinePorts.resolve(level, pos, pump).side(Role.PRODUCT);
        var boiler = outlet.relative(front);
        if (!PowerCableBlock.activePosition(level, boiler)) return Phase.UNLOADED;
        boolean steam = aligned(level.getBlockState(boiler), front);
        BlockState furnace = null;
        if (!steam) {
            if (!PowerCableBlock.activePosition(level, outlet.above())) return Phase.UNLOADED;
            furnace = level.getBlockState(outlet.above());
            if (!furnace.is(ContentRegistry.ALLOY_FURNACE.get())) return Phase.INPUT;
        }
        if (!(MechanicalPressBlock.inventory(level, outlet) instanceof BarrelBlockEntity tank)
                || tank.getClass() != BarrelBlockEntity.class || tank.getLevel() != level
                || !tank.getBlockPos().equals(outlet)) return Phase.UNLOADED;
        Phase invalid = steam ? Phase.SHARED_BUCKET : Phase.QUENCH_BUCKET;
        var slots = sharedSlots(tank, !steam);
        if (slots == null) return invalid;
        var bucket = tank.getItem(slots.bucket);
        if (bucket.is(Items.WATER_BUCKET)) return steam ? Phase.SHARED_WATER : Phase.QUENCH_WATER;
        if (intent == Intent.LOCAL) return Phase.PLANNED;
        if (!ComparatorOutput.canNotify(level, outlet)) return Phase.UNLOADED;
        var tankState = tank.getBlockState();
        var chip = steam ? ItemStack.EMPTY : tank.getItem(slots.chip);
        if(RiverReach.available(level,river(level,pos))<1000)return Phase.LOW_FLOW;
        var power = drive(level, pos, pump, intent, Electrical.PUMP_J);
        if (intent != Intent.FILL || power != Phase.READY) return power;

        /// 锅炉可能刚沿铜缆放出一份余电，复核的是原机位和朝向，不是余电数。
        var blocked = obstruction(level, pos, intake, outlet);
        if (blocked != null) return blocked;
        if (level.getBlockState(pos) != pump || !level.getBlockState(intake).isAir()
                || !PowerCableBlock.activePosition(level, boiler) || aligned(level.getBlockState(boiler), front) != steam
                || !steam && (!PowerCableBlock.activePosition(level, outlet.above())
                        || level.getBlockState(outlet.above()) != furnace)
                || MechanicalPressBlock.inventory(level, outlet) != tank || tank.getBlockState() != tankState
                || !ComparatorOutput.canNotify(level, outlet)) return Phase.UNLOADED;
        if (!slots.equals(sharedSlots(tank, !steam)) || tank.getItem(slots.bucket) != bucket
                || !bucket.is(Items.BUCKET) || !steam && tank.getItem(slots.chip) != chip) return invalid;
        if(bucketFromRiver(level,pos,()->tank.setItem(slots.bucket,Items.WATER_BUCKET.getDefaultInstance()))!=1000)return Phase.LOW_FLOW;
        GridWork.spend(level, pos, pump, Electrical.PUMP_J);
        FrontierOrders.waterDelivered(level);
        return Phase.READY;
    }

    private static boolean aligned(BlockState state, Direction front) {
        return state.is(ContentRegistry.STEAM_GENERATOR.get()) && state.getValue(SteamGeneratorBlock.FACING) == front;
    }

    private record SharedSlots(int bucket, int chip) {}

    private static @Nullable SharedSlots sharedSlots(BarrelBlockEntity tank, boolean quench) {
        int bucket = -1;
        int chip = -1;
        for (int i = 0; i < tank.getContainerSize(); i++) {
            var stack = tank.getItem(i);
            if (stack.isEmpty()) continue;
            if (stack.getCount() != 1 || !stack.getComponentsPatch().isEmpty()) return null;
            if (bucket < 0 && (stack.is(Items.BUCKET) || stack.is(Items.WATER_BUCKET))) bucket = i;
            else if (quench && chip < 0 && stack.is(ContentRegistry.ARCANE_CHIP.get())) chip = i;
            else return null;
        }
        return bucket < 0 || quench && chip < 0 ? null : new SharedSlots(bucket, chip);
    }

    private static int waterBuckets(Container barrel) {
        var water = Items.WATER_BUCKET.getDefaultInstance();
        int count = 0;
        for (int slot = 0; slot < barrel.getContainerSize(); slot++) {
            ItemStack stack = barrel.getItem(slot);
            if (stack.getCount() == 1 && ItemStack.isSameItemSameComponents(stack, water)) count++;
        }
        return count;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!player.isSecondaryUseActive() && player instanceof net.minecraft.server.level.ServerPlayer viewer
                && MachinePortsMenu.open(viewer, pos)) return InteractionResult.SUCCESS;
        if (level instanceof ServerLevel server) {
            player.sendOverlayMessage(shoreline(server,pos,cycle(server, pos, state, Intent.PREVIEW, player).hint(server)));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return shoreline(level,pos,machineStatus(level,pos,state));
    }
    private static Component shoreline(ServerLevel l,BlockPos p,Component action){
        var inlet=river(l,p);var shore=InlandLakes.lookup(l,inlet).pool();if(shore==null)return action;
        return action.copy().append("\n").append(Component.translatable(STATUS+"lake_stock",
                EngineeringUnits.volume(InlandLakes.available(l,inlet.getY(),shore)),EngineeringUnits.volume(shore.volume()),shore.seepage()));
    }
    private Component machineStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (level.isAreaLoaded(pos, 2) && TransportBlockEntity.present(level, pos) instanceof HydraulicDrive drive
                && !level.hasNeighborSignal(pos)) {
            int lifted = drive.joules() / Electrical.PUMP_J_PER_MB;
            if (drive.mode() == ProcessBuffer.RUNNING) {
                int moved = drive.deliveredMb(level.getGameTime());
                if (moved > 0) return Component.translatable(STATUS + "delivered", EngineeringUnits.volume(moved));
                if (lifted > 0) {
                    int watts = PowerCircuit.actualW(level, pos);
                    String head = EngineeringUnits.volume(lifted);
                    return watts > 0 ? Component.translatable(STATUS + "active_power", head, EngineeringUnits.power(watts))
                            : Component.translatable(STATUS + "active", head);
                }
            } else if (drive.mode() == ProcessBuffer.UNPOWERED) {
                if (lifted == 0) return Phase.POWER.message(level);
                return Component.translatable(STATUS + "stopped", EngineeringUnits.volume(lifted));
            }
        }
        return cycle(level, pos, state, Intent.LOCAL, null).message(level);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
    }
}
