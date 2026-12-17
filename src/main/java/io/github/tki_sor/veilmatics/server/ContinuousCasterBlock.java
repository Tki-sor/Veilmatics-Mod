package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.simulation.CastingRun;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;

/// A ladle pours one lane per fitted roll. Molten feed is represented by a
/// freshly delivered ingot and heat in the launder, never a second output.
public final class ContinuousCasterBlock extends MineralMillBlock {
    static final String KEY = "status.veilmatics.continuous_caster.";
    private static final VoxelShape BED = Block.box(0, 0, 0, 16, 14, 16);

    public ContinuousCasterBlock(BlockBehaviour.Properties properties) {
        super(properties, 4_000, 40, 125);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return BED;
    }

    @Override boolean accepts(Item part) { return part == Items.IRON_INGOT || part == Items.COPPER_INGOT; }
    @Override int feedCount() { return CastingRun.INTAKE; }
    @Override Cuts cuts(BlockState state, Item part) {
        int metal = part == Items.COPPER_INGOT ? CastingRun.COPPER : CastingRun.IRON;
        return new Cuts(metal, plate(metal), 1, null, 0);
    }
    @Override void delivered(ServerLevel level, int program) {}

    public static Item plate(int metal) {
        return switch (metal) {
            case CastingRun.STEEL -> ContentRegistry.STEEL_PLATE.get();
            case CastingRun.COPPER -> ContentRegistry.COPPER_STRIP.get();
            default -> ContentRegistry.IRON_PLATE.get();
        };
    }

    public static boolean carbon(Level world, BlockPos pos) {
        var cap = PowerCableBlock.loaded(world, pos.above());
        return cap != null && cap.getBlock() instanceof CarbonHeadBlock;
    }

    private static int material(@Nullable Container feed, boolean cap) {
        if (feed == null) return 0;
        for (int i = 0; i < feed.getContainerSize(); ++i) {
            var part = feed.getItem(i);
            if (part.isEmpty() || !part.getComponentsPatch().isEmpty()) continue;
            if (part.is(Items.COPPER_INGOT)) return CastingRun.COPPER;
            if (part.is(Items.IRON_INGOT)) return cap ? CastingRun.STEEL : CastingRun.IRON;
        }
        return 0;
    }

    private static @Nullable Role book(Batch draft, BlockPos pos, MachinePorts ports,
                                      Container feed, CastingRun run) {
        var metal = run.metal() == CastingRun.COPPER ? Items.COPPER_INGOT : Items.IRON_INGOT;
        if (!draft.reserve(feed, metal, -run.quantity())) return FEED;
        if (run.fuel() != 0) {
            var side = pos.relative(ports.side(FUEL));
            var fuel = WorkshopHatch.input(draft.level(), pos, FUEL, side);
            // Exactly one piece; a rejected single-item claim never changes a slot.
            if (fuel == null || !ComparatorOutput.canNotify(draft.level(), side)
                    || !draft.reserve(fuel, Items.COAL, -1) && !draft.reserve(fuel, Items.CHARCOAL, -1))
                return FUEL;
        }
        return draft.publish(pos, PRODUCT, pos.relative(ports.side(PRODUCT)), plate(run.metal()), run.quantity())
                ? null : PRODUCT;
    }

    private static void show(ServerLevel level, BlockPos pos, MachinePorts ports, int mode, int program,
                             int percent, @Nullable Role fault) {
        ProcessBuffer.signal(level, pos, mode, program, false, CellEnvelope.outlets(ports, false), percent, fault);
    }

    @Override void stroke(ServerLevel level, BlockPos pos, BlockState state, ProcessBuffer tank, MachinePorts ports) {
        int rack = ChillRollBlock.rack(level, pos);
        boolean carbon = carbon(level, pos);
        int fuel = CastingRun.fuelLeft(tank.casting);
        int idle = CastingRun.idle(rack, carbon, fuel);
        if (level.hasNeighborSignal(pos)) {
            show(level, pos, ports, PAUSED, idle, tank.assemblyTicks(), null);
            return;
        }
        var inlet = pos.relative(ports.side(FEED));
        var stock = WorkshopHatch.input(level, pos, FEED, inlet);
        int metal = material(stock, carbon);
        if (stock == null || metal == 0) {
            show(level, pos, ports, NO_STOCK, idle, 0, FEED);
            return;
        }
        if (!ComparatorOutput.canNotify(level, inlet)
                || !ComparatorOutput.canNotify(level, pos.relative(ports.side(PRODUCT)))) return;

        // A fresh arrival cannot restart a paid stroke. Narrow pours are
        // possible when the drum has a partial charge or the crate is almost full.
        int width = ChillRollBlock.size(rack), booked = CastingRun.latched(tank.casting);
        int heat = CastingRun.warm(tank.casting, level.getGameTime());
        int before = tank.joules();
        Role fault = FEED;
        for (int n = booked == 0 ? width : Math.min(width, booked); n > 0; --n) {
            var run = new CastingRun(metal, n, Math.min(n, heat), fuel);
            tank.refused = null;
            fault = book(new Batch(level), pos, ports, stock, run);
            if (fault != null) continue;
            if (tank.waterMb() < run.water()) {
                fault = WATER;
                continue;
            }
            int code = run.program(rack, before, false, fuel);
            var work = GridWork.advance(level, pos, state, run.joules(), run.ticks());
            if (tank.isRemoved() || !ports.holds(level, pos, state)) return;
            int now = tank.joules();
            if (now > 0 && booked != n) {
                tank.casting = CastingRun.latch(tank.casting, n);
                tank.setChanged();
            }
            if (work == GridWork.READY) {
                pour(level, pos, state, tank, ports, run, rack, before);
            } else if (now > before) {
                WorkshopMeter.observe(tank, level.getGameTime(), plate(metal), 0, true);
                show(level, pos, ports, RUNNING, code, now * 100 / run.joules(), null);
            } else {
                show(level, pos, ports, UNPOWERED, code, now * 100 / run.joules(), POWER);
            }
            return;
        }
        int mode = fault == PRODUCT ? JAMMED : fault == WATER ? DRY : NO_STOCK;
        show(level, pos, ports, mode, idle, tank.assemblyTicks(), fault);
    }

    private static void pour(ServerLevel level, BlockPos pos, BlockState state, ProcessBuffer tank,
                             MachinePorts ports, CastingRun run, int rack, int before) {
        // A power callback can change the tooling, the port layout, or stock.
        // Rebook against live inventories before debiting any physical goods.
        try (var quench = ProcessBuffer.reserveWater(level, pos, run.water())) {
            if (quench == null || level.hasNeighborSignal(pos) || rack != ChillRollBlock.rack(level, pos)) return;
            var stock = WorkshopHatch.input(level, pos, FEED, pos.relative(ports.side(FEED)));
            var live = new Batch(level);
            if (stock == null || material(stock, carbon(level, pos)) != run.metal()
                    || book(live, pos, ports, stock, run) != null || tank.isRemoved()
                    || !ports.holds(level, pos, state) || tank.joules() < run.joules()
                    || run.carbon() != CastingRun.fuelLeft(tank.casting)
                    || run.hot() > CastingRun.warm(tank.casting, level.getGameTime())) return;
            tank.casting = run.settle(tank.casting, level.getGameTime());
            GridWork.spend(level, pos, state, run.joules());
            live.release();
            quench.commit();
        }
        RefluxStillBlock.collect(level, pos, run.water(), rack);
        if (tank.isRemoved() || !ports.holds(level, pos, state)) return;
        WorkshopMeter.observe(tank, level.getGameTime(), plate(run.metal()), run.quantity(), true);
        int program = run.program(rack, before, true, CastingRun.fuelLeft(tank.casting));
        show(level, pos, ports, RUNNING, program, 100, null);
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

    static Component status(ServerLevel level, BlockPos pos) {
        var unit = ProcessBuffer.get(level, pos, false);
        int width = ChillRollBlock.size(ChillRollBlock.rack(level, pos));
        long bank = unit == null ? 0 : unit.casting;
        int count = unit == null ? 0 : CastingRun.count(unit.recipe());
        return Component.translatable(KEY + (carbon(level, pos) ? "steel" : "read"),
                count, width, CastingRun.warm(bank, level.getGameTime()), CastingRun.fuelLeft(bank));
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return status(level, pos);
    }
}
