package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A real vertical feed above the recuperator, plus a configurable horizontal
/// ore inlet. The column never stores a second copy of a smelt or an inventory.
public final class BlastFoundryBlock extends Block implements ProcessBuffer.Host, PowerInlet, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    /// 0 accepts either ore, 1 reserves the charge for iron, 2 for copper.
    public static final IntegerProperty ORE = IntegerProperty.create("ore", 0, 2);
    public static final BooleanProperty GENTLE = BooleanProperty.create("gentle");
    public static final String KEY = "status.veilmatics.blast_foundry.";

    private static final VoxelShape SHELL = net.minecraft.world.phys.shapes.Shapes.or(
            box(0, 0, 0, 16, 3, 16), box(1, 3, 1, 15, 14, 15), box(0, 14, 0, 16, 16, 16));

    public BlastFoundryBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(GENTLE, false).setValue(ORE, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, GENTLE, ORE);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHELL;
    }

    @Override public boolean acceptsPower(BlockState state, Direction face) {
        return face == Direction.DOWN;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this))
            server.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var unit = ProcessBuffer.get(level, pos, true);
        if (unit != null && unit.getBlockState() == state && level.isAreaLoaded(pos, 1)) {
            var ports = MachinePorts.resolve(level, pos, state);
            if (unit.hatch != null) unit.hatch.flush(level);
            if (ports.holds(level, pos, state)) {
                unit.checkingOutputs = true;
                unit.refused = null;
                try {
                    cycle(level, pos, state, unit, ports, column(level, pos, state));
                } finally {
                    unit.checkingOutputs = false;
                }
            }
        }
        if (PowerCableBlock.loaded(level, pos) != null && level.getBlockState(pos).is(this))
            level.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    public static HotBlast column(BlockGetter world, BlockPos base, BlockState state) {
        int height = 0;
        // All queries above the base stay inside the already loaded chunk.
        while (height <= HotBlast.MAX
                && world.getBlockState(base.above(height + 1)).getBlock() instanceof BlastSectionBlock) ++height;
        return new HotBlast(height, state.getValue(GENTLE));
    }

    static boolean ore(ItemStack stack) { return RiffleBlock.ferrous(stack.getItem()) || RiffleBlock.cuprous(stack.getItem()); }
    static boolean accepts(int sample, ItemStack stack) {
        return switch (sample) {
            case 1 -> RiffleBlock.ferrous(stack.getItem());
            case 2 -> RiffleBlock.cuprous(stack.getItem());
            default -> ore(stack);
        };
    }

    public static Component selection(int sample) {
        return Component.translatable(KEY + (sample == 1 ? "iron" : sample == 2 ? "copper" : "auto"));
    }

    static boolean fuel(ItemStack stack) { return stack.is(Items.COAL) || stack.is(Items.CHARCOAL); }

    static boolean plate(ItemStack stack, int sample, int quantity) {
        return quantity >= 4 && sample != 2 && stack.is(ContentRegistry.IRON_PLATE.get());
    }

    static int capacity(Level level, BlockPos pos, BlockState state) {
        var hot = column(level, pos, state);
        if (!hot.ready()) return 1;
        var banks = BlastStoveBlock.banks(level, pos, hot.courses());
        return banks < 0 ? 0 : Integer.bitCount(banks) + 1;
    }

    private record Supply(Container stock, Item material, boolean upper) {
        int code() {
            if (material == ContentRegistry.IRON_PLATE.get()) return HotBlast.STEEL;
            int metal = RiffleBlock.cuprous(material) ? HotBlast.COPPER : HotBlast.IRON;
            return material == Items.RAW_IRON || material == Items.RAW_COPPER ? metal : metal | HotBlast.CRUSHED;
        }
        Item product() {
            if (material == ContentRegistry.IRON_PLATE.get()) return ContentRegistry.STEEL_PLATE.get();
            return RiffleBlock.cuprous(material) ? Items.COPPER_INGOT : Items.IRON_INGOT;
        }
    }

    private static @Nullable Supply find(@Nullable Container bin, boolean upper, int sample, int need) {
        if (bin == null) return null;
        java.util.IdentityHashMap<Item, Integer> partial = null;
        for (int i = 0; i < bin.getContainerSize(); ++i) {
            var stack = bin.getItem(i);
            if (stack.isEmpty() || !(sample < 0 ? fuel(stack) : accepts(sample, stack) || plate(stack, sample, need)))
                continue;
            var item = stack.getItem();
            if (!ItemStack.isSameItemSameComponents(stack, item.getDefaultInstance())) continue;
            if (stack.getCount() >= need) return new Supply(bin, item, upper);
            if (partial == null) partial = new java.util.IdentityHashMap<>();
            if (partial.merge(item, stack.getCount(), Integer::sum) >= need) return new Supply(bin, item, upper);
        }
        return null;
    }

    private static @Nullable Supply charge(ServerLevel level, BlockPos pos, MachinePorts ports, HotBlast furnace, int need) {
        int sample = level.getBlockState(pos).getValue(ORE);
        var inlet = pos.relative(ports.side(FEED));
        var staged = WorkshopHatch.reserve(level, pos, FEED);
        if (staged != null) {
            var tray = find(WorkshopHatch.input(level, pos, FEED, inlet), false, sample, need);
            if (tray != null) return tray;
        }
        var hopper = find(MechanicalPressBlock.inventory(level, pos.above(furnace.courses() + 1)), true, sample, need);
        if (hopper != null || staged != null) return hopper;
        return find(MechanicalPressBlock.inventory(level, inlet), false, sample, need);
    }

    private static @Nullable Supply stoke(ServerLevel level, BlockPos pos, MachinePorts ports, int need) {
        if (need == 0) return null;
        return find(WorkshopHatch.input(level, pos, FUEL, pos.relative(ports.side(FUEL))), false, -1, need);
    }

    private static boolean book(ServerLevel level, BlockPos pos, MachinePorts ports, HotBlast.Load batch, Batch plan,
                                Supply ore, @Nullable Supply fuel, int coal) {
        var inlet = ore.upper() ? pos.above(batch.column().courses() + 1) : pos.relative(ports.side(FEED));
        var exit = pos.relative(ports.side(PRODUCT));
        return ComparatorOutput.canNotify(level, inlet) && ComparatorOutput.canNotify(level, exit)
                && (coal == 0 || fuel != null && ComparatorOutput.canNotify(level, pos.relative(ports.side(FUEL)))
                    && plan.reserve(fuel.stock(), fuel.material(), -coal))
                && plan.reserve(ore.stock(), ore.material(), -batch.size())
                && plan.publish(pos, PRODUCT, exit, ore.product(), batch.output());
    }

    private static void cycle(ServerLevel level, BlockPos pos, BlockState state, ProcessBuffer unit,
                              MachinePorts ports, HotBlast furnace) {
        int banks = furnace.ready() ? BlastStoveBlock.mounts(level, pos, furnace.courses()) : 0;
        if (banks < 0) return;
        if (!furnace.ready() || level.hasNeighborSignal(pos) || BlastStoveBlock.heldJacket(level,pos,banks >>> 12) >= 0) {
            report(level, pos, unit, ports, furnace, banks, null, furnace.ready() ? PAUSED : IDLE, null, false);
            return;
        }
        var ore = charge(level, pos, ports, furnace, Integer.bitCount(banks & 0xfff) + 1);
        if (ore == null) {
            report(level, pos, unit, ports, furnace, banks, null, NO_STOCK, FEED, false);
            return;
        }
        int credit = unit.blastCredit;
        var batch = new HotBlast.Load(furnace, Integer.bitCount(banks & 0xfff), ore.code(),
                Integer.bitCount(banks >>> 12), credit);
        int coal = batch.coal(credit);
        var fuel = stoke(level, pos, ports, coal);
        if (coal > 0 && fuel == null) {
            report(level, pos, unit, ports, furnace, banks, ore, NO_STOCK, FUEL, false);
            return;
        }
        if (unit.waterMb() < batch.waterMb()) {
            report(level, pos, unit, ports, furnace, banks, ore, DRY, WATER, false);
            return;
        }
        if (!book(level, pos, ports, batch, new Batch(level), ore, fuel, coal)) {
            report(level, pos, unit, ports, furnace, banks, ore, JAMMED, PRODUCT, false);
            return;
        }
        int before = unit.joules();
        int jackets = banks >>> 12;
        var run = jackets == 0 ? GridWork.advance(level,pos,state,batch.workJ(),batch.ticks())
                : GridWork.pulse(level,pos,state,batch.workJ(),batch.pulseJ(),jackets);
        if (!ports.holds(level, pos, state) || unit.isRemoved()) return;
        if (run != GridWork.READY) {
            boolean moving = unit.joules() > before;
            if (moving) WorkshopMeter.observe(unit, level.getGameTime(), ore.product(), 0, true);
            report(level, pos, unit, ports, furnace, banks, ore, moving ? RUNNING : UNPOWERED, moving ? null : POWER, false);
            return;
        }

        // Relays on the same grid may change both the ports and the attached stoves.
        if (level.hasNeighborSignal(pos) || BlastStoveBlock.heldJacket(level,pos,banks >>> 12) >= 0 || unit.blastCredit != credit || !furnace.equals(column(level, pos, state))
                || banks != BlastStoveBlock.mounts(level, pos, furnace.courses())) return;
        try (var water = ProcessBuffer.reserveWater(level, pos, batch.waterMb())) {
            if (water == null) return;
            var liveOre = charge(level, pos, ports, furnace, batch.size());
            var liveFuel = stoke(level, pos, ports, coal);
            var plan = new Batch(level);
            if (liveOre == null || liveOre.material() != ore.material() || liveOre.upper() != ore.upper()
                    || fuel != null && (liveFuel == null || liveFuel.material() != fuel.material())
                    || !book(level, pos, ports, batch, plan, liveOre, liveFuel, coal)
                    || unit.isRemoved() || !ports.holds(level, pos, state) || unit.joules() < batch.workJ()) return;
            unit.blastCredit = batch.after(credit);
            GridWork.spend(level, pos, state, batch.workJ());
            plan.release();
            water.commit();
            boolean hot = plan.changes().getLast().box() instanceof WorkshopHatch.Tray tray
                    && tray.pourHeat(batch.output());
            CastingTroughBlock.pour(level, pos, ports.side(PRODUCT), ore.product(), batch.output(), hot);
        }
        RefluxStillBlock.collect(level, pos, batch.waterMb());
        if (batch.bulk()) {
            PlantMilestone.STEELWORKS.earn(level);
            (batch.alloy() ? PlantMilestone.STEEL : PlantMilestone.INGOT).earn(level);
        }
        if (!unit.isRemoved() && ports.holds(level, pos, state)) {
            WorkshopMeter.observe(unit, level.getGameTime(), ore.product(), batch.output(), true);
            report(level, pos, unit, ports, furnace, banks, ore, RUNNING, null, true);
        }
    }

    private static void report(ServerLevel level, BlockPos pos, ProcessBuffer unit, MachinePorts ports, HotBlast furnace,
                               int banks, @Nullable Supply ore, int mode, @Nullable Role fault, boolean poured) {
        int material = ore == null ? 0 : ore.code();
        boolean upper = ore != null && ore.upper();
        if (mode == PAUSED && unit.joules() > 0) {
            material = unit.recipe() & (HotBlast.METAL | HotBlast.CRUSHED);
            upper = (unit.recipe() & HotBlast.DROP) != 0;
        }
        int code = furnace.pack(unit.blastCredit, material, poured, upper) | HotBlast.equipment(banks);
        ProcessBuffer.signal(level, pos, mode, code, false, ports.side(PRODUCT).ordinal() | ports.side(WATER).ordinal() << 3,
                poured ? 100 : Math.clamp(unit.joules() * 100 / HotBlast.load(code).workJ(), 0, 100), fault);
        BlastSectionBlock.light(level, pos, furnace.courses(), mode == RUNNING);
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                     Player player, InteractionHand hand, BlockHitResult hit) {
        if (ore(stack)) {
            if (!(player instanceof ServerPlayer actor) || !(level instanceof ServerLevel server))
                return InteractionResult.SUCCESS;
            if (!MachinePorts.permitted(actor, server, pos) || level.getBlockState(pos) != state)
                return InteractionResult.FAIL;
            int choice = RiffleBlock.ferrous(stack.getItem()) ? 1 : 2;
            int sample = state.getValue(ORE) == choice ? 0 : choice;
            if (!level.setBlockAndUpdate(pos, state.setValue(ORE, sample))) return InteractionResult.FAIL;
            player.sendOverlayMessage(selection(sample));
            return InteractionResult.SUCCESS;
        }
        if (ProcessBuffer.bucket(stack))
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!(player instanceof ServerPlayer actor) || !(level instanceof ServerLevel server))
            return InteractionResult.SUCCESS;
        if (!player.isSecondaryUseActive()) {
            MachinePortsMenu.open(actor, pos);
            return InteractionResult.SUCCESS;
        }
        if (!MachinePorts.permitted(actor, server, pos) || level.getBlockState(pos) != state)
            return InteractionResult.FAIL;
        var next = state.cycle(GENTLE);
        if (!level.setBlock(pos, next, UPDATE_ALL)) return InteractionResult.FAIL;
        player.sendOverlayMessage(readStatus(server, pos, next));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var blast = column(level, pos, state);
        if (!blast.ready()) return Component.translatable(KEY + "missing");
        var tank = ProcessBuffer.get(level, pos, false);
        int banks = BlastStoveBlock.mounts(level, pos, blast.courses());
        if (level.hasNeighborSignal(pos))
            return Component.translatable(KEY + "hold_base", energy(tank == null ? 0 : tank.joules()));
        int terminal = banks > 0 ? BlastStoveBlock.heldJacket(level,pos,banks >>> 12) : -1;
        if (terminal >= 0) {
            var side = Component.translatable("machine_ports.veilmatics.world." + BlastStoveBlock.radial(terminal).getName());
            return Component.translatable(KEY + "hold_jacket", 1 + terminal / 4, side, energy(tank == null ? 0 : tank.joules()));
        }
        if (banks > 0) {
            var load = new HotBlast.Load(blast, Integer.bitCount(banks & 0xfff), tank == null ? 0 : tank.recipe(),
                    Integer.bitCount(banks >>> 12), tank == null ? 0 : tank.blastCredit);
            if (load.inductive())
                return Component.translatable(KEY + "induction", load.coils(), load.size(), load.output(),
                        power(load.watts()), volume(load.waterMb()));
            return Component.translatable(KEY + (load.alloy() ? "steel" : "batch"), load.stoves(), load.size(),
                    load.output(), power(load.watts()), volume(load.waterMb()));
        }
        return Component.translatable(KEY + (blast.gentle() ? "gentle" : "read"), blast.courses(),
                blast.perMinute(), power(blast.watts()), tank == null ? 0 : tank.blastCredit,
                volume(tank == null ? 0 : tank.waterMb()), selection(state.getValue(ORE)));
    }
}
