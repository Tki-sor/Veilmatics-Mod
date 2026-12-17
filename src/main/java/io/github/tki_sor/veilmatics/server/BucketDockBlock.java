package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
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

import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;

/// A dock is a line terminal, not another reservoir. Every stroke exchanges
/// one real container with the pressure network; no virtual bucket inventory.
public final class BucketDockBlock extends MineralMillBlock implements ShuttleDockEntity.Service {
    public static final int WATER_MB = ProcessWater.BUCKET_MB;
    public static final int WATTS = 1000, CYCLE = 2 * Electrical.TICKS_PER_SECOND;
    public static final int WORK_J = WATTS * CYCLE / Electrical.TICKS_PER_SECOND;
    public static final int FILL = 1, POUR = 2, CANISTER = 8, ON_RAIL = 16, PROGRAM = FILL | POUR | CANISTER;

    public static boolean large(int program) { return (program & CANISTER) != 0; }
    public static int volumeMb(int program) { return large(program) ? ProcessWater.CANISTER_MB : WATER_MB; }
    public static int cycleTicks(int program) { return large(program) ? CYCLE * 2 : CYCLE; }
    public static int workJ(int program) { return large(program) ? WORK_J * 2 : WORK_J; }
    @Override int passes(int program) { return large(program) ? 2 : 1; }

    public static Item vessel(int program, boolean loaded) {
        if (large(program)) return loaded ? ContentRegistry.WATER_CANISTER.get() : ContentRegistry.EMPTY_CANISTER.get();
        return loaded ? Items.WATER_BUCKET : Items.BUCKET;
    }

    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            Block.box(0, 0, 0, 16, 3, 16), Block.box(1, 3, 1, 15, 7, 15),
            Block.box(1, 7, 5, 4, 15, 11), Block.box(1, 13, 6, 10, 16, 10),
            Block.box(5, 7, 4, 13, 11, 12), Block.box(13, 7, 5, 15, 12, 11)));

    public BucketDockBlock(BlockBehaviour.Properties properties) {
        super(properties, WORK_J, CYCLE, 0);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override public int tankCapacity() { return 0; }

    @Override void stroke(ServerLevel level, BlockPos pos, BlockState state, ProcessBuffer tank, MachinePorts ports) {
        if (!RailWater.parked(level, pos, tank, ports)) super.stroke(level, pos, state, tank, ports);
    }

    @Override public ShuttleDockEntity.@Nullable State exchange(ServerLevel level, BlockPos pos, BlockState state,
            Direction front, MinecartChest cart, Item article, boolean load,
            BooleanSupplier charge, BooleanSupplier intact) {
        return RailWater.exchange(this, level, pos, state, front, cart, article, load, charge, intact);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override boolean accepts(Item material) {
        return material == Items.BUCKET || material == Items.WATER_BUCKET
                || material == ContentRegistry.EMPTY_CANISTER.get() || material == ContentRegistry.WATER_CANISTER.get();
    }

    @Override Cuts cuts(BlockState state, Item material) {
        boolean bucket = material == Items.BUCKET || material == Items.WATER_BUCKET;
        boolean fill = material == Items.BUCKET || material == ContentRegistry.EMPTY_CANISTER.get();
        int recipe = (bucket ? 0 : CANISTER) | (fill ? FILL : POUR);
        return new Cuts(recipe, vessel(recipe, fill), 1, null, 0);
    }

    @Override int strokeMark(int beforeJ, int endPercent) {
        return Math.clamp(beforeJ * 100 / WORK_J, 0, endPercent);
    }

    @Override void delivered(ServerLevel level, int program) { /* The return bucket is the receipt. */ }

    /// Filling follows the tank's emergency reserve. A delivered bucket is
    /// fresh make-up: it cannot silently breach a return loop's fill limit.
    private static FluidLine line(ServerLevel level, BlockPos pos, MachinePorts ports, int program) {
        var face = ports.side(WATER);
        var root = pos.relative(face);
        return (program & FILL) != 0 ? FluidLine.fromPump(level, root, face.getOpposite())
                : FluidLine.makeup(level, root, face.getOpposite());
    }

    private static boolean ready(FluidLine pipe, int program) {
        return !pipe.exhausted() && !pipe.hot() && ((program & FILL) != 0 ? pipe.available() : pipe.room()) >= volumeMb(program);
    }

    @Override boolean connected(ServerLevel level, BlockPos pos, MachinePorts ports, int program) {
        return Transaction.getLifecycle() == Transaction.Lifecycle.NONE && ready(line(level, pos, ports, program), program);
    }

    @Override boolean settle(ServerLevel level, BlockPos pos, BlockState state, MachinePorts ports, int program, Batch live) {
        return handoff(level, pos, state, ports, program, live, () -> true);
    }

    boolean handoff(ServerLevel level, BlockPos pos, BlockState state, MachinePorts ports, int program,
                    Batch live, BooleanSupplier intact) {
        if (Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return false;
        // Re-read after charging: an adjacent boiler or pump may have
        // moved water. A short stroke rolls back every tank AND flow meter.
        var pipe = line(level, pos, ports, program);
        if (!ready(pipe, program)) return false;
        var stock = live.snapshot();
        try (var tx = Transaction.openRoot()) {
            int volume = volumeMb(program);
            int moved = (program & FILL) != 0 ? pipe.draw(volume, tx) : pipe.supply(volume, tx);
            if (moved != volume || !intact.getAsBoolean() || !live.matches(stock) || !ports.holds(level, pos, state)
                    || level.hasNeighborSignal(pos) || EnergyBuffer.storedJ(level, pos, state) < workJ(program)) return false;
            super.settle(level, pos, state, ports, program, live);
            tx.commit();
        }
        return true;
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                     Player player, InteractionHand hand, BlockHitResult hit) {
        if (!accepts(stack.getItem()))
            return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, server, pos)
                || !ItemStack.matches(stack, actor.getItemInHand(hand))
                || Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return InteractionResult.FAIL;
        var dock = ProcessBuffer.get(server, pos, true);
        var ports = MachinePorts.resolve(server, pos, state);
        if (dock == null || dock.getBlockState() != state
                || !WorkshopHatch.accepts(server, dock, ports.side(FEED), stack, true)) return InteractionResult.FAIL;
        if (!actor.hasInfiniteMaterials()) actor.getItemInHand(hand).shrink(1);
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server
                && (player.isSecondaryUseActive() || !MachinePortsMenu.open(actor, pos)))
            actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    /// The panel needs a single bucket's usable share, never a sum over
    /// unrelated tanks. Negative readings name the missing connection.
    static int allowance(ServerLevel level, BlockPos pos, MachinePorts ports, int recipe) {
        int program = recipe & PROGRAM;
        if (program == 0) return 0;
        var pipe = line(level, pos, ports, program);
        if (pipe.exhausted()) return -1;
        if ((program & FILL) != 0 && !pipe.hasReserve()) return -2;
        if ((program & POUR) != 0 && pipe.capacity() == 0) return -3;
        return Math.min(volumeMb(program), (program & FILL) != 0 ? pipe.available() : pipe.room());
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var dock = ProcessBuffer.get(level, pos, false);
        var ports = MachinePorts.resolve(level, pos, state);
        int program = dock == null ? 0 : dock.recipe() & PROGRAM;
        if (program == 0) return Component.translatable("status.veilmatics.bucket_dock.ready");
        var pipe = line(level, pos, ports, program);
        if (pipe.exhausted()) return Component.translatable("status.veilmatics.bucket_dock.range");
        if ((program & FILL) != 0 && !pipe.hasReserve()) return Component.translatable("status.veilmatics.bucket_dock.no_tower");
        if ((program & POUR) != 0 && pipe.capacity() == 0) return Component.translatable("status.veilmatics.bucket_dock.no_outlet");
        return Component.translatable((program & FILL) != 0 ? "status.veilmatics.bucket_dock.fill" : "status.veilmatics.bucket_dock.pour",
                EngineeringUnits.volume((program & FILL) != 0 ? pipe.available() : pipe.room()), progress(dock));
    }
}
