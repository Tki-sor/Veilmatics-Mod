package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jspecify.annotations.Nullable;

/// 给料器从正上方独立的满熔岩锅装桶，补锅仍由原版处理。
final class LavaBucketPort {
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private LavaBucketPort() {}

    private static @Nullable String obstruction(ServerLevel level, BlockPos pot) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var next = pot.relative(side);
            if (!PowerCableBlock.activePosition(level, next)) return "unloaded";
            var state = level.getBlockState(next);
            if (state.is(ContentRegistry.ROCK_CONDENSER.get())
                    && state.getValue(RockCondenserBlock.FACING).getAxis() != side.getAxis()) return "lava_reserved";
        }
        return null;
    }

    private static @Nullable BarrelBlockEntity barrel(ServerLevel level, BlockPos pos) {
        if (!TransportBlockEntity.available(level, pos)) return null;
        var state = level.getBlockState(pos);
        if (!WorksCrateBlock.accepts(state)) return null;
        var box = MechanicalPressBlock.inventoryAtActivePort(level, pos, state);
        return box instanceof BarrelBlockEntity barrel && barrel.getClass() == BarrelBlockEntity.class
                && barrel.getLevel() == level && pos.equals(barrel.getBlockPos()) ? barrel : null;
    }

    static @Nullable String reserve(Batch batch, BlockPos pot, BlockPos input, BlockPos output) {
        var level = batch.level();
        var fault = obstruction(level, pot);
        if (fault != null) return fault;
        var from = barrel(level, input);
        if (from == null) return "input";
        if (!batch.reserve(from, Items.BUCKET, -1)
                || !from.getItem(batch.changes().getFirst().slot()).getComponentsPatch().isEmpty()) return "lava_empty";
        var to = barrel(level, output);
        if (to == null || from == to) return "output";
        if (!batch.reserve(to, Items.LAVA_BUCKET, 1)
                || !to.getItem(batch.changes().getLast().slot()).isEmpty()) return "full";
        return ComparatorOutput.canNotify(level, input) && ComparatorOutput.canNotify(level, output)
                && ComparatorOutput.canNotify(level, pot) ? null : "unloaded";
    }

    /// 换锅可能触发方块回调。只复核本次两只木桶和预留槽，不重新选料。
    private static boolean intact(Batch batch, BlockPos pos, BlockState feeder, ItemStack bucket) {
        var level = batch.level();
        if (!PowerCableBlock.activePosition(level, pos) || level.getBlockState(pos) != feeder
                || !level.isAreaLoaded(pos, 2) || level.hasNeighborSignal(pos)
                || obstruction(level, pos.above()) != null) return false;
        var front = feeder.getValue(MeteredFeederBlock.FACING);
        var input = pos.relative(front.getOpposite());
        var output = pos.relative(front);
        var take = batch.changes().getFirst();
        var give = batch.changes().getLast();
        return barrel(level, input) == take.box() && barrel(level, output) == give.box()
                && take.box().getItem(take.slot()) == bucket && bucket.is(Items.BUCKET)
                && bucket.getCount() == take.replacement().getCount() + 1 && bucket.getComponentsPatch().isEmpty()
                && give.box().getItem(give.slot()).isEmpty()
                && ComparatorOutput.canNotify(level, input) && ComparatorOutput.canNotify(level, output);
    }

    static void fill(Batch batch, BlockPos pos, BlockState feeder) {
        var level = batch.level();
        var pot = pos.above();
        var full = Blocks.LAVA_CAULDRON.defaultBlockState();
        var empty = Blocks.CAULDRON.defaultBlockState();
        if (level.captureBlockSnapshots || PowerCableBlock.loaded(level, pos) != feeder
                || PowerCableBlock.loaded(level, pot) != full) return;
        var take = batch.changes().getFirst();
        var give = batch.changes().getLast();
        var bucket = take.box().getItem(take.slot());
        if (!level.setBlock(pot, empty, QUIET)) return;
        if (PowerCableBlock.loaded(level, pot) != empty) return;
        if (!intact(batch, pos, feeder, bucket)) {
            if (PowerCableBlock.loaded(level, pot) == empty) level.setBlock(pot, full, QUIET);
            return;
        }
        take.exchangeOne(give);
        if (PowerCableBlock.loaded(level, pot) != empty) return;
        level.updateNeighborsAt(pot, Blocks.LAVA_CAULDRON);
        level.updateNeighbourForOutputSignal(pot, Blocks.CAULDRON);
        empty.updateNeighbourShapes(level, pot, Block.UPDATE_CLIENTS);
        level.gameEvent(null, GameEvent.FLUID_PICKUP, pot);
    }
}
