package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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
import net.minecraft.world.ticks.TickPriority;
import org.jspecify.annotations.Nullable;

/// 只认脚下河面所在的群系、高度和水源状态。装桶不移除水源。
public final class RiverPumpBlock extends Block implements PowerProbeItem.LocalReadout, EnergyBuffer.Host {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final int INTERVAL = 80;
    private static final String STATUS = "status.veilmatics.river_pump.";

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
        if (phase == Phase.WORLD) return;
        level.scheduleTick(pos, this, phase == Phase.POWER ? INTERVAL + 1 : INTERVAL,
                phase == Phase.READY ? TickPriority.LOW : TickPriority.NORMAL);
    }

    private enum Intent { LOCAL, PREVIEW, FILL }

    private enum Phase {
        WORLD, UNLOADED, PAUSED, HEIGHT, RIVER, SOURCE, INPUT, BUCKET, INPUT_WATER,
        OUTLET, FULL, OUTPUT_WATER, SHARED_BUCKET, SHARED_WATER, QUENCH_BUCKET, QUENCH_WATER,
        TWIN_WAIT, TWIN_VIEW, TWIN_LOCAL, TWIN_MIXED, TWIN_FULL, CLUTCH, AXIS, POWER, READY, WATER_DRIVE, PLANNED;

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

    private static int waterY(ServerLevel level) {
        return level.getSeaLevel() - 1;
    }

    private static @Nullable Phase obstruction(ServerLevel level, BlockPos pos, BlockPos intake, BlockPos outlet) {
        if (level.dimension() != Level.OVERWORLD) return Phase.WORLD;
        BlockPos water = pos.below();
        if (!PowerCableBlock.activePosition(level, water) || !PowerCableBlock.activePosition(level, intake)
                || !PowerCableBlock.activePosition(level, outlet) || !level.isAreaLoaded(pos, 2)) return Phase.UNLOADED;
        if (level.hasNeighborSignal(pos)) return Phase.PAUSED;
        if (water.getY() != waterY(level)) return Phase.HEIGHT;
        var biome = level.getBiome(water);
        if (!biome.is(Biomes.RIVER) && !biome.is(Biomes.FROZEN_RIVER)) return Phase.RIVER;
        BlockState source = level.getBlockState(water);
        if (!source.is(Blocks.WATER) || !source.getFluidState().isSource()) return Phase.SOURCE;
        return null;
    }

    private static Phase cycle(ServerLevel level, BlockPos pos, BlockState pump, Intent intent, @Nullable Player viewer) {
        Direction front = pump.getValue(FACING);
        BlockPos intake = pos.relative(front.getOpposite());
        BlockPos outlet = pos.relative(front);
        var blocked = obstruction(level, pos, intake, outlet);
        if (blocked != null) return blocked;
        var back = level.getBlockState(intake);
        var port = level.getBlockState(outlet);
        if (back.isAir() && port.is(Blocks.BARREL))
            return sharedTank(level, pos, pump, intake, outlet, intent);
        if (!back.is(Blocks.BARREL)) return Phase.INPUT;
        if (TransportBlockEntity.paired(port)) return twinTank(level, pos, pump, intake, outlet, intent, viewer);
        if (!port.is(Blocks.BARREL)) return Phase.OUTLET;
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
        var power = drive(level, pos, front, intent);
        if (intent != Intent.FILL || power != Phase.READY) return power;
        if (MechanicalPressBlock.inventory(level, intake) != take.box()) return Phase.INPUT;
        if (MechanicalPressBlock.inventory(level, outlet) != fill.box()) return Phase.OUTLET;
        ItemStack live = take.box().getItem(take.slot());
        if (!ItemStack.isSameItemSameComponents(live, Items.BUCKET.getDefaultInstance())) return Phase.BUCKET;
        if (!fill.box().getItem(fill.slot()).isEmpty()) return Phase.FULL;
        take.exchangeOne(fill);
        FrontierOrders.waterDelivered(level);
        return Phase.READY;
    }

    private static Phase drive(ServerLevel level, BlockPos pos, Direction front, Intent intent) {
        var shaft = MechanicalPressBlock.drive(level, pos, front);
        if (shaft == MechanicalPressBlock.Drive.RUNNING)
            return intent == Intent.PREVIEW ? Phase.WATER_DRIVE : Phase.READY;
        boolean power = intent == Intent.FILL ? PowerCableBlock.draw(level, pos) : PowerCableBlock.canDraw(level, pos);
        if (!power && intent == Intent.PREVIEW) {
            if (shaft == MechanicalPressBlock.Drive.CLUTCH) return Phase.CLUTCH;
            if (shaft == MechanicalPressBlock.Drive.MISALIGNED) return Phase.AXIS;
        }
        return power ? Phase.READY : Phase.POWER;
    }

    /// 两台泵共用蓄水箱，各自只取自己的空桶和动力。
    private static Phase twinTank(ServerLevel level, BlockPos pos, BlockState pump, BlockPos intake,
                                  BlockPos outlet, Intent intent, @Nullable Player viewer) {
        if (level.getBlockState(pos) != pump) return Phase.TWIN_WAIT;
        var front = pump.getValue(FACING);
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
        var power = drive(level, pos, front, intent);
        if (intent != Intent.FILL || power != Phase.READY) return power;

        var blocked = obstruction(level, pos, intake, outlet);
        if (blocked != null) return blocked;
        /// 纯水是开批条件。供电的锅炉可能刚在别的槽退桶，本批只复核预留槽。
        if (level.getBlockState(pos) != pump || !tank.equals(TwinTank.at(level, intake, outlet, front))
                || tank.rear.getItem(take.slot()) != bucket || bucket.getCount() != count
                || !tank.ready(level, take, bucket, target, fill)) return Phase.TWIN_WAIT;
        take.exchangeOne(fill);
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
            return state.is(Blocks.BARREL)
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
        Direction front = pump.getValue(FACING);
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
        var power = drive(level, pos, front, intent);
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
        tank.setItem(slots.bucket, Items.WATER_BUCKET.getDefaultInstance());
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
        if (level instanceof ServerLevel server) {
            player.sendOverlayMessage(cycle(server, pos, state, Intent.PREVIEW, player).hint(server));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return cycle(level, pos, state, Intent.LOCAL, null).message(level);
    }
}
