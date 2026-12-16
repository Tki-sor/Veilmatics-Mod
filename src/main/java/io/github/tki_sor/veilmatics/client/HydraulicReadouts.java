package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.FactoryInspection.Row;
import io.github.tki_sor.veilmatics.server.DoseMeter;
import io.github.tki_sor.veilmatics.server.DoseMeterBlock;
import io.github.tki_sor.veilmatics.server.EqualizingValveBlock;
import io.github.tki_sor.veilmatics.server.FlowPlotter;
import io.github.tki_sor.veilmatics.server.FlowPlotterBlock;
import io.github.tki_sor.veilmatics.server.FlowVane;
import io.github.tki_sor.veilmatics.server.FlowVaneBlock;
import io.github.tki_sor.veilmatics.server.PenstockBlock;
import io.github.tki_sor.veilmatics.server.PipeStandBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.RainCrownBlock;
import io.github.tki_sor.veilmatics.server.RainTroughBlock;
import io.github.tki_sor.veilmatics.server.ShuttleValveBlock;
import io.github.tki_sor.veilmatics.server.SplitYoke;
import io.github.tki_sor.veilmatics.server.SplitYokeBlock;
import io.github.tki_sor.veilmatics.server.WetTowerBlock;
import io.github.tki_sor.veilmatics.simulation.BranchBeam;
import io.github.tki_sor.veilmatics.simulation.DoseRegister;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.VaneWindow;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Just the indicators already synchronised for the block or instrument.
/// A coloured dial, a locked chart or a ratio setting is not a live flow rate.
final class HydraulicReadouts {
    private static final String KEY = "factory.veilmatics.hydro.";
    private static final Direction[] FACES = Direction.values();
    private static final DoseRegister.Scale[] STEPS = DoseRegister.Scale.values();

    private HydraulicReadouts() {}

    static @Nullable Row read(BlockState state, @Nullable BlockEntity device, boolean details) {
        var b = state.getBlock();
        if (b instanceof EqualizingValveBlock)
            return balance(state.getValue(EqualizingValveBlock.MODE), details);
        if (b instanceof ShuttleValveBlock)
            return new Row(ShuttleValveBlock.passage(state) == 0 ? ProcessBuffer.PAUSED : ProcessBuffer.IDLE,
                    ShuttleValveBlock.setting(state), null);
        if (b instanceof RainCrownBlock)
            return rain(state.getValue(RainCrownBlock.PHASE), state.getValue(RainCrownBlock.FLOW), details);
        if (b instanceof WetTowerBlock) {
            boolean spray = state.getValue(WetTowerBlock.WET);
            String setting = state.getValue(WetTowerBlock.FLUSH) ? "flush" : "trim";
            return new Row(spray ? ProcessBuffer.RUNNING : ProcessBuffer.IDLE, label(spray ? "spray" : "still"),
                    details ? Component.translatable("status.veilmatics.wet_tower." + setting) : null);
        }
        // Plain gutters and unobstructed pipes do not need a permanent status lamp.
        if (details && b instanceof RainTroughBlock)
            return new Row(ProcessBuffer.IDLE, label("drain", face(state.getValue(RainTroughBlock.FACING))), null);
        if (b instanceof PenstockBlock && PenstockBlock.closed(state)) {
            var reason = state.getValue(PenstockBlock.SHUT) ? "locked" : "pilot";
            return new Row(ProcessBuffer.PAUSED, Component.translatable("machine_ports.veilmatics.valve.closed"),
                    details ? Component.translatable("status.veilmatics.penstock." + reason) : null);
        }
        if (device instanceof FlowVane vane && b instanceof FlowVaneBlock)
            return vane(vane.visual(), state.getValue(FlowVaneBlock.POWERED), details);
        if (device instanceof FlowPlotter chart && b instanceof FlowPlotterBlock)
            return chart(chart.visual(), state.getValue(FlowPlotterBlock.POWERED), details);
        if (device instanceof SplitYoke beam && b instanceof SplitYokeBlock) {
            if (state.getValue(SplitYokeBlock.SEAT) == PipeStandBlock.Seat.NONE) return disconnected();
            return beam(beam.visual(), state.getValue(SplitYokeBlock.POWERED), details);
        }
        if (device instanceof DoseMeter meter && b instanceof DoseMeterBlock) {
            if (state.getValue(DoseMeterBlock.SEAT) == PipeStandBlock.Seat.NONE) return disconnected();
            boolean signal = state.getValue(DoseMeterBlock.POWERED);
            if (!meter.wet() && !signal) return waiting();
            // scaleIndex is the synchronised dial, stepMb() belongs to the server.
            var setting = label("dose", EngineeringUnits.volume(STEPS[meter.scaleIndex()].millibuckets));
            return new Row(signal ? ProcessBuffer.RUNNING : ProcessBuffer.IDLE, signal ? label("pulse") : setting,
                    details ? signal ? setting : label("last", medium(meter.hot())) : null);
        }
        return null;
    }

    /// Only a paid stroke identifies the destination. A shuttle setting alone does not.
    static Row balance(EqualizingValveBlock.Mode mode, boolean details) {
        int status = switch (mode) {
            case UNPAIRED, DUPLICATE -> ProcessBuffer.JAMMED;
            case SHUT, PAUSED, LIMIT -> ProcessBuffer.PAUSED;
            case LEVEL -> ProcessBuffer.IDLE;
            case NORTH, SOUTH, EAST, WEST -> ProcessBuffer.RUNNING;
        };
        if (!details || status != ProcessBuffer.RUNNING) return new Row(status, mode.label(), null);
        var out = Direction.valueOf(mode.name());
        return new Row(status, mode.label(), face(out.getOpposite()).copy().append(" → ").append(face(out)));
    }

    static Row rain(RainCrownBlock.Phase phase, int signal, boolean details) {
        // The comparator detent describes the last collection. Never turn it
        // into an invented volume, an exposure count or a tank reading.
        return switch (phase) {
            case RAIN -> new Row(ProcessBuffer.RUNNING, label("rain"),
                    details ? label("rain_signal", signal) : null);
            case DRY -> new Row(ProcessBuffer.IDLE, label("dry"), null);
            case PAUSE -> new Row(ProcessBuffer.PAUSED, Component.translatable("factory.veilmatics.pause"), null);
            case SHUT -> new Row(ProcessBuffer.PAUSED, label("shut"),
                    details ? Component.translatable("status.veilmatics.rain.shut") : null);
            case FULL -> new Row(ProcessBuffer.JAMMED, label("retained"), null);
            case FROST -> new Row(ProcessBuffer.IDLE, label("frost"), null);
        };
    }

    static Row vane(int display, boolean raised, boolean details) {
        // See FlowVane.tick. Zero throat means that the watched port is absent;
        // the colour/priming bits outlive the rotor, so check direction first.
        int throat = display & 7;
        if (throat == 0 || throat > FACES.length) return disconnected();
        var face = face(FACES[throat-1]);
        var trip = VaneWindow.Trip.of(display >>> 10);
        var extra = details ? FlowVaneBlock.trip(trip) : null;
        if (raised && trip != VaneWindow.Trip.QUIET)
            return new Row(ProcessBuffer.JAMMED,
                    label(trip == VaneWindow.Trip.BACKFLOW ? "backflow" : "alarm", face), extra);
        var direction = display >>> 3 & 3;
        if (direction == 0) return new Row(ProcessBuffer.IDLE, label("sample", face), extra);
        var key = direction == VaneWindow.BOTH ? "both" : direction == VaneWindow.IN ? "intake" : "outlet";
        return new Row(ProcessBuffer.RUNNING, label(key, face, medium((display & 256) != 0)), extra);
    }

    static Row chart(int display, boolean pinned, boolean details) {
        // A locked drum deliberately keeps its last nibs raised, even on a
        // detached mount. Report the trace rather than a running machine.
        if (!pinned && (display >>> 12 & 63) == 0) return disconnected();
        if ((display & (1 << 19)) == 0) return waiting();
        return new Row(pinned ? ProcessBuffer.PAUSED : ProcessBuffer.IDLE, label(pinned ? "pinned" : "marked"),
                details ? label("ink", medium((display & (1 << 18)) != 0)) : null);
    }

    static Row beam(int display, boolean second, boolean details) {
        var ratio = BranchBeam.Ratio.read(display >>> 4 & 7);
        var target = label("ratio",ratio.a,ratio.b);
        if ((display & 128) == 0)
            return new Row(ProcessBuffer.IDLE, Component.translatable("factory.veilmatics.flow.listen"),
                    details ? target : null);
        if ((display & 1024) != 0) {
            boolean fallback = (display & 512) != 0;
            return new Row(fallback ? ProcessBuffer.JAMMED : ProcessBuffer.IDLE,
                    SplitYokeBlock.text(fallback ? "rest" : "target", second ? "B" : "A"), details ? target : null);
        }
        // Notch zero has no receipts. Notches 1..15 round A/(A+B) to fourteenths.
        int mark = display & 15;
        return new Row(ProcessBuffer.IDLE, target, details && mark != 0
                ? label("share", Math.round((mark-1) * 100f / 14)) : null);
    }

    private static Row disconnected() {
        return new Row(ProcessBuffer.IDLE, Component.translatable("route.veilmatics.state.missing"), null);
    }

    private static Row waiting() {
        return new Row(ProcessBuffer.IDLE, Component.translatable("factory.veilmatics.flow.listen"), null);
    }

    private static Component medium(boolean hot) {
        return FlowVaneBlock.text(hot ? "hot" : "water");
    }

    private static Component face(Direction side) {
        return Component.translatable("factory.veilmatics.side." + side.getSerializedName());
    }

    private static Component label(String key, Object... args) {
        return Component.translatable(KEY + key, args);
    }
}
