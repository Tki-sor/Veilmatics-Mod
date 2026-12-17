package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.RelayGear;
import io.github.tki_sor.veilmatics.simulation.StrokeRotor;
import io.github.tki_sor.veilmatics.simulation.WheelMotion;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;

/// Non-ticking mount. One crank turn is exactly the work of lifting a bucket, not a free-running animation.
/// Water wheels need no packets or scheduled ticks: their authority is the adjacent flowing water.
public final class HydraulicDrive extends EnergyBuffer {
    public interface Host extends EnergyBuffer.Host {
        @Override default HydraulicDrive newBlockEntity(BlockPos pos, BlockState state) {
            return new HydraulicDrive(pos, state);
        }
    }

    // Allocated only when the physical client actually observes a wheel.
    private @Nullable WheelMotion rim;

    public WheelMotion rim() {
        if (rim == null) rim = new WheelMotion();
        return rim;
    }

    private int paid, released;
    private @Nullable FlowLog log;
    int recent(long now) { return log == null ? 0 : log.recent(now, false); }
    private int endPhase, lastStep, mode, discharged;
    private @Nullable Direction waterSide;
    private int releaseMark, relayPhase, couplings;

    // Snapshot from the last work check, read only by an open menu. No
    // rescan for a player (or several players) looking at the instrument.
    int drawBudget = -1;
    int liftWork, relayMoved;
    int receivingSpace = -1;

    public @Nullable Direction waterSide() { return waterSide; }
    public long sampleTime() { return sampleTime; }

    public int relayPhase() { return relayPhase; }
    public int couplings() { return couplings; }

    private int turnJ() {
        return getBlockState().getBlock() instanceof RelayPumpBlock ? RelayGear.TURN_J : Electrical.PUMP_J;
    }

    private int unitJ() {
        return getBlockState().getBlock() instanceof RelayPumpBlock ? RelayGear.J_PER_MB : Electrical.PUMP_J_PER_MB;
    }

    /// Pump-only program word: cumulative shaft position plus an edge trigger.
    /// A short stroke can start and finish in one tick, leaving zero in the work buffer.
    int meter() { return endPhase + releaseMark * Electrical.PUMP_J; }
    private long sampleTime;

    private HydraulicDrive(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    @Override protected void store(int amountJ) {
        int before = joules();
        super.store(amountJ);
        if (amountJ > before) waterSide = null;
        paid += Math.max(0, amountJ - before);
        released += Math.max(0, before - amountJ);
    }

    /// Tag just the work added by a water wheel. Spending stored work on
    /// discharge must not turn an idle shaft or lose a same-tick receipt.
    static void drivenBy(ServerLevel level, BlockPos pos, Direction inlet) {
        if (TransportBlockEntity.present(level, pos) instanceof HydraulicDrive drive) drive.waterSide = inlet;
    }

    static void publishRelay(ServerLevel level, BlockPos pos, BlockState state, RelayPumpBlock.Phase phase) {
        publish(level,pos,state,phase.mode,phase.ordinal());
    }

    static void publish(ServerLevel level, BlockPos pos, BlockState state, int status) {
        publish(level,pos,state,status,0);
    }

    private static void publish(ServerLevel level, BlockPos pos, BlockState state, int status, int relay) {
        if (!(TransportBlockEntity.present(level, pos) instanceof HydraulicDrive drive)
                || drive.isRemoved() || drive.getBlockState() != state) return;
        int step = Math.min(Electrical.PUMP_J, drive.paid);
        int out = Math.min(Electrical.PUMP_J, drive.released);
        drive.paid = drive.released = 0;
        if(state.getBlock() instanceof RelayPumpBlock){
            // On a tall return line the same piston stroke costs more work. Read
            // the actual committed displacement, not joules divided by a flat rate.
            out=Math.min(1000,drive.relayMoved)*RelayGear.J_PER_MB;
            drive.relayMoved=0;
            step=out;
        }
        if (step == 0 && out == 0 && drive.mode == status && drive.lastStep == 0
                && drive.discharged == 0 && relay == drive.relayPhase) return;
        drive.relayPhase = relay;
        drive.endPhase = (drive.endPhase + step) % drive.turnJ();
        drive.lastStep = step;
        if (step == 0) drive.waterSide = null;
        drive.discharged = out;
        drive.mode = status;
        drive.sampleTime = level.getGameTime();
        if (out > 0) {
            drive.releaseMark = (drive.releaseMark + 1) & 7;
            if (drive.log == null) drive.log = new FlowLog();
            drive.log.note(drive.sampleTime, -(out / drive.unitJ()));
        }
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
    }

    public int mode() {
        return mode == ProcessBuffer.RUNNING && level != null && level.getGameTime() - sampleTime > PowerWindow.TICKS + 2L
                ? ProcessBuffer.IDLE : mode;
    }

    // Only allocated by the display, never ticked or saved.
    private @Nullable StrokeRotor rotor;

    public float crank(long now, float partial) {
        if (rotor == null) {
            if (lastStep == 0) return endPhase / (float) turnJ();
            rotor = new StrokeRotor();
        }
        return rotor.turns(endPhase, lastStep, turnJ(), PowerWindow.TICKS, sampleTime, now, partial);
    }

    public int deliveredMb(long now) {
        return now >= sampleTime && now - sampleTime < PowerWindow.TICKS
                ? discharged / unitJ() : 0;
    }

    public float discharge(long now, float partial) {
        if (discharged <= 0) return 0;
        return 1 - Math.clamp((now - sampleTime + partial) / PowerWindow.TICKS, 0f, 1f);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        endPhase = Math.floorMod(input.getIntOr("rim", joules()), turnJ());
        relayPhase = input.getIntOr("relay_phase", 0);
        couplings = input.getIntOr("relay_ports", 0);
        lastStep = Math.clamp(input.getIntOr("step", 0), 0, Electrical.PUMP_J);
        discharged = Math.clamp(input.getIntOr("out", 0), 0, Electrical.PUMP_J);
        mode = Math.clamp(input.getIntOr("lamp", 0), 0, ProcessBuffer.PAUSED);
        sampleTime = input.getLongOr("sample", 0L);
        waterSide = lastStep == 0 ? null : WaterShaft.read(input);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /// Only the public gauge readings belong on the wire. Stopped wheels and steady faults send nothing.
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        if (getBlockState().getBlock() instanceof RelayPumpBlock && level instanceof ServerLevel server) {
            var ports = MachinePorts.resolve(server,worldPosition,getBlockState());
            tag.putInt("relay_phase", relayPhase);
            tag.putInt("relay_ports", ports.side(MachinePorts.Role.WATER).ordinal()
                    | (ports.side(MachinePorts.Role.PRODUCT).ordinal() << 3));
        } else if (!(getBlockState().getBlock() instanceof RiverPumpBlock)) return tag;
        if (joules() != 0) tag.putInt("joules", joules());
        tag.putInt("rim", endPhase);
        if (mode() != 0) tag.putInt("lamp", mode());
        if (mode() == ProcessBuffer.RUNNING || lastStep != 0 || discharged != 0) {
            tag.putLong("sample", sampleTime);
            if (lastStep != 0) {
                tag.putInt("step", lastStep);
                WaterShaft.write(tag, waterSide);
            }
            if (discharged != 0) tag.putInt("out", discharged);
        }
        return tag;
    }
}
