package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import org.jspecify.annotations.Nullable;

/// Observation of one currently loaded machine. Never ask a cage, stockroom or
/// recipe for a synthetic result. Draw comes from the terminal's rolling 10t
/// meter; items count successful hand-offs during at most 80t. A motor and its
/// press share a drive but not two loads. A locator does not sell a second kit.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public record ModuleBench(int itemId, int watts, int sampleTicks, int items, int batches,
                   int milliItemsPerMinute, Stop stop, int supply) {
    public enum Stop { UNKNOWN, IDLE, RUNNING, MATERIAL, OUTPUT, POWER, WATER, PAUSED, AXLE, CALIBRATING, OUT_OF_REACH, REPLACED, DRAWING,
        PREPARING, RECLAIMING, RESEARCH }

    static final ModuleBench NONE = new ModuleBench(0, -1, 0, 0, 0, 0, Stop.UNKNOWN);

    private ModuleBench(int itemId, int watts, int ticks, int items, int batches, int rate, Stop stop) {
        this(itemId, watts, ticks, items, batches, rate, stop, 0);
    }

    private static ModuleBench observed(WorkshopMeter.Reading entry, Stop stop) {
        boolean running = stop == Stop.RUNNING || stop == Stop.CALIBRATING;
        int cadence = running ? entry.milliItemsPerMinute() : 0;
        if (running && entry.itemId() > 0) stop = cadence == 0 ? Stop.CALIBRATING : Stop.RUNNING;
        return new ModuleBench(entry.itemId(), entry.watts(), entry.sampleTicks(),
                entry.items(), entry.batches(), cadence, stop);
    }

    private static ModuleBench power(int watts, Stop stop) {
        return new ModuleBench(0, watts, 0, 0, 0, 0, stop);
    }

    /// The caller authorises the selected footprint first. Reveal at most the
    /// public name of an unmet requirement, not a list of neighbouring stocks.
    static ModuleBench read(ServerLevel level, BlockPos pos) {
        var source = capture(level, pos);
        return source.stop == Stop.MATERIAL || source.stop == Stop.IDLE
                ? AssemblyTrace.follow(level, pos, source) : source;
    }

    /// A related tool can explain a pause, but it cannot sign a receipt for the bench.
    ModuleBench waiting(Stop why, int part) {
        if (stop == why && supply == part) return this;
        return new ModuleBench(itemId, watts, sampleTicks, items, batches, 0, why, part);
    }

    private static ModuleBench capture(ServerLevel level, BlockPos pos) {
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null) return NONE;
        var machine = state.getBlock();
        if (machine instanceof MechanicalPressBlock) {
            var reading = WorkshopMeter.read(level, pos);
            return observed(reading, pressState(level, pos));
        }
        if (machine instanceof JigTableBlock || machine instanceof LocatorTableBlock || machine instanceof PickerArmBlock) {
            var station = TransportBlockEntity.present(level, pos);
            int watts = PowerCircuit.actualW(level, pos);
            if (station instanceof JigTableEntity jig) {
                var stop = switch (jig.phase()) {
                    case BLANK, FILLED, DEFERRED -> Stop.IDLE;
                    case PARTS, EXTRA, UNSAFE -> Stop.MATERIAL;
                    case STOP -> Stop.PAUSED;
                    case BLOCKED -> Stop.OUTPUT;
                    case POWER -> Stop.POWER;
                    case SENT, WORK -> Stop.RUNNING;
                };
                var tally = jig.receipts();
                int item = Item.getId(jig.product());
                long now = level.getGameTime();
                if (tally == null || item == 0 || tally.itemId() != item || tally.sampleTicks(now) == 0)
                    return observed(new WorkshopMeter.Reading(item, watts, 0, 0, 0), stop);
                return observed(new WorkshopMeter.Reading(item, watts, tally.sampleTicks(now),
                        tally.items(now), tally.batches(now), tally.milliItemsPerMinute(now)), stop);
            }
            if (station instanceof LocatorTableEntity bed) return power(watts, switch (bed.phase()) {
                case APART, BACKWARDS -> Stop.UNKNOWN;
                case DONE, NO_DIE -> Stop.IDLE;
                case PARTS, EXTRA, UNSAFE -> Stop.MATERIAL;
                case PAUSE -> Stop.PAUSED;
                case CLAMP, SLIDE -> Stop.RUNNING;
                case POWER -> Stop.POWER;
                case HOLD, OUTLET -> Stop.OUTPUT;
            });
            if (station instanceof PickerArmEntity arm) return power(watts, switch (arm.phase()) {
                case WAIT -> arm.pattern() == Items.AIR ? Stop.IDLE : Stop.MATERIAL;
                case FEED -> Stop.MATERIAL;
                case TAKEN, SENT, AIM -> Stop.RUNNING;
                case BLOCKED -> Stop.OUTPUT;
                case NO_TRAY, CONFLICT -> Stop.UNKNOWN;
                case POWER -> Stop.POWER;
                case STOP -> Stop.PAUSED;
            });
            return NONE;
        }
        if (machine instanceof CasingPressBlock) {
            var receipt = WorkshopMeter.read(level, pos);
            if (!(TransportBlockEntity.present(level, pos) instanceof CasingDie die)) return NONE;
            if (die.source() == Items.AIR) return observed(receipt, Stop.IDLE);
            if (level.isAreaLoaded(pos, 1) && level.hasNeighborSignal(pos)) return observed(receipt, Stop.PAUSED);
            if (die.held(level.getGameTime())) return observed(receipt, Stop.OUTPUT);
            if (!(TransportBlockEntity.present(level, pos.below()) instanceof TransportBlockEntity tray)
                    || tray.plainCargo() != die.source()) return observed(receipt, Stop.MATERIAL);
            return observed(receipt, receipt.watts() == 0 && tray.waitingForOutput(level.getGameTime())
                    ? Stop.POWER : Stop.RUNNING);
        }
        if (machine instanceof RollStandBlock) {
            var receipt = WorkshopMeter.read(level, pos);
            if (level.isAreaLoaded(pos, 1) && level.hasNeighborSignal(pos)) return observed(receipt, Stop.PAUSED);
            var bed = TransportBlockEntity.present(level, pos.below());
            if (!(bed instanceof TransportBlockEntity tray) || !tray.loadedTray()) return observed(receipt, Stop.IDLE);
            if (RollStandBlock.product(state, tray.cargo()) == null)
                return observed(receipt, tray.waitingForOutput(level.getGameTime()) ? Stop.OUTPUT : Stop.RUNNING);
            return observed(receipt, receipt.watts() == 0 && tray.waitingForOutput(level.getGameTime())
                    ? Stop.POWER : Stop.RUNNING);
        }
        boolean table = machine instanceof CrystalRetortBlock
                || machine instanceof HydroHoistBlock || machine instanceof CrystalPanBlock
                || machine instanceof BlastFoundryBlock || machine instanceof CharcoalKilnBlock
                || machine instanceof WireMillBlock || machine instanceof MineralMillBlock || machine instanceof SwageBlock;
        if (machine instanceof ElectricMotorBlock || machine instanceof PowerInlet && !table) {
            int watts = PowerCircuit.actualW(level, pos);
            return power(watts, shortfall(level, pos, watts));
        }
        var reading = WorkshopMeter.read(level, pos);
        if (table || machine instanceof ElectricWorkshopBlock || machine instanceof AlloyFurnaceBlock
                || machine instanceof RockCondenserBlock || machine instanceof SteamGeneratorBlock) {
            var tank = ProcessBuffer.get(level, pos, false);
            var stop = tank == null ? Stop.UNKNOWN : switch (tank.mode()) {
                case ProcessBuffer.IDLE -> Stop.IDLE;
                case ProcessBuffer.RUNNING -> Stop.RUNNING;
                case ProcessBuffer.NO_STOCK -> Stop.MATERIAL;
                case ProcessBuffer.DRY -> Stop.WATER;
                case ProcessBuffer.UNPOWERED -> Stop.POWER;
                case ProcessBuffer.JAMMED -> Stop.OUTPUT;
                case ProcessBuffer.PAUSED -> Stop.PAUSED;
                default -> Stop.UNKNOWN;
            };
            if (machine instanceof RockCondenserBlock)
                return power(PowerCircuit.actualW(level, pos), stop);
            return observed(reading, stop);
        }
        if (reading == WorkshopMeter.Reading.NONE) return NONE;
        return observed(reading, reading.watts() > 0 || reading.milliItemsPerMinute() > 0 ? Stop.RUNNING : Stop.IDLE);
    }

    private static Stop shortfall(ServerLevel level, BlockPos pos, int watts) {
        if (PowerCircuit.requestedW(level, pos) > watts) return Stop.POWER;
        return watts > 0 ? Stop.RUNNING : Stop.IDLE;
    }

    /// The press has no ticking entity. Save its actual decision only until its
    /// next two retries, without retaining a world or writing any data to disk.
    private static final Map<LevelChunk, Long2LongOpenHashMap> MARKS = new WeakHashMap<>();
    private static final Stop[] FLAGS = Stop.values();

    /// The existing press decision stores its time, outlet code and stop reason.
    private static final int CLOCK = 11;
    private static int catchCode(long stamp) { return (int) (stamp >>> 8) & 7; }

    static void press(ServerLevel level, BlockPos pos, Stop reason) {
        press(level, pos, reason, null);
    }

    static void press(ServerLevel level, BlockPos pos, Stop reason, @Nullable Direction refused) {
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return;
        var marks = MARKS.computeIfAbsent(chunk, ignored -> new Long2LongOpenHashMap(2));
        int code = refused == null ? 0 : refused.get3DDataValue() + 1;
        long previous = marks.put(pos.asLong(), level.getGameTime() << CLOCK | code << 8 | reason.ordinal());
        if (catchCode(previous) != code) signal(level, chunk, pos, code);
    }

    private static ClientboundBlockEventPacket catchPacket(BlockPos pos, int code) {
        return new ClientboundBlockEventPacket(pos, ContentRegistry.MECHANICAL_PRESS.get(), MechanicalPressBlock.CATCH, code);
    }

    /// Send only a change of physical stop, never a pulse per retry.
    private static void signal(ServerLevel level, LevelChunk chunk, BlockPos pos, int code) {
        var viewers = level.getChunkSource().chunkMap.getPlayers(chunk.getPos(), false);
        if (viewers.isEmpty()) return;
        var packet = catchPacket(pos, code);
        for (var player : viewers) player.connection.send(packet);
    }

    /// Joining mid-jam needs just the existing decisions for this chunk.
    @SubscribeEvent public static void watched(ChunkWatchEvent.Sent event) {
        var marks = MARKS.get(event.getChunk());
        if (marks == null) return;
        for (var it = marks.long2LongEntrySet().fastIterator(); it.hasNext();) {
            var entry = it.next();
            int code = catchCode(entry.getLongValue());
            if (code != 0) event.getPlayer().connection.send(catchPacket(BlockPos.of(entry.getLongKey()), code));
        }
    }

    static void clearPress(ServerLevel level, BlockPos pos) {
        clearPress(level, pos, false);
    }

    static void clearPress(ServerLevel level, BlockPos pos, boolean outletOnly) {
        if (MARKS.isEmpty()) return;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        var marks = chunk == null ? null : MARKS.get(chunk);
        if (marks == null || outletOnly && catchCode(marks.get(pos.asLong())) == 0) return;
        if (catchCode(marks.remove(pos.asLong())) != 0) signal(level, chunk, pos, 0);
        if (marks.isEmpty()) MARKS.remove(chunk);
    }

    private static Stop pressState(ServerLevel level, BlockPos pos) {
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        var marks = chunk == null ? null : MARKS.get(chunk);
        if (marks == null) return Stop.UNKNOWN;
        long stamp = marks.get(pos.asLong());
        long age = level.getGameTime() - (stamp >>> CLOCK);
        return stamp == 0 || age < 0 || age > 2 * MechanicalPressBlock.RETRY_TICKS + 2
                ? Stop.UNKNOWN : FLAGS[(int) stamp & 255];
    }

    static Stop drive(MechanicalPressBlock.Drive drive) {
        return switch (drive) {
            case NO_INPUT, ORE_HEAT -> Stop.MATERIAL;
            case MOTOR_PAUSED, PRESS_PAUSED, INTAKE_PAUSED, CLUTCH -> Stop.PAUSED;
            case MOTOR_POWER -> Stop.POWER;
            case MOTOR_WINDING, MOTOR_STANDBY, CRANK_STANDBY -> Stop.CALIBRATING;
            case HOPPER_WAIT, MOTOR_BLOCKED, MOTOR_OPEN -> Stop.OUTPUT;
            case NO_WATER -> Stop.WATER;
            case NO_SHAFT, MISALIGNED, MOTOR_AXIS, CRANK_AXIS, CRANK_DRY -> Stop.AXLE;
            case UNLOADED -> Stop.UNKNOWN;
            case MOTOR_READY, RUNNING, CRANK_READY -> Stop.RUNNING;
        };
    }
}
