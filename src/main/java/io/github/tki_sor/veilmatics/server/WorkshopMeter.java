package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.MachineOutput;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

/// Passive, server-side meter. Never inspect neighbouring containers or create
/// a block entity for a read. Power is the last half-second actually transferred;
/// output is the number of primary items committed in the observed interval.
public final class WorkshopMeter {
    /// The press deliberately has no block entity. A batch receipt lives only in
    /// its loaded chunk, never in the save or a tick list. Values hold no level,
    /// block entity or position reference. Idle presses allocate nothing.
    private static final Map<LevelChunk, Long2ObjectOpenHashMap<MachineOutput>> PRESSES = new WeakHashMap<>();

    private WorkshopMeter() {}

    /// A zero item means no known product. A negative wattage means no grid meter,
    /// not a measured idle machine. Neither reading is a nominal nameplate rate.
    /// A zero cadence is unknown or interrupted, not a zero-speed measurement.
    public record Reading(int itemId, int watts, int sampleTicks, int items, int batches, int milliItemsPerMinute) {
        public Reading(int itemId, int watts, int sampleTicks, int items, int batches) {
            this(itemId, watts, sampleTicks, items, batches, 0);
        }

        public static final Reading NONE = new Reading(0, -1, 0, 0, 0);
    }

    static void observe(EnergyBuffer machine, long tick, Item product, int units, boolean wired) {
        if (machine.isRemoved()) return;
        if (machine.output == null) machine.output = new MachineOutput();
        machine.output.observe(tick, Item.getId(product), units, wired);
        if (units > 0 && machine.getLevel() instanceof ServerLevel server)
            ShiftClockEntity.receipt(server, machine.getBlockPos(), product, units);
    }

    private static @Nullable LevelChunk chunk(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
    }

    static void press(ServerLevel level, BlockPos pos, boolean delivered) {
        var chunk = chunk(level, pos);
        if (chunk == null || !(chunk.getBlockState(pos).getBlock() instanceof MechanicalPressBlock)) return;
        var receipts = PRESSES.computeIfAbsent(chunk, ignored -> new Long2ObjectOpenHashMap<>(2));
        var history = receipts.get(pos.asLong());
        if (history == null) receipts.put(pos.asLong(), history = new MachineOutput());
        history.observe(level.getGameTime(), Item.getId(ContentRegistry.IRON_PLATE.get()), delivered ? 1 : 0, false);
        if (delivered) ShiftClockEntity.receipt(level, pos, ContentRegistry.IRON_PLATE.get(), 1);
    }

    static void removePress(ServerLevel level, BlockPos pos) {
        var chunk = chunk(level, pos);
        var receipts = chunk == null ? null : PRESSES.get(chunk);
        if (receipts == null) return;
        receipts.remove(pos.asLong());
        if (receipts.isEmpty()) PRESSES.remove(chunk);
    }

    public static Reading read(ServerLevel level, BlockPos pos) {
        return read(level, pos, true);
    }

    /// A glance only needs the name of the current product, not power samples
    /// or a scan of the recent delivery ring. Both views use the same decision
    /// when an operator locks a new recipe while the prior batch is still warm.
    static Reading read(ServerLevel level, BlockPos pos, boolean meter) {
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null) return Reading.NONE;
        var block = state.getBlock();
        if (block instanceof WindFootBlock) {
            return meter?new Reading(0,PowerCircuit.actualW(level,pos),0,0,0):Reading.NONE;
        }
        if (block instanceof SteamGeneratorBlock || block instanceof MoonCellGeneratorBlock
                || block instanceof RidgeTurbineBlock || block instanceof PowerPlant)
            return meter ? new Reading(0, PowerCircuit.actualW(level, pos), 0, 0, 0) : Reading.NONE;
        long now = level.getGameTime();
        if (block instanceof MechanicalPressBlock) {
            int iron = Item.getId(ContentRegistry.IRON_PLATE.get());
            if (!meter) return name(iron);
            var receipts = PRESSES.get(chunk(level, pos));
            var history = receipts == null ? null : receipts.get(pos.asLong());
            // One retry is normal when recharging the motor. An empty bed after two
            // retry periods is no longer operating; keep the real recent receipts.
            boolean empty = history != null && state.getValue(MechanicalPressBlock.PROGRESS) == PressRule.EMPTY
                    && now - history.lastStepTick() >= 2 * MechanicalPressBlock.RETRY_TICKS;
            return reading(iron, -1, now, history, empty);
        }
        boolean furnace = block instanceof AlloyFurnaceBlock;
        boolean table = block instanceof InductionHearth || block instanceof CrystalRetortBlock
                || block instanceof CharcoalKilnBlock
                || block instanceof BlastFoundryBlock || block instanceof HydroHoistBlock
                || block instanceof CrystalPanBlock || block instanceof CoppiceMillBlock
                || block instanceof WireMillBlock || block instanceof MineralMillBlock || block instanceof SwageBlock || block instanceof RollStandBlock
                || block instanceof CasingPressBlock;
        if (!furnace && !table && !(block instanceof ElectricWorkshopBlock)) return Reading.NONE;
        int selected = block instanceof CharcoalKilnBlock ? Item.getId(net.minecraft.world.item.Items.CHARCOAL)
                : table ? 0 : furnace ? Item.getId(ContentRegistry.STEEL_PLATE.get())
                : ((ElectricWorkshopBlock) block).lockedProductId(state);
        if (!meter && selected != 0) return name(selected);
        var buffer = TransportBlockEntity.present(level, pos);
        var history = buffer instanceof EnergyBuffer machine ? machine.output : null;
        if (history != null && (history.sampleTicks(now) == 0 || selected != 0 && history.itemId() != selected))
            history = null;
        int product = history == null ? selected : history.itemId();
        if (!meter) return name(product);
        if (block instanceof CharcoalKilnBlock) return reading(product, -1, now, history, false);
        int watts = PowerCircuit.actualW(level, pos);
        // Fuel, waste heat and a charged moon cell are not a grid at zero load.
        // An induction coil actually drawing current wins over its last recorded drive.
        if (furnace) {
            if (watts == 0 && !(buffer instanceof ProcessBuffer tank && tank.recipe() == 1)) watts = -1;
        } else if (history != null && !history.wired()) watts = -1;
        return reading(product, watts, now, history, false);
    }

    private static Reading name(int product) {
        return product == 0 ? Reading.NONE : new Reading(product, -1, 0, 0, 0);
    }

    private static Reading reading(int product, int watts, long now, @Nullable MachineOutput history, boolean idle) {
        int sampled = history == null ? 0 : history.sampleTicks(now);
        if (sampled == 0) return new Reading(product, watts, 0, 0, 0);
        return new Reading(product, watts, sampled, history.items(now), history.batches(now),
                idle ? 0 : history.milliItemsPerMinute(now));
    }
}
