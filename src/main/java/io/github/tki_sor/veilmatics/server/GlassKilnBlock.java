package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.GlassRun;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;

/// A plain outlet casts glass blocks. Attach an annealing table to roll
/// the same melt into circuit blanks. Interrupted charges keep heat only:
/// until the last roll can deliver, nothing has been taken or emitted.
public final class GlassKilnBlock extends MineralMillBlock {
    /// The product face, relative to the kiln body. A front-facing kiln from an older save naturally defaults to zero.
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty THROAT =
            net.minecraft.world.level.block.state.properties.IntegerProperty.create("throat", 0, 5);

    static BlockState fitted(BlockState state, MachinePorts ports) {
        return state.setValue(THROAT, CellEnvelope.port(ports.front(), ports.side(PRODUCT)).ordinal());
    }

    private static final Reagent FLUX = new Reagent(Items.CALCITE, 1);
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            Block.box(0, 0, 1, 16, 4, 16), Block.box(1, 4, 2, 15, 12, 15),
            Block.box(3, 12, 4, 13, 15, 14)));
    private static final VoxelShape[][] ENVELOPES = envelopes();
    private static VoxelShape[][] envelopes() {
        var forms = new VoxelShape[6][6];
        var lips = Shapes.rotateHorizontal(Block.box(3.5, 4, 0, 12.5, 7.65, 2.75));
        for (var side : Direction.Plane.HORIZONTAL) {
            var mouth = side;
            for (int i=0;i<4;i++,mouth=mouth.getClockWise())
                forms[side.ordinal()][i] = Shapes.or(SHAPES.get(side), lips.get(mouth));
            forms[side.ordinal()][4] = Shapes.or(SHAPES.get(side),Block.box(3.15,13.75,4.2,12.85,15.7,11.8));
            forms[side.ordinal()][5] = Shapes.or(SHAPES.get(side),Block.box(4,-.6,4,12,.48,12));
        }
        return forms;
    }

    public GlassKilnBlock(BlockBehaviour.Properties properties) {
        super(properties, GlassRun.WORK_J, GlassRun.CYCLE, 0);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(THROAT,0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, THROAT);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return ENVELOPES[state.getValue(FACING).ordinal()][state.getValue(THROAT)];
    }

    @Override boolean accepts(Item material) { return material == Items.SAND; }
    @Override int feedCount() { return GlassRun.SAND; }
    @Override int strokeMark(int beforeJ, int endPercent) {
        return Math.clamp(beforeJ * 100 / GlassRun.WORK_J, 0, endPercent);
    }
    @Override Reagent reagent() { return FLUX; }
    @Override Cuts cuts(BlockState state, Item material) {
        return new Cuts(GlassRun.MOLD, Items.GLASS, GlassRun.BLOCKS, null, 0);
    }

    @Override void delivered(ServerLevel level, int program) {
        if ((program & GlassRun.SHEET) != 0 && !GlassRun.tubes(program)) PlantMilestone.SILICA.earn(level);
    }

    private static Item product(GlassTrain train) {
        return train.copper() == null ? ContentRegistry.SILICA_PLATE.get() : ContentRegistry.FLUID_PIPE_ITEM.get();
    }

    private static int yieldCount(GlassTrain train) {
        return train.copper() == null ? GlassRun.PLATES : GlassRun.PIPES;
    }

    private enum Shortage {
        SAND(FEED), FLUX(REAGENT), COPPER(null), OUTPUT(PRODUCT);
        final @Nullable Role port;
        Shortage(@Nullable Role port) { this.port = port; }
    }

    private @Nullable Shortage reserve(Batch batch, BlockPos pos, MachinePorts ports, GlassTrain train) {
        var level = batch.level();
        var feed = pos.relative(ports.side(FEED));
        var sand = WorkshopHatch.input(level, pos, FEED, feed);
        if (sand == null || !ComparatorOutput.canNotify(level, feed)
                || !batch.reserve(sand, Items.SAND, -GlassRun.SAND)) return Shortage.SAND;
        if (!reserveReagent(batch, pos, ports)) return Shortage.FLUX;
        var copper = train.copper();
        if (copper != null && (!ComparatorOutput.canNotify(level, copper)
                || !batch.reserve(copper, ContentRegistry.COPPER_STRIP.get(), -GlassRun.BANDS))) return Shortage.COPPER;
        if (!ComparatorOutput.canNotify(level, train.target())
                || !batch.publish(train.end(), PRODUCT, train.target(), product(train), yieldCount(train))) return Shortage.OUTPUT;
        return null;
    }

    @Override void stroke(ServerLevel level, BlockPos pos, BlockState state, ProcessBuffer tank, MachinePorts ports) {
        // Pre-throat saves may have a nonstandard outlet. Settle their shell on the first native stroke.
        var current = fitted(state,ports);
        if (state != current) level.setBlock(pos,current,Block.UPDATE_CLIENTS);
        var exit = ports.side(PRODUCT);
        var first = PowerCableBlock.loaded(level, pos.relative(exit));
        if (first == null) return;
        if (!(first.getBlock() instanceof AnnealingRollBlock)) {
            super.stroke(level, pos, state, tank, ports);
            return;
        }
        var train = GlassTrain.read(level, pos, exit);
        int program = train.program();
        if (level.hasNeighborSignal(pos) || train.issue() == GlassTrain.Problem.BRAKE) {
            report(level, pos, ports, PAUSED, program, progress(tank), null);
            return;
        }
        if (train.issue() != GlassTrain.Problem.NONE || tank.hatch != null && tank.hatch.loadedProduct()) {
            report(level, pos, ports, JAMMED, program, progress(tank), PRODUCT);
            return;
        }
        var fault = reserve(new Batch(level), pos, ports, train);
        if (fault != null) {
            report(level, pos, ports, fault == Shortage.OUTPUT ? JAMMED : NO_STOCK,
                    fault == Shortage.COPPER ? program | GlassTrain.Problem.BANDS.ordinal() << 25 : program,
                    progress(tank), fault.port);
            return;
        }
        if (tank.waterMb() < train.water()) {
            report(level, pos, ports, DRY, program, progress(tank), WATER);
            return;
        }

        int before = tank.joules();
        var stage = GridWork.advance(level, pos, state, GlassRun.WORK_J, GlassRun.CYCLE);
        if (tank.isRemoved() || !ports.holds(level, pos, state)) return;
        var output = product(train);
        if (stage != GridWork.READY) {
            boolean running = tank.joules() > before;
            if (running) WorkshopMeter.observe(tank, level.getGameTime(), output, 0, true);
            report(level, pos, ports, running ? RUNNING : UNPOWERED, program,
                    running ? strokeMark(before, progress(tank)) : progress(tank), running ? null : POWER);
            return;
        }

        // End stock, lane geometry and power gates can change during the
        // draw. Check the entire packed path, not just the first and last roll.
        try (var water = ProcessBuffer.reserveWater(level, pos, train.water())) {
            if (water == null || level.hasNeighborSignal(pos) || !train.equals(GlassTrain.read(level, pos, exit))) return;
            var live = new Batch(level);
            if (reserve(live, pos, ports, train) != null || !ports.holds(level, pos, state)
                    || tank.isRemoved() || tank.joules() < GlassRun.WORK_J) return;
            GridWork.spend(level, pos, state, GlassRun.WORK_J);
            live.release();
            water.commit();
        }
        AnnealingRollBlock.wake(level, train.end());
        RefluxStillBlock.collect(level, pos, train.water());
        delivered(level, program);
        if (tank.isRemoved() || !ports.holds(level, pos, state)) return;
        WorkshopMeter.observe(tank, level.getGameTime(), output, yieldCount(train), true);
        report(level, pos, ports, RUNNING, program | PAID, strokeMark(before, 100), null);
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

    public static @Nullable Component trouble(int code) {
        if (code <= 0 || code >= GlassTrain.Problem.values().length) return null;
        return Component.translatable("status.veilmatics.glass_kiln."
                + GlassTrain.Problem.values()[code].name().toLowerCase(java.util.Locale.ROOT));
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var train = GlassTrain.read(level, pos, MachinePorts.resolve(level, pos, state).side(PRODUCT));
        var fault = trouble(train.issue().ordinal());
        if (fault != null) return fault;
        int count = GlassRun.rollers(train.program());
        var tank = ProcessBuffer.get(level, pos, false);
        int percent = tank == null ? 0 : progress(tank);
        if (count == 0) return Component.translatable("status.veilmatics.glass_kiln.mold", percent);
        if (train.copper() != null && tank != null && tank.mode() == NO_STOCK && (tank.recipe() >>> 25 & 15) == GlassTrain.Problem.BANDS.ordinal())
            return Component.translatable("status.veilmatics.glass_kiln.bands");
        return Component.translatable(train.copper() == null ? "status.veilmatics.glass_kiln.cast" : "status.veilmatics.glass_kiln.tubes",
                count, EngineeringUnits.volume(train.water()), percent);
    }
}
