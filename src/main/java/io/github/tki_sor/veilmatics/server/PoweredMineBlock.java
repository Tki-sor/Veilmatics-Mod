package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.DeepLodeReserves.Observation;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.simulation.MineCycle;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.ticks.TickPriority;
import org.jspecify.annotations.Nullable;

/// 矿种和储量跟随选中的井柱。电源和出料始终接在井头。
public final class PoweredMineBlock extends Block implements PowerProbeItem.LocalReadout, EnergyBuffer.Host {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty REAR_BORE = BooleanProperty.create("rear_bore");
    public static final BooleanProperty SORTING = BooleanProperty.create("sorting");
    public static final EnumProperty<SortingRoute> SORTING_ROUTE = EnumProperty.create("sorting_route", SortingRoute.class);
    private static final BooleanProperty SPENT = BooleanProperty.create("spent");
    private static final int INTERVAL = MineCycle.TICKS;
    private static final int SHAFT_COUNT = MineCycle.SHAFT_COUNT;
    private static final int MAIN_NUGGETS = MineCycle.MAIN_NUGGETS;
    private static final int SECONDARY_NUGGETS = MineCycle.SECONDARY_NUGGETS;
    private static final String STATUS = "status.veilmatics.powered_mine.";
    private static final String SITE = "message.veilmatics.geologic_sampler.site.";

    public enum SortingRoute implements StringRepresentable {
        DEFAULT, IRON_FRONT, COPPER_FRONT;

        public boolean ironFirst(boolean ironOre) {
            return this == IRON_FRONT || this == DEFAULT && ironOre;
        }

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    @Override public MineHead newBlockEntity(BlockPos pos, BlockState state) {
        return new MineHead(pos, state);
    }

    public PoweredMineBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(REAR_BORE, false).setValue(SPENT, false).setValue(SORTING, false)
                .setValue(SORTING_ROUTE, SortingRoute.DEFAULT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, REAR_BORE, SPENT, SORTING, SORTING_ROUTE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, outletDirection(context));
    }

    private static Direction outletDirection(UseOnContext context) {
        return context.getHorizontalDirection().getOpposite();
    }

    private static boolean verticalShaft(BlockState state) {
        return state.is(ContentRegistry.SHAFT.get()) && state.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y;
    }

    private static boolean foundation(ServerLevel level, BlockPos pos) {
        BlockState base = level.getBlockState(pos);
        return !base.hasBlockEntity() && (base.is(BlockTags.ORES) || GeologicSamplerItem.rock(base))
                && base.isCollisionShapeFullBlock(level, pos) && base.isFaceSturdy(level, pos, Direction.UP);
    }

    private static boolean available(ServerLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos)
                && MechanicalPressBlock.active(level, pos);
    }

    public static BlockPos activeBore(BlockPos head, BlockState state) {
        return state.getValue(REAR_BORE) ? head.relative(state.getValue(FACING).getOpposite()) : head;
    }

    private static @Nullable Idle columnFault(ServerLevel level, BlockPos top, boolean rear) {
        /// 井柱内只有高度变化。主、后两柱各在第一根轴处确认本列的边界与区块活动状态。
        int first = rear ? 0 : 1;
        for (int depth = first; depth <= SHAFT_COUNT; depth++) {
            BlockPos shaft = top.below(depth);
            if (!level.isInWorldBounds(shaft)) return rear ? Idle.REAR_SHAFT : Idle.SHAFT;
            if (depth == first && !available(level, shaft)) return Idle.UNLOADED;
            if (!verticalShaft(level.getBlockState(shaft))) return rear ? Idle.REAR_SHAFT : Idle.SHAFT;
        }
        BlockPos base = top.below(SHAFT_COUNT + 1);
        if (!level.isInWorldBounds(base)) return rear ? Idle.REAR_FOUNDATION : Idle.FOUNDATION;
        if (!foundation(level, base)) return rear ? Idle.REAR_FOUNDATION : Idle.FOUNDATION;
        return null;
    }

    private static @Nullable Idle rearFault(ServerLevel level, BlockPos head, BlockPos rear) {
        if (level.dimension() != Level.OVERWORLD) return Idle.WORLD;
        if (!available(level, head)) return Idle.UNLOADED;
        if (DeepLodes.cell(head.getX()) == DeepLodes.cell(rear.getX())
                && DeepLodes.cell(head.getZ()) == DeepLodes.cell(rear.getZ())) return Idle.REAR_EDGE;
        Idle fault = columnFault(level, head, false);
        return fault != null ? fault : columnFault(level, rear, true);
    }

    /// 从机头朝后点最上层轴，只认视线反推的这一台主井，不搜索周围矿格。
    static InteractionResult sampleRearColumn(UseOnContext context, Player player, BlockState shaft) {
        if (!verticalShaft(shaft)) return InteractionResult.PASS;
        var level = context.getLevel();
        var rear = context.getClickedPos();
        var front = context.getHorizontalDirection().getOpposite();
        var head = rear.relative(front);
        if (level instanceof ServerLevel world && !available(world, head)) return InteractionResult.PASS;
        var mine = PowerCableBlock.loaded(level, head);
        if (mine == null || !mine.is(ContentRegistry.POWERED_MINE.get()) || mine.getValue(REAR_BORE)
                || mine.getValue(FACING) != front) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!canOperate(server, head, player)) return InteractionResult.FAIL;
        for (int depth = 0; depth <= SHAFT_COUNT + 1; depth++) {
            if (!canOperate(server, rear.below(depth), player)) return InteractionResult.FAIL;
        }
        var sampler = player.getMainHandItem();
        if (!player.isAlive() || !player.isSecondaryUseActive() || !player.getOffhandItem().isEmpty()
                || !sampler.is(ContentRegistry.GEOLOGIC_SAMPLER.get()) || sampler != context.getItemInHand()
                || WorkshopReach.active(player) || PowerCableBlock.loaded(server, head) != mine
                || PowerCableBlock.loaded(server, rear) != shaft
                || !server.isInWorldBounds(rear.above()) || !server.getBlockState(rear.above()).isAir())
            return InteractionResult.FAIL;
        var fault = rearSurveyFault(server, head, mine, rear, player);
        player.sendOverlayMessage(fault != null ? fault
                : SurveyNotes.sampleFooting(sampler, server, rear.below(SHAFT_COUNT + 1)));
        return InteractionResult.SUCCESS;
    }

    /// 断开的副井不能被当作原井复勘。
    static @Nullable Component rearSurveyFault(ServerLevel level, BlockPos head, BlockState state, BlockPos bore, Player player) {
        Idle fault = rearFault(level, head, bore);
        if (fault == null) return null;
        if (fault == Idle.UNLOADED) return Component.translatable(SITE + "unavailable");
        return Component.translatable(STATUS + "rear", Component.translatable(STATUS + idleKey(level, head, state, fault, player)));
    }

    private static String idleKey(ServerLevel level, BlockPos head, BlockState state, Idle fault, @Nullable Player player) {
        if (player != null && state.getValue(REAR_BORE) && state.getValue(SPENT)
                && (fault == Idle.SHAFT || fault == Idle.FOUNDATION || fault == Idle.REAR_SHAFT || fault == Idle.REAR_FOUNDATION)
                && canOperate(level, head, player) && PowerCableBlock.loaded(level, head) == state
                && ComparatorOutput.canNotify(level, head)) return "rear_last_spent";
        return fault.name().toLowerCase(Locale.ROOT);
    }

    /// 井口直立于采样点上方，只看净空和出口方向。
    static Component surfaceHint(ServerLevel level, BlockPos ground, UseOnContext context) {
        if (!available(level, ground)) return Component.translatable(SITE + "unavailable");
        if (!foundation(level, ground)) return Component.translatable(STATUS + "foundation");
        BlockPos head = ground.above(SHAFT_COUNT + 1);
        for (int depth = SHAFT_COUNT; depth >= 1; depth--) {
            BlockPos pos = head.below(depth);
            if (!available(level, pos)) return Component.translatable(SITE + "unavailable");
            BlockState part = level.getBlockState(pos);
            if (!part.isAir() && !verticalShaft(part)) return Component.translatable(SITE + "shaft", pos.getY());
        }
        if (!available(level, head)) return Component.translatable(SITE + "unavailable");
        BlockState machine = level.getBlockState(head);
        Direction front = outletDirection(context);
        if (machine.getBlock() instanceof PoweredMineBlock) front = machine.getValue(FACING);
        else if (!machine.isAir()) return Component.translatable(SITE + "head", head.getY());

        BlockPos outlet = head.relative(front);
        if (!available(level, outlet)) return Component.translatable(SITE + "unavailable");
        BlockState port = level.getBlockState(outlet);
        Component direction = Component.translatable("hud.veilmatics." + front.getSerializedName());
        if (port.is(Blocks.HOPPER)) {
            if (machine.getBlock() instanceof PoweredMineBlock && machine.getValue(SORTING))
                return Component.translatable(STATUS + "sort_front");
            if (port.getValue(HopperBlock.FACING) != Direction.DOWN) return Component.translatable(STATUS + "hopper_direction");
            return Component.translatable(SITE + "hopper", head.getY(), direction);
        }
        if (!port.isAir() && !WorksCrateBlock.accepts(port)) return Component.translatable(SITE + "barrel", direction);
        return Component.translatable(SITE + "clear", head.getY(), direction);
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

    /// 比较器只读本井上一次确认的采尽标记，不查询共享储量。
    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return state.getValue(SPENT) ? 15 : 0;
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(SPENT)) ComparatorOutput.update(level, pos, this);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Inspection inspection = inspect(level, pos, state);
        Plan plan = inspection.plan;
        boolean spent = plan == Idle.SPENT;
        if (inspection.observation != null && plan != Idle.UNLOADED && state.getValue(SPENT) != spent) {
            if (!ComparatorOutput.canNotify(level, pos)
                    || !level.setBlock(pos, state.setValue(SPENT, spent), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) {
                level.scheduleTick(pos, this, INTERVAL);
                return;
            }
            level.updateNeighbourForOutputSignal(pos, this);
        }
        if (plan instanceof Idle idle) {
            MineHead.hold(level, pos, switch (idle) {
                case FULL, OUTLET, SORT_FRONT, SORT_FRONT_FULL, HOPPER_WAIT, HOPPER_DIRECTION -> MineHead.Brake.FRONT;
                case SORT_TOP, SORT_TOP_FULL -> MineHead.Brake.TOP;
                case PAUSED, HOPPER_LOCKED -> MineHead.Brake.OFF;
                default -> MineHead.Brake.RELEASED;
            });
        }
        if (plan == Idle.WORLD || plan == Idle.BARREN || spent) return;
        int before = 0;
        if (!(plan instanceof Idle)) {
            var live = level.getBlockState(pos);
            if (!live.is(this)) return;
            before = EnergyBuffer.storedJ(level, pos, live);
            var work = GridWork.advance(level, pos, live, MineCycle.ENERGY_J, INTERVAL);
            if (work != GridWork.READY) {
                MineHead.settle(level, pos, before, 0, null);
                level.scheduleTick(pos, this, PowerWindow.TICKS);
                return;
            }
        }
        boolean supplied = switch (plan) {
            case BarrelBatch batch -> batch.deliver(level, pos, inspection);
            case DirectDrop drop -> drop.deliver(level, pos, inspection);
            case Idle idle -> false;
        };
        if (supplied) {
            GridWork.spend(level, pos, state, MineCycle.ENERGY_J);
            var sample = inspection.observation;
            if (sample != null) MineHead.settle(level, pos, before,
                    (sample.lode().material() == DeepLodes.Material.IRON ? 1 : -1) * batchSize(sample),
                    plan instanceof BarrelBatch batch ? batch.sorted : null);
        } else if (!(plan instanceof Idle)) {
            MineHead.settle(level, pos, before, 0, null);
        }
        if (supplied && plan instanceof BarrelBatch batch) {
            if (batch.sorted == null) FrontierOrders.mineDelivered(level);
            else FrontierOrders.sortedDelivered(level);
        }
        int delay = plan instanceof Idle ? INTERVAL : PowerWindow.TICKS;
        level.scheduleTick(pos, this, delay, supplied ? TickPriority.LOW : TickPriority.NORMAL);
    }

    private sealed interface Plan {}

    private enum Idle implements Plan {
        WORLD, UNLOADED, BARREN, SPENT, PAUSED, SHAFT, FOUNDATION, OUTLET, FULL,
        SORT_FRONT, SORT_TOP, SORT_FRONT_FULL, SORT_TOP_FULL,
        HOPPER_DIRECTION, HOPPER_LOCKED, HOPPER_WAIT, REAR_EDGE, REAR_SHAFT, REAR_FOUNDATION
    }

    private static Item nugget(boolean iron) {
        return iron ? Items.IRON_NUGGET : Items.COPPER_NUGGET;
    }

    /// 换井可固定两桶的物料，六粒主产和两粒伴产仍跟着矿种走。
    record SortedOutput(SortingRoute route, Item frontItem, int frontCount, Item topItem, int topCount) {
        static SortedOutput of(SortingRoute route, DeepLodes.Material ore, int amount) {
            boolean ironOre = ore == DeepLodes.Material.IRON;
            boolean ironFront = route.ironFirst(ironOre);
            boolean mainFront = ironFront == ironOre;
            return new SortedOutput(route, nugget(ironFront), amount * (mainFront ? MAIN_NUGGETS : SECONDARY_NUGGETS),
                    nugget(!ironFront), amount * (mainFront ? SECONDARY_NUGGETS : MAIN_NUGGETS));
        }
    }

    private static boolean selected(ServerLevel level, BlockPos pos, BlockPos bore, Direction front,
                                    @Nullable SortedOutput sorted) {
        if (!available(level, pos) || (!bore.equals(pos) && !available(level, bore))) return false;
        var mine = PowerCableBlock.loaded(level, pos);
        return mine != null && mine.getBlock() instanceof PoweredMineBlock && !SignalLanes.held(level,pos)
                && mine.getValue(FACING) == front
                && mine.getValue(SORTING) == (sorted != null) && activeBore(pos, mine).equals(bore)
                && (sorted == null || mine.getValue(SORTING_ROUTE) == sorted.route);
    }

    private record BarrelBatch(DeepLodes.Material material, Item ore, @Nullable SortedOutput sorted, int amount,
                               Direction front, Batch output, int[] additions) implements Plan {
        private static boolean sameBarrel(ServerLevel level, BlockPos outlet, Container expected) {
            if (!available(level, outlet)) return false;
            var state = PowerCableBlock.loaded(level, outlet);
            if (state == null || !WorksCrateBlock.accepts(state)) return false;
            var barrel = TransportBlockEntity.present(level, outlet);
            return barrel != null && barrel.getBlockState() == state && barrel.getLevel() == level
                    && barrel.getBlockPos().equals(outlet) && TransportBlockEntity.storage(level, barrel) == expected;
        }

        private boolean current(ServerLevel level, BlockPos pos, BlockPos bore) {
            var slots = output.changes();
            var frontBarrel = slots.getFirst().box();
            var topBarrel = slots.getLast().box();
            if (!selected(level, pos, bore, front, sorted)
                    || !sameBarrel(level, pos.relative(front), frontBarrel)
                    || sorted != null && !sameBarrel(level, pos.above(), topBarrel)) return false;

            /// 只复核这批预留的槽。即便总容量没变，也不能覆盖换过的矿堆。
            int frontTotal = 0, topTotal = 0;
            for (int i = 0; i < slots.size(); i++) {
                var change = slots.get(i);
                var held = change.box().getItem(change.slot());
                if (!held.isEmpty() && !ItemStack.isSameItemSameComponents(held, change.replacement())) return false;
                if (additions[i] <= 0 || held.getCount() + additions[i] != change.replacement().getCount()) return false;
                if (change.box() == frontBarrel) frontTotal += additions[i];
                else if (sorted != null && change.box() == topBarrel) topTotal += additions[i];
                else return false;
            }
            return sorted == null ? frontTotal == amount
                    : frontTotal == sorted.frontCount && topTotal == sorted.topCount;
        }

        /// 双桶都写入后才通知比较器。原版木桶的事务写入不会在两路之间回调。
        private boolean deliverSorted() {
            var slots = output.changes();
            var original = new ItemStack[slots.size()];
            for (int i = 0; i < slots.size(); i++) {
                var change = slots.get(i);
                var barrel = (BarrelBlockEntity) change.box();
                original[i] = barrel.getItem(change.slot());
                barrel.setItem(change.slot(), change.replacement(), true);
                var stored = barrel.getItem(change.slot());
                if (stored == change.replacement() && stored.getCount() == original[i].getCount() + additions[i]) continue;
                for (int j = 0; j <= i; j++) {
                    var undo = slots.get(j);
                    ((BarrelBlockEntity) undo.box()).setItem(undo.slot(), original[j], true);
                }
                return false;
            }
            slots.getFirst().box().setChanged();
            slots.getLast().box().setChanged();
            return true;
        }

        boolean deliver(ServerLevel level, BlockPos pos, Inspection inspection) {
            var bore = inspection.bore;
            return DeepLodeReserves.extractObserved(level, bore, inspection.observation, material, amount, () -> {
                if (!current(level, pos, bore)) return false;
                if (sorted != null) {
                    return ComparatorOutput.canNotify(level, pos.relative(front))
                            && ComparatorOutput.canNotify(level, pos.above()) && deliverSorted();
                }
                output.deliverSingleOutput();
                return true;
            });
        }
    }

    /// 只投一批到空的下向漏斗，后续下放与冷却交给漏斗自己处理。
    private record DirectDrop(DeepLodes.Material material, Direction front, HopperBlockEntity hopper,
                              ItemStack parcel) implements Plan {
        @Nullable Idle blocked(ServerLevel level, BlockPos outlet, BlockState state) {
            if (state.getValue(HopperBlock.FACING) != Direction.DOWN) return Idle.HOPPER_DIRECTION;
            if (!state.getValue(HopperBlock.ENABLED)) return Idle.HOPPER_LOCKED;
            if (hopper.getClass() != HopperBlockEntity.class || hopper.getType() != BlockEntityTypes.HOPPER
                    || hopper.getLevel() != level || !hopper.getBlockPos().equals(outlet)
                    || hopper.getBlockState() != state || hopper.getLootTable() != null
                    || hopper.getContainerSize() != HopperBlockEntity.HOPPER_CONTAINER_SIZE
                    || !ComparatorOutput.canNotify(level, outlet)) return Idle.UNLOADED;
            if (!hopper.isEmpty() || !hopper.canPlaceItem(0, parcel)
                    || hopper.getMaxStackSize(parcel) < parcel.getCount()) return Idle.HOPPER_WAIT;
            return null;
        }

        private boolean current(ServerLevel level, BlockPos pos, BlockPos bore) {
            BlockPos outlet = pos.relative(front);
            if (!selected(level, pos, bore, front, null) || !available(level, outlet)) return false;
            var state = PowerCableBlock.loaded(level, outlet);
            return state != null && state.is(Blocks.HOPPER) && TransportBlockEntity.present(level, outlet) == hopper
                    && blocked(level, outlet, state) == null;
        }

        boolean deliver(ServerLevel level, BlockPos pos, Inspection inspection) {
            var bore = inspection.bore;
            return DeepLodeReserves.extractObserved(level, bore, inspection.observation, material, parcel.getCount(), () -> {
                if (!current(level, pos, bore)) return false;
                /// 空槽能接整批。原生投料返回未收的部分，只有全收才扣矿。
                return HopperBlockEntity.addItem(null, hopper, parcel, front.getOpposite()).isEmpty();
            });
        }
    }

    private record Inspection(BlockPos bore, @Nullable Observation observation, Plan plan) {}

    private static Inspection inspect(ServerLevel level, BlockPos pos, BlockState state) {
        BlockPos bore = activeBore(pos, state);
        if (state.getValue(REAR_BORE)) {
            Idle fault = rearFault(level, pos, bore);
            if (fault != null) return new Inspection(bore, null, fault);
        }
        var observation = DeepLodeReserves.observe(level, bore);
        return new Inspection(bore, observation, prepare(level, pos, state, observation));
    }

    private static int batchSize(Observation observation) {
        return Math.min(observation.lode().grade(), observation.remaining());
    }

    static int washSource(ServerLevel level, BlockPos head) {
        if (!available(level, head) || !level.isAreaLoaded(head, 1)) return HydroHoistBlock.UNLOADED;
        var state = level.getBlockState(head);
        if (!(state.getBlock() instanceof PoweredMineBlock)) return HydroHoistBlock.DISCONNECTED;
        if (level.dimension() != Level.OVERWORLD) return HydroHoistBlock.NO_VEIN;
        var bore = activeBore(head, state);
        var fault = state.getValue(REAR_BORE) ? rearFault(level, head, bore) : columnFault(level, head, false);
        if (fault != null) return fault == Idle.UNLOADED ? HydroHoistBlock.UNLOADED : HydroHoistBlock.DISCONNECTED;
        if (SignalLanes.held(level,head)) return HydroHoistBlock.STOPPED;
        return switch (DeepLodes.at(level.getSeed(), bore.getX(), bore.getZ()).material()) {
            case IRON -> HydroHoistBlock.IRON;
            case COPPER -> HydroHoistBlock.COPPER;
            case NONE -> HydroHoistBlock.NO_VEIN;
        };
    }

    private static @Nullable Item rawOre(DeepLodes lode) {
        return switch (lode.material()) {
            case IRON -> Items.RAW_IRON;
            case COPPER -> Items.RAW_COPPER;
            case NONE -> null;
        };
    }

    private static Plan prepare(ServerLevel level, BlockPos pos, BlockState state, @Nullable Observation observation) {
        if (observation == null) return level.dimension() == Level.OVERWORLD ? Idle.UNLOADED : Idle.WORLD;
        DeepLodes lode = observation.lode();
        Item ore = rawOre(lode);
        if (ore == null) return Idle.BARREN;
        int amount = batchSize(observation);
        if (amount == 0) return Idle.SPENT;

        if (!level.isAreaLoaded(pos, 2)) return Idle.UNLOADED;
        if (SignalLanes.held(level,pos)) return Idle.PAUSED;
        if (!state.getValue(REAR_BORE)) {
            Idle fault = columnFault(level, pos, false);
            if (fault != null) return fault;
        }
        Direction front = state.getValue(FACING);
        BlockPos outlet = pos.relative(front);
        if (!available(level, outlet)) return Idle.UNLOADED;
        var port = level.getBlockState(outlet);
        boolean sorting = state.getValue(SORTING);
        if (!sorting && port.is(Blocks.HOPPER)) {
            if (!(TransportBlockEntity.present(level, outlet) instanceof HopperBlockEntity hopper)) return Idle.UNLOADED;
            var drop = new DirectDrop(lode.material(), front, hopper, ore.getDefaultInstance().copyWithCount(amount));
            var blocked = drop.blocked(level, outlet, port);
            return blocked == null ? drop : blocked;
        }
        if (!WorksCrateBlock.accepts(port)) return sorting ? Idle.SORT_FRONT : Idle.OUTLET;
        var barrel = MechanicalPressBlock.inventoryAtActivePort(level, outlet, port);
        if (barrel == null) return sorting ? Idle.SORT_FRONT : Idle.OUTLET;
        var output = new Batch(level);
        SortedOutput sorted = null;
        if (sorting) {
            if (barrel.getClass() != BarrelBlockEntity.class) return Idle.SORT_FRONT;
            BlockPos upper = pos.above();
            if (!level.isInWorldBounds(upper)) return Idle.SORT_TOP;
            if (!available(level, upper)) return Idle.UNLOADED;
            var topPort = level.getBlockState(upper);
            if (!WorksCrateBlock.accepts(topPort)) return Idle.SORT_TOP;
            var top = MechanicalPressBlock.inventoryAtActivePort(level, upper, topPort);
            if (top == null || top == barrel || top.getClass() != BarrelBlockEntity.class) return Idle.SORT_TOP;
            sorted = SortedOutput.of(state.getValue(SORTING_ROUTE), lode.material(), amount);
            if (!output.reserve(barrel, sorted.frontItem, sorted.frontCount)) return Idle.SORT_FRONT_FULL;
            if (!output.reserve(top, sorted.topItem, sorted.topCount)) return Idle.SORT_TOP_FULL;
            if (!ComparatorOutput.canNotify(level, upper)) return Idle.UNLOADED;
        } else if (!output.reserve(barrel, ore, amount)) return Idle.FULL;
        var slots = output.changes();
        int[] additions = new int[slots.size()];
        for (int i = 0; i < slots.size(); i++) {
            var change = slots.get(i);
            additions[i] = change.replacement().getCount() - change.box().getItem(change.slot()).getCount();
        }
        if (!ComparatorOutput.canNotify(level, outlet)) return Idle.UNLOADED;
        return new BarrelBatch(lode.material(), ore, sorted, amount, front, output, additions);
    }

    private static boolean sortingChip(ItemStack stack) {
        return stack.is(ContentRegistry.ARCANE_CHIP.get()) && stack.getComponentsPatch().isEmpty();
    }

    /// 非普通矿粒是无效样品，不能当作只持芯片切换分选档。
    private static @Nullable SortingRoute sampleRoute(ItemStack stack) {
        if (stack.isEmpty()) return SortingRoute.DEFAULT;
        SortingRoute route;
        if (stack.is(Items.IRON_NUGGET)) route = SortingRoute.IRON_FRONT;
        else if (stack.is(Items.COPPER_NUGGET)) route = SortingRoute.COPPER_FRONT;
        else return SortingRoute.DEFAULT;
        return stack.getComponentsPatch().isEmpty() ? route : null;
    }

    static boolean canOperate(ServerLevel level, BlockPos pos, Player player) {
        return player.level() == level && !player.isSpectator() && player.mayBuild()
                && player.isWithinBlockInteractionRange(pos, 0.0) && available(level, pos) && level.mayInteract(player, pos);
    }

    private static boolean hasOtherNugget(ServerLevel level, BlockPos port, Player player, Item other) {
        if (!player.isAlive() || !canOperate(level, port, player)) return false;
        var state = PowerCableBlock.loaded(level, port);
        if (state == null || !WorksCrateBlock.accepts(state)) return false;
        return MechanicalPressBlock.inventoryAtActivePort(level, port, state) instanceof BarrelBlockEntity barrel
                && barrel.getClass() == BarrelBlockEntity.class && barrel.getLevel() == level
                && barrel.getBlockPos().equals(port) && barrel.canOpen(player)
                && MechanicalPressBlock.hasModule(barrel, other);
    }

    /// 固定分选只改变后续交货。仅在设定时提示两桶里需要另行分走的矿粒。
    private static Component fixedRouteMessage(ServerLevel level, BlockPos pos, BlockState state, Player player) {
        boolean ironFront = state.getValue(SORTING_ROUTE) == SortingRoute.IRON_FRONT;
        Item front = nugget(ironFront), top = nugget(!ironFront);
        var message = Component.translatable(STATUS + "sorting_fixed",
                front.getDefaultInstance().getHoverName(), top.getDefaultInstance().getHoverName());
        boolean frontMixed = hasOtherNugget(level, pos.relative(state.getValue(FACING)), player, top);
        boolean topMixed = hasOtherNugget(level, pos.above(), player, front);
        if (!frontMixed && !topMixed) return message;
        String key = frontMixed && topMixed ? "sort_both_mixed" : frontMixed ? "sort_front_mixed" : "sort_top_mixed";
        return message.append(" · ").append(Component.translatable(STATUS + key));
    }

    private static boolean stoppedMainBore(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getValue(REAR_BORE)) return false;
        if (level.isAreaLoaded(pos, 2) && SignalLanes.held(level,pos)) return true;
        if (!state.getValue(SPENT)) return false;
        var observed = DeepLodeReserves.observe(level, pos);
        return observed != null && observed.lode().present() && observed.remaining() == 0;
    }

    private static boolean barrelSample(ItemStack stack) {
        return WorksCrateBlock.accepts(stack) && stack.getComponentsPatch().isEmpty();
    }

    /// 井和升级压机共用的那一只桶只转桶口，保留原方块实体。
    private static InteractionResult raisePressBarrel(ServerLevel level, BlockPos pos, BlockState state,
                                                      BlockPos port, Player player) {
        Direction front = state.getValue(FACING);
        var press = PowerCableBlock.loaded(level, port.relative(front));
        var outlet = PowerCableBlock.loaded(level, port);
        if (press == null || !press.is(ContentRegistry.MECHANICAL_PRESS.get())
                || !press.getValue(MechanicalPressBlock.UPGRADED)
                || MechanicalPressBlock.intake(level, port.relative(front), press.getValue(MechanicalPressBlock.FACING))
                        != front.getOpposite()
                || outlet == null || !WorksCrateBlock.accepts(outlet) || outlet.getValue(BarrelBlock.OPEN)
                || !stoppedMainBore(level, pos, state)
                || !(MechanicalPressBlock.inventoryAtActivePort(level, port, outlet) instanceof BarrelBlockEntity barrel)
                || barrel.getClass() != BarrelBlockEntity.class || barrel.getLevel() != level
                || !port.equals(barrel.getBlockPos())) {
            player.sendOverlayMessage(Component.translatable(STATUS + "turn_barrel_wait"));
            return InteractionResult.SUCCESS;
        }
        if (!barrel.canOpen(player)) return InteractionResult.FAIL;
        var upright = outlet.setValue(BarrelBlock.FACING, Direction.UP);
        if (upright != outlet && (!level.setBlock(port, upright, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)
                || TransportBlockEntity.present(level, port) != barrel || barrel.getBlockState() != upright))
            return InteractionResult.FAIL;
        player.sendOverlayMessage(Component.translatable(STATUS + "turn_barrel"));
        return InteractionResult.SUCCESS;
    }

    /// 只有主井的钻孔不随朝向移动。两口都已腾空时，换向不接管旧桶或邻线。
    private static InteractionResult turnOutlet(ServerLevel level, BlockPos pos, BlockState state,
                                                Player player, ItemStack compass, Direction face, ItemStack sample) {
        Direction front = state.getValue(FACING);
        BlockPos previous = pos.relative(front);
        boolean raise = !sample.isEmpty();
        BlockPos target = raise ? previous : pos.relative(face);
        if (!canOperate(level, pos, player) || !canOperate(level, target, player)
                || (raise && !canOperate(level, previous.relative(front), player))
                || !player.isAlive() || player.getOffhandItem() != sample
                || player.getMainHandItem() != compass || !compass.is(Items.COMPASS)
                || !compass.getComponentsPatch().isEmpty() || (raise ? !barrelSample(sample) : !sample.isEmpty())
                || player.isSecondaryUseActive() || WorkshopReach.active(player)
                || PowerCableBlock.loaded(level, pos) != state) return InteractionResult.FAIL;
        if (raise) return raisePressBarrel(level, pos, state, previous, player);
        if (!available(level, previous) || !level.getBlockState(previous).isAir()
                || !level.getBlockState(target).isAir() || !stoppedMainBore(level, pos, state)) {
            player.sendOverlayMessage(Component.translatable(STATUS + "turn_wait"));
            return InteractionResult.SUCCESS;
        }
        var next = state.setValue(FACING, face);
        if (!level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)
                || PowerCableBlock.loaded(level, pos) != next) return InteractionResult.FAIL;
        player.sendOverlayMessage(Component.translatable(STATUS + "turn",
                Component.translatable("hud.veilmatics." + face.getSerializedName())));
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (hand != InteractionHand.MAIN_HAND || player.isSecondaryUseActive()) return InteractionResult.PASS;
        if (stack.is(Items.COMPASS) && stack.getComponentsPatch().isEmpty()
                && hit.getBlockPos().equals(pos) && hit.getDirection().getAxis().isHorizontal()
                && hit.getDirection() != state.getValue(FACING) && !WorkshopReach.active(player)) {
            var sample = player.getOffhandItem();
            if (sample.isEmpty() || (hit.getDirection().getAxis() != state.getValue(FACING).getAxis() && barrelSample(sample)))
                return level instanceof ServerLevel server
                        ? turnOutlet(server, pos, state, player, stack, hit.getDirection(), sample)
                        : InteractionResult.SUCCESS;
        }
        boolean chip = sortingChip(stack);
        if (!chip && !stack.is(ContentRegistry.GEOLOGIC_SAMPLER.get())) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) {
            SortingRoute route = chip ? sampleRoute(player.getOffhandItem()) : SortingRoute.DEFAULT;
            if (!canOperate(server, pos, player)) return InteractionResult.FAIL;
            if (chip) {
                if (PowerCableBlock.loaded(server, pos) != state || player.getMainHandItem() != stack
                        || player.isSecondaryUseActive() || !sortingChip(stack)
                        || sampleRoute(player.getOffhandItem()) != route) return InteractionResult.FAIL;
                if (route == null) {
                    player.sendOverlayMessage(Component.translatable(STATUS + "sort_plain_sample"));
                    return InteractionResult.SUCCESS;
                }
                boolean fixed = route != SortingRoute.DEFAULT;
                var next = state.setValue(SORTING, fixed || !state.getValue(SORTING)).setValue(SORTING_ROUTE, route);
                if (next != state && !server.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE))
                    return InteractionResult.FAIL;
                if (fixed) {
                    player.sendOverlayMessage(fixedRouteMessage(server, pos, next, player));
                } else {
                    String phase = next.getValue(SORTING) ? "sorting_on" : "sorting_off";
                    player.sendOverlayMessage(Component.translatable(STATUS + phase));
                }
                return InteractionResult.SUCCESS;
            }
            BlockState next = state.cycle(REAR_BORE).setValue(SPENT, false);
            BlockPos bore = activeBore(pos, next);
            if (next.getValue(REAR_BORE)) {
                if (!available(server, bore)) {
                    player.sendOverlayMessage(Component.translatable(STATUS + "unloaded"));
                    return InteractionResult.SUCCESS;
                }
                if (!player.isWithinBlockInteractionRange(bore, 0.0) || !server.mayInteract(player, bore))
                    return InteractionResult.FAIL;
            }
            if (PowerCableBlock.loaded(server, pos) != state || player.getMainHandItem() != stack
                    || player.isSecondaryUseActive() || !stack.is(ContentRegistry.GEOLOGIC_SAMPLER.get()))
                return InteractionResult.FAIL;
            player.sendOverlayMessage(switchBore(server, pos, state, next, bore, player));
        }
        return InteractionResult.SUCCESS;
    }

    private Component switchBore(ServerLevel level, BlockPos pos, BlockState state, BlockState next,
                                 BlockPos bore, Player player) {
        Component message = Component.translatable(STATUS + "main_selected");
        if (next.getValue(REAR_BORE)) {
            var note = SurveyNotes.rearNote(player.getMainHandItem(), level, bore);
            var failure = certifyRear(level, pos, bore, player.getMainHandItem(), note);
            if (failure != null) return failure;
            if (note == null) return Component.translatable(STATUS + "rear_note");
            message = Component.translatable(STATUS + "rear_selected",
                    Component.translatable("deposit.veilmatics." + note.material().id()));
        }
        return engage(level, pos, state, next) ? message : Component.translatable(STATUS + "unloaded");
    }

    static @Nullable Component certifyRear(ServerLevel level, BlockPos pos, BlockPos bore, ItemStack sampler,
                                           SurveyNotes.@Nullable RearNote note) {
        Idle fault = rearFault(level, pos, bore);
        if (fault != null) return Component.translatable(STATUS + fault.name().toLowerCase(Locale.ROOT));
        if (note == null) return Component.translatable(STATUS + "rear_note");
        if (note.spent()) return Component.translatable(STATUS + "rear_old_spent");
        var observation = DeepLodeReserves.observe(level, bore);
        if (observation == null) return Component.translatable(STATUS + "unloaded");
        if (observation.lode().material() != note.material()) return Component.translatable(STATUS + "rear_note");
        if (observation.remaining() == 0) {
            boolean marked = note.markSpent(sampler, observation);
            return Component.translatable(STATUS + (marked ? "rear_marked_spent" : "rear_spent"));
        }
        return null;
    }

    static @Nullable Observation mountedReading(ServerLevel level, BlockPos head, BlockState state) {
        var bore = activeBore(head, state);
        var fault = state.getValue(REAR_BORE) ? rearFault(level, head, bore) : columnFault(level, head, false);
        return fault == null ? DeepLodeReserves.observe(level, bore) : null;
    }

    /// An armed gauge can only move a fully exhausted primary shaft to the
    /// same ore. Honor a redstone stop, preserve the filter, and never mine
    /// either column here. The next regular mine tick performs the transfer.
    @Nullable Observation engageRear(ServerLevel level, BlockPos pos, BlockState state, DeepLodes.Material kind) {
        if (state.getValue(REAR_BORE) || !state.getValue(SPENT) || !level.isAreaLoaded(pos, 2)
                || SignalLanes.held(level,pos) || PowerCableBlock.loaded(level, pos) != state) return null;
        var next = state.setValue(REAR_BORE, true).setValue(SPENT, false);
        var rear = mountedReading(level, pos, next);
        if (rear == null || rear.remaining() <= 0 || rear.lode().material() != kind) return null;
        return engage(level, pos, state, next) ? rear : null;
    }

    private boolean engage(ServerLevel level, BlockPos pos, BlockState state, BlockState next) {
        /// 只撤下旧井的标记。新井的耗尽信号仍由计划刻确认。
        boolean clear = state.getValue(SPENT);
        if ((clear && !ComparatorOutput.canNotify(level, pos))
                || !level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE))
            return false;
        if (clear) level.updateNeighbourForOutputSignal(pos, this);
        if (!level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, INTERVAL);
        return true;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server) player.sendOverlayMessage(status(server, pos, state, player));
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return status(level, pos, state, null);
    }

    private static Component status(ServerLevel level, BlockPos pos, BlockState state, @Nullable Player player) {
        boolean checkPower = player != null;
        Inspection inspection = inspect(level, pos, state);
        var observation = inspection.observation;
        Plan plan = inspection.plan;
        var message = switch (plan) {
            case Idle idle -> {
                if (idle == Idle.FULL && observation != null) {
                    var ore = rawOre(observation.lode());
                    if (ore != null)
                        yield Component.translatable(STATUS + "sort_front_batch",
                                ore.getDefaultInstance().getHoverName(), batchSize(observation));
                }
                if (observation != null && (idle == Idle.SORT_FRONT_FULL || idle == Idle.SORT_TOP_FULL)) {
                    var sorted = SortedOutput.of(state.getValue(SORTING_ROUTE), observation.lode().material(),
                            batchSize(observation));
                    if (idle == Idle.SORT_FRONT_FULL)
                        yield Component.translatable(STATUS + "sort_front_batch",
                                sorted.frontItem.getDefaultInstance().getHoverName(), sorted.frontCount);
                    yield Component.translatable(STATUS + "sort_top_batch",
                            sorted.topItem.getDefaultInstance().getHoverName(), sorted.topCount);
                }
                yield Component.translatable(STATUS + idleKey(level, pos, state, idle, player));
            }
            case BarrelBatch batch -> {
                if (checkPower && !GridWork.available(level, pos, state, MineCycle.ENERGY_J, INTERVAL)) yield Component.translatable(STATUS + "power");
                var sorted = batch.sorted;
                if (sorted == null)
                    yield Component.translatable(STATUS + (checkPower ? "ready" : "planned"),
                            batch.ore.getDefaultInstance().getHoverName(), batch.amount);
                yield Component.translatable(STATUS + (checkPower ? "sort_ready" : "sort_planned"),
                        sorted.frontItem.getDefaultInstance().getHoverName(), sorted.frontCount,
                        sorted.topItem.getDefaultInstance().getHoverName(), sorted.topCount);
            }
            case DirectDrop drop -> checkPower && !GridWork.available(level, pos, state, MineCycle.ENERGY_J, INTERVAL)
                    ? Component.translatable(STATUS + "power")
                    : Component.translatable(STATUS + (checkPower ? "hopper_ready" : "hopper_planned"),
                            drop.parcel.getHoverName(), drop.parcel.getCount());
        };
        if (plan == Idle.PAUSED) StockSensorBlock.appendDirectSignal(level, pos, state.getValue(FACING), message);
        if (observation != null && plan != Idle.UNLOADED && plan != Idle.BARREN && plan != Idle.SPENT) {
            var band = reserveBand(observation);
            if (band != null) message.append(" · ").append(band);
        }
        return state.getValue(REAR_BORE) ? Component.translatable(STATUS + "rear", message) : message;
    }

    static @Nullable Component reserveBand(Observation observation) {
        int initial = observation.lode().initialUnits();
        int left = observation.remaining();
        if (left <= 0 || left >= initial) return null;
        String band = left * 3 <= initial ? "tail" : left * 3 <= initial * 2 ? "middle" : "abundant";
        return Component.translatable(STATUS + band);
    }
}
